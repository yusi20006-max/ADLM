package com.yousef.dlmanager

import android.Manifest
import android.content.Intent
import com.yousef.dlmanager.util.LinkUtil
import com.yousef.dlmanager.util.PostResolver
import android.graphics.Color as AColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yousef.dlmanager.ui.*
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.AppTheme
import com.yousef.dlmanager.ui.theme.C
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        val app = application as App
        lifecycleScope.launch { app.queues.closeApp.collect { finishAndRemoveTask() } }
        if (savedInstanceState == null) handleIntent(intent)
        setContent { AppTheme { AppRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val url = LinkUtil.firstUrl(i?.getStringExtra(Intent.EXTRA_TEXT) ?: i?.dataString) ?: return
        if (PostResolver.isPost(url)) vm.openPost(url)
    }

    override fun onStart() {
        super.onStart()
        (application as App).queues.kick()
    }

    /** از اندروید ۱۰ فقط برنامه‌ی دارای فوکوس می‌تواند کلیپ‌بورد را بخواند */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) vm.checkClipboard()
    }
}

@Composable
fun AppRoot(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var inspectId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    val pending by vm.pendingUrl.collectAsStateWithLifecycle()
    val clip by vm.clipUrl.collectAsStateWithLifecycle()
    val queues by vm.queues.collectAsStateWithLifecycle()
    val post by vm.post.collectAsStateWithLifecycle()
    LaunchedEffect(pending) { if (pending != null) showAdd = true }

    AppBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> HomeScreen(vm) { inspectId = it }
                    1 -> BrowserScreen(vm)
                    2 -> QueuesScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
            BottomBar(tab) { tab = it }
        }

        if (tab == 0) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 22.dp, bottom = 94.dp)
                    .shadow(18.dp, CircleShape, ambientColor = C.Cyan, spotColor = C.Cyan)
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(C.Cyan, C.Violet)))
                    .clickable { showAdd = true },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Add, null, tint = C.Bg, modifier = Modifier.size(30.dp)) }
        }

        AnimatedVisibility(
            visible = clip != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            enter = slideInVertically { -it },
            exit = slideOutVertically { -it }
        ) {
            clip?.let { url ->
                ClipBanner(
                    url = url,
                    onDownload = { vm.pendingUrl.value = url; vm.clipUrl.value = null },
                    onClose = { vm.clipUrl.value = null }
                )
            }
        }
    }

    if (showAdd) {
        AddDownloadDialog(
            initial = pending ?: "",
            queues = queues,
            onDismiss = { showAdd = false; vm.pendingUrl.value = null },
            onConfirm = { urls, threads, qid ->
                vm.add(urls, threads, qid)
                showAdd = false
                vm.pendingUrl.value = null
            }
        )
    }
    inspectId?.let { id -> InspectorSheet(vm, id) { inspectId = null } }
    post?.let { st -> PostSheet(st, onDownload = { vm.downloadPost(it) }, onDismiss = { vm.closePost() }) }
}

@Composable
private fun ClipBanner(url: String, onDownload: () -> Unit, onClose: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(16.dp, 8.dp)
            .clip(shape)
            .background(C.Sheet.copy(alpha = 0.94f))
            .glass(shape, 0.08f)
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("لینک دانلود در کلیپ‌بورد پیدا شد", style = MaterialTheme.typography.labelMedium, color = C.Cyan)
            Text(
                url, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.TextLo,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)
            )
        }
        GlassButton("دانلود", onClick = onDownload)
        IconButton(onClose) { Icon(Icons.Rounded.Close, null, tint = C.TextLo) }
    }
}

@Composable
private fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        "دانلودها" to Icons.Rounded.Download,
        "مرورگر" to Icons.Rounded.Public,
        "صف‌ها" to Icons.Rounded.Schedule,
        "تنظیمات" to Icons.Rounded.Settings
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .glass(RoundedCornerShape(28.dp), 0.07f)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEachIndexed { i, (label, icon) ->
            val on = selected == i
            val tint by animateColorAsState(if (on) C.Cyan else C.TextLo, label = "tint")
            Row(
                Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (on) C.Cyan.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, null, tint = tint)
                AnimatedVisibility(on) { Text(label, color = tint, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}
