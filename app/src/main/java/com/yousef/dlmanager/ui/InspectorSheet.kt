package com.yousef.dlmanager.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorSheet(vm: MainViewModel, id: Long, onDismiss: () -> Unit) {
    val all by vm.downloads.collectAsStateWithLifecycle()
    val prog by vm.progress.collectAsStateWithLifecycle()
    val chunkMap by vm.chunks.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var showRefresh by remember { mutableStateOf(false) }
    var md5 by remember(id) { mutableStateOf<String?>(null) }
    var sha by remember(id) { mutableStateOf<String?>(null) }
    var hashing by remember { mutableStateOf(false) }

    val d = all.firstOrNull { it.id == id }
    if (d == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val p = prog[id]
    val chunks = chunkMap[id].orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = C.Sheet,
        contentColor = C.TextHi
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(d.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Text(statusLabel(d.status), color = statusColor(d.status), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))

            TabRow(
                selectedTabIndex = tab,
                containerColor = Color.Transparent,
                contentColor = C.Cyan,
                divider = {}
            ) {
                listOf("جزئیات", "سرعت و اتصالات", "لاگ").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            Spacer(Modifier.height(12.dp))

            Box(Modifier.fillMaxWidth().height(400.dp)) {
                when (tab) {
                    0 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        InfoRow("لینک مستقیم", d.url, ltr = true)
                        InfoRow("سرور میزبان", runCatching { Uri.parse(d.url).host }.getOrNull() ?: "—", ltr = true)
                        InfoRow("مسیر ذخیره", Uri.decode(d.savePath), ltr = true)
                        InfoRow("حجم", if (d.totalBytes > 0) formatBytes(d.totalBytes) else "نامشخص")
                        InfoRow("تاریخ افزودن", shamsiDateTime(d.createdAt).replace("\n", " "))
                        InfoRow("تعداد تردها", d.threads.toString().toFa())
                        InfoRow("پشتیبانی از Resume", if (d.acceptRanges) "بله" else "خیر")
                        if (d.status == Status.FAILED && d.error != null) InfoRow("خطا", d.error)

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassButton("کپی لینک", icon = Icons.Rounded.ContentCopy) {
                                clipboard.setText(AnnotatedString(d.url))
                                Toast.makeText(ctx, "لینک کپی شد", Toast.LENGTH_SHORT).show()
                            }
                            if (d.status != Status.COMPLETED) {
                                GlassButton("تازه کردن لینک", icon = Icons.Rounded.Refresh, tint = C.Amber) {
                                    showRefresh = true
                                }
                            }
                        }
                        if (d.status == Status.COMPLETED) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassButton("محاسبه MD5", tint = C.Violet, enabled = !hashing) {
                                    scope.launch {
                                        hashing = true
                                        md5 = runCatching { vm.hash(d, "MD5") }.getOrElse { "خطا: ${it.message}" }
                                        hashing = false
                                    }
                                }
                                GlassButton("محاسبه SHA-256", tint = C.Violet, enabled = !hashing) {
                                    scope.launch {
                                        hashing = true
                                        sha = runCatching { vm.hash(d, "SHA-256") }.getOrElse { "خطا: ${it.message}" }
                                        hashing = false
                                    }
                                }
                            }
                            md5?.let { InfoRow("MD5", it, ltr = true) }
                            sha?.let { InfoRow("SHA-256", it, ltr = true) }
                        }
                    }

                    1 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        val pts = history[id].orEmpty()
                        val cur = p?.speedBps ?: 0L
                        Row {
                            Text("فعلی: ${formatSpeed(cur)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = C.Cyan)
                            Text("اوج: ${formatSpeed(pts.maxOrNull() ?: 0L)}", style = MaterialTheme.typography.bodySmall, color = C.TextLo)
                        }
                        Spacer(Modifier.height(8.dp))
                        SpeedChart(pts, Modifier.fillMaxWidth().height(140.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("وضعیت تردها", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        chunks.forEachIndexed { i, c ->
                            val len = if (c.end >= 0) c.end - c.start + 1 else d.totalBytes.coerceAtLeast(1)
                            val got = if (d.status == Status.COMPLETED) len else (p?.chunkBytes?.getOrNull(i) ?: c.downloaded)
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("ترد ${i + 1}".toFa(), Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium, color = C.TextLo)
                                LinearProgressIndicator(
                                    progress = { (got.toFloat() / len.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    color = C.Cyan,
                                    trackColor = Color.White.copy(alpha = 0.08f)
                                )
                                Text(formatBytes(got), Modifier.width(92.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (chunks.isEmpty()) Text("هنوز اتصالی ساخته نشده است", color = C.TextLo, style = MaterialTheme.typography.bodySmall)
                    }

                    else -> {
                        val logs by remember(id) { vm.logs(id) }.collectAsStateWithLifecycle(emptyList())
                        val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                        if (logs.isEmpty()) {
                            Text("لاگی ثبت نشده است", color = C.TextLo)
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(logs, key = { it.id }) { l ->
                                    Row {
                                        Text(shamsiDateTime(l.time), color = C.TextLo, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(76.dp))
                                        Text(l.message, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRefresh) {
        var newUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRefresh = false },
            containerColor = C.Sheet,
            title = { Text("تازه کردن لینک") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("لینک جدید همین فایل را وارد کن؛ بخش‌های دانلودشده حفظ می‌شود.", style = MaterialTheme.typography.bodySmall, color = C.TextLo)
                    OutlinedTextField(
                        newUrl, { newUrl = it }, Modifier.fillMaxWidth(),
                        label = { Text("لینک جدید") }, colors = glassFieldColors()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newUrl.trim().startsWith("http", ignoreCase = true),
                    onClick = {
                        vm.refreshLink(d.id, newUrl.trim()) { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
                        showRefresh = false
                    }
                ) { Text("جایگزین کن") }
            },
            dismissButton = { TextButton({ showRefresh = false }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, ltr: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = C.TextLo)
        SelectionContainer {
            val st = MaterialTheme.typography.bodyMedium
            Text(
                value,
                style = if (ltr) st.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) else st
            )
        }
    }
}

@Composable
private fun SpeedChart(points: List<Long>, modifier: Modifier) {
    val maxV = (points.maxOrNull() ?: 0L).coerceAtLeast(1024L).toFloat()
    Canvas(modifier) {
        repeat(4) { i ->
            val y = size.height * i / 3f
            drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, y), Offset(size.width, y), 1f)
        }
        if (points.size < 2) return@Canvas
        val step = size.width / 59f
        val n = points.size
        fun x(i: Int) = size.width - (n - 1 - i) * step
        fun y(v: Long) = size.height - (v / maxV) * (size.height * 0.92f)

        val line = Path().apply {
            moveTo(x(0), y(points[0]))
            for (i in 1 until n) lineTo(x(i), y(points[i]))
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(x(n - 1), size.height)
            lineTo(x(0), size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(C.Cyan.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, C.Cyan, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}
