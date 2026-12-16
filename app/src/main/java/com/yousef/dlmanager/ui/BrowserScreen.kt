package com.yousef.dlmanager.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.*
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.*
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONTokener

private const val SCAN_JS =
    "(function(){var r=[];document.querySelectorAll('video,audio,source').forEach(function(e){" +
        "var s=e.currentSrc||e.src;if(s&&s.indexOf('blob:')!==0)r.push(s)});" +
        "document.querySelectorAll('a[href]').forEach(function(a){r.push(a.href)});" +
        "return JSON.stringify(r)})()"

private fun scan(w: WebView, vm: MainViewModel, ua: String) {
    w.evaluateJavascript(SCAN_JS) { raw ->
        runCatching {
            val json = JSONTokener(raw).nextValue() as? String ?: return@runCatching
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val u = arr.getString(i)
                if (u.startsWith("http") && LinkUtil.isFile(u)) vm.sniff(u, w.url, ua)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val sniffed by vm.sniffed.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf(vm.browserUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var ua by remember { mutableStateOf("") }

    fun go(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> t
            '.' in t && ' ' !in t -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web?.loadUrl(url)
    }

    BackHandler(canBack) { web?.goBack() }

    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        while (true) { delay(2500); scan(w, vm, ua) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            GlassCard(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ web?.goBack() }, enabled = canBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                        singleLine = true,
                        placeholder = { Text("آدرس یا جستجو") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        colors = glassFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { go(input) })
                    )
                    IconButton({ web?.reload() }) { Icon(Icons.Rounded.Refresh, null) }
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = C.Cyan, trackColor = Color.Transparent
                )
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        val agent = settings.userAgentString
                        ua = agent
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(v: WebView, url: String, f: android.graphics.Bitmap?) {
                                vm.clearSniffed()
                                vm.browserUrl = url
                                input = url
                                canBack = v.canGoBack()
                            }
                            override fun onPageFinished(v: WebView, url: String) {
                                canBack = v.canGoBack()
                                scan(v, vm, agent)
                            }
                            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                                val u = r.url.toString()
                                if (LinkUtil.isMedia(u)) vm.sniff(u, vm.browserUrl, agent)
                                return null
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                        }
                        setDownloadListener { url, userAgent, cd, mime, _ ->
                            vm.sniff(url, vm.browserUrl, userAgent, URLUtil.guessFileName(url, cd, mime))
                            sheet = true
                        }
                        loadUrl(vm.browserUrl)
                    }.also { web = it }
                },
                onRelease = { it.stopLoading(); it.destroy() }
            )
        }

        if (sniffed.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .background(C.Sheet, RoundedCornerShape(14.dp))
            ) {
                GlassButton(
                    "دانلود با کیفیت‌های مختلف (${sniffed.size})".toFa(),
                    icon = Icons.Rounded.Download
                ) { sheet = true }
            }
        }
    }

    if (sheet) {
        SniffSheet(
            items = sniffed,
            onDownload = {
                vm.download(it)
                Toast.makeText(ctx, "به صف دانلود اضافه شد", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { sheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SniffSheet(items: List<Sniffed>, onDownload: (Sniffed) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Sheet, contentColor = C.TextHi) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("دانلود با کیفیت‌های مختلف", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items.sortedByDescending { it.size }, key = { it.url }) { s ->
                    val kind = kindOf(s.name)
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(kind.icon(), null, tint = kind.tint())
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                val info = listOfNotNull(
                                    s.quality?.toFa(),
                                    if (s.size > 0) formatBytes(s.size) else null,
                                    runCatching { Uri.parse(s.url).host }.getOrNull()
                                ).joinToString(" • ")
                                Text(info, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = C.TextLo)
                            }
                            GlassButton("دانلود") { onDownload(s) }
                        }
                    }
                }
            }
        }
    }
}
