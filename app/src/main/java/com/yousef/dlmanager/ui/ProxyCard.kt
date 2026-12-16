package com.yousef.dlmanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import com.yousef.dlmanager.App
import com.yousef.dlmanager.data.SettingsKeys
import com.yousef.dlmanager.data.dataStore
import com.yousef.dlmanager.engine.HttpFactory
import com.yousef.dlmanager.engine.ProxySettings
import com.yousef.dlmanager.engine.toProxy
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.toFa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

private const val TEST_URL = "https://www.gstatic.com/generate_204"

@Composable
fun ProxyCard() {
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    var type by remember { mutableIntStateOf(ProxySettings.NONE) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val p = app.dataStore.data.first().toProxy()
        type = p.type
        host = p.host
        port = if (p.port > 0) p.port.toString() else ""
        user = p.user
        pass = p.pass
    }

    fun current() = ProxySettings(type, host.trim(), port.toIntOrNull() ?: 0, user.trim(), pass)

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("پروکسی", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip("بدون پروکسی", type == ProxySettings.NONE) { type = ProxySettings.NONE }
                GlassChip("HTTP", type == ProxySettings.HTTP) { type = ProxySettings.HTTP }
                GlassChip("SOCKS5", type == ProxySettings.SOCKS5) { type = ProxySettings.SOCKS5 }
            }
            if (type != ProxySettings.NONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        host, { host = it }, Modifier.weight(2f),
                        label = { Text("آدرس") }, singleLine = true, colors = glassFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                    )
                    OutlinedTextField(
                        port, { port = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f),
                        label = { Text("پورت") }, singleLine = true, colors = glassFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        user, { user = it }, Modifier.weight(1f),
                        label = { Text("نام کاربری (اختیاری)") }, singleLine = true, colors = glassFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                    )
                    OutlinedTextField(
                        pass, { pass = it }, Modifier.weight(1f),
                        label = { Text("رمز") }, singleLine = true, colors = glassFieldColors(),
                        visualTransformation = PasswordVisualTransformation(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("ذخیره", Modifier.weight(1f), tint = C.Green) {
                    scope.launch {
                        val p = current()
                        if (p.type != ProxySettings.NONE && !p.active) {
                            msg = "آدرس یا پورت معتبر نیست"
                            return@launch
                        }
                        app.dataStore.edit { e ->
                            e[SettingsKeys.PROXY_TYPE] = p.type
                            e[SettingsKeys.PROXY_HOST] = p.host
                            e[SettingsKeys.PROXY_PORT] = p.port
                            e[SettingsKeys.PROXY_USER] = p.user
                            e[SettingsKeys.PROXY_PASS] = p.pass
                        }
                        app.applyProxy(p)
                        msg = if (p.active) "ذخیره شد. دانلودهای در حال اجرا را یک بار توقف و ادامه بده."
                        else "پروکسی خاموش شد"
                    }
                }
                if (type != ProxySettings.NONE) {
                    GlassButton("تست اتصال", Modifier.weight(1f), tint = C.Cyan, enabled = !testing) {
                        scope.launch {
                            val p = current()
                            if (!p.active) {
                                msg = "آدرس یا پورت معتبر نیست"
                                return@launch
                            }
                            testing = true
                            msg = "در حال تست…"
                            msg = withContext(Dispatchers.IO) {
                                HttpFactory.installSocksAuth(p)
                                try {
                                    val t0 = System.nanoTime()
                                    HttpFactory.build(p)
                                        .newCall(Request.Builder().url(TEST_URL).build())
                                        .execute().use { r ->
                                            val ms = (System.nanoTime() - t0) / 1_000_000
                                            if (r.code in 200..399) "✅ اتصال برقرار شد (${ms} میلی‌ثانیه)".toFa()
                                            else "⚠️ پاسخ غیرمنتظره از پروکسی: ${r.code}".toFa()
                                        }
                                } catch (e: Exception) {
                                    "❌ ${e.message ?: e.javaClass.simpleName}"
                                } finally {
                                    HttpFactory.installSocksAuth(app.proxy)
                                }
                            }
                            testing = false
                        }
                    }
                }
            }
            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = C.TextLo) }
        }
    }
}
