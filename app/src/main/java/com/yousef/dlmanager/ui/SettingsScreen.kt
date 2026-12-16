package com.yousef.dlmanager.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.formatBytes

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = C.TextLo)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.Cyan, checkedThumbColor = C.Bg))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val tree by vm.treeUri.collectAsStateWithLifecycle()
    val limit by vm.speedLimit.collectAsStateWithLifecycle()
    val wifiOnly by vm.wifiOnly.collectAsStateWithLifecycle()
    val clipWatch by vm.clipWatch.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setTree(uri)
    }
    val folderName = remember(tree) { tree?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name } }
    val options = listOf(0L to "نامحدود") +
        listOf(256L * 1024, 512L * 1024, 1024L * 1024, 2048L * 1024, 5120L * 1024).map { it to formatBytes(it) + "/ث" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("تنظیمات", style = MaterialTheme.typography.titleLarge)

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SwitchRow(
                    "فقط با Wi-Fi دانلود کن",
                    "با رفتن روی اینترنت سیم‌کارت، دانلودها به صف برمی‌گردند و با وصل شدن Wi-Fi ادامه می‌یابند",
                    wifiOnly, vm::setWifiOnly
                )
                SwitchRow(
                    "پایش کلیپ‌بورد",
                    "لینک مستقیم کپی‌شده را هنگام باز کردن برنامه پیشنهاد بده",
                    clipWatch, vm::setClipWatch
                )
            }
        }

        ProxyCard()

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("پوشه ذخیره فایل‌ها", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (tree == null) "پیش‌فرض: Download/ADLM" else "پوشه انتخابی: ${folderName ?: "نامشخص"}",
                    color = C.TextLo, style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("انتخاب پوشه", icon = Icons.Rounded.FolderOpen) { picker.launch(null) }
                    if (tree != null) GlassButton("بازگشت به پیش‌فرض", tint = C.Amber) { vm.clearTree() }
                }
                Text("پوشه می‌تواند در حافظه داخلی یا کارت SD باشد.", color = C.TextLo, style = MaterialTheme.typography.labelSmall)
            }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("سقف سرعت دانلود", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (bps, label) -> GlassChip(label, limit == bps) { vm.setSpeedLimit(bps) } }
                }
            }
        }
    }
}
