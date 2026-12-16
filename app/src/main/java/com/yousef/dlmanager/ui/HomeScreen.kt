package com.yousef.dlmanager.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yousef.dlmanager.data.ChunkEntity
import com.yousef.dlmanager.data.DownloadEntity
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.engine.Progress
import com.yousef.dlmanager.storage.Storage
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.*

@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (Long) -> Unit) {
    val list by vm.visible.collectAsStateWithLifecycle()
    val all by vm.downloads.collectAsStateWithLifecycle()
    val prog by vm.progress.collectAsStateWithLifecycle()
    val chunks by vm.chunks.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    BackHandler(selection.isNotEmpty()) { vm.clearSelection() }

    Column(Modifier.fillMaxSize()) {
        if (selection.isEmpty()) {
            Header(
                vm,
                speed = prog.values.sumOf { it.speedBps },
                active = all.count { it.status == Status.DOWNLOADING }
            )
        } else {
            SelectionBar(
                count = selection.size,
                onClose = vm::clearSelection,
                onAll = vm::selectAll,
                onStart = vm::startSelected,
                onPause = vm::pauseSelected,
                onDelete = { confirmDelete = true }
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(Filter.entries) { f ->
                GlassChip(f.label, f == filter) { vm.filter.value = f }
            }
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.CloudDownload, null, tint = C.TextLo, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("دانلودی وجود ندارد", color = C.TextLo, style = MaterialTheme.typography.titleMedium)
                    Text("با دکمه + لینک جدید اضافه کن", color = C.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 170.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(list, key = { it.id }) { d ->
                    DownloadCard(
                        d = d,
                        p = prog[d.id],
                        chunks = chunks[d.id].orEmpty(),
                        selected = d.id in selection,
                        selectionMode = selection.isNotEmpty(),
                        onClick = { if (selection.isNotEmpty()) vm.toggleSelect(d.id) else onOpen(d.id) },
                        onLongClick = { vm.toggleSelect(d.id) },
                        onToggle = { vm.toggle(d) },
                        onDelete = { vm.delete(d.id) }
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = C.Sheet,
            title = { Text("حذف دانلودها") },
            text = { Text("${selection.size} مورد حذف شود؟ فایل‌های ناتمام پاک می‌شوند و فایل‌های کامل‌شده سر جایشان می‌مانند.".toFa()) },
            confirmButton = {
                TextButton({ vm.deleteSelected(); confirmDelete = false }) { Text("حذف", color = C.Red) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun Header(vm: MainViewModel, speed: Long, active: Int) {
    var searching by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val query by vm.query.collectAsStateWithLifecycle()

    GlassCard(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("سرعت کل", style = MaterialTheme.typography.labelMedium, color = C.TextLo)
                    Text(formatSpeed(speed), style = MaterialTheme.typography.titleLarge, color = C.Cyan)
                    Text("$active فایل فعال".toFa(), style = MaterialTheme.typography.bodySmall, color = C.TextLo)
                }
                IconButton({ searching = !searching; if (!searching) vm.query.value = "" }) {
                    Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, null)
                }
                Box {
                    IconButton({ sortMenu = true }) { Icon(Icons.Rounded.SwapVert, null) }
                    DropdownMenu(sortMenu, { sortMenu = false }, Modifier.background(Color(0xFF151A28))) {
                        SortBy.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.label) },
                                onClick = { vm.sort.value = s; sortMenu = false }
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.query.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("جستجوی نام فایل…") },
                    colors = glassFieldColors(),
                    shape = RoundedCornerShape(16.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("شروع همه", Modifier.weight(1f), Icons.Rounded.PlayArrow, C.Green) { vm.startAll() }
                GlassButton("توقف همه", Modifier.weight(1f), Icons.Rounded.Pause, C.Amber) { vm.pauseAll() }
            }
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int, onClose: () -> Unit, onAll: () -> Unit,
    onStart: () -> Unit, onPause: () -> Unit, onDelete: () -> Unit
) {
    GlassCard(Modifier.fillMaxWidth().padding(16.dp, 12.dp), fill = 0.08f) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Rounded.Close, null) }
            Text("$count انتخاب".toFa(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onAll) { Icon(Icons.Rounded.SelectAll, null) }
            IconButton(onStart) { Icon(Icons.Rounded.PlayArrow, null, tint = C.Green) }
            IconButton(onPause) { Icon(Icons.Rounded.Pause, null, tint = C.Amber) }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, null, tint = C.Red) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun LazyItemScope.DownloadCard(
    d: DownloadEntity,
    p: Progress?,
    chunks: List<ChunkEntity>,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val ctx = LocalContext.current
    val toggleNow by rememberUpdatedState(onToggle)
    val deleteNow by rememberUpdatedState(onDelete)
    val swipe = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            when (v) {
                SwipeToDismissBoxValue.StartToEnd -> { deleteNow(); true }
                SwipeToDismissBoxValue.EndToStart -> { toggleNow(); false }
                else -> false
            }
        }
    )

    val kind = kindOf(d.fileName)
    val total = d.totalBytes
    val done = if (d.status == Status.COMPLETED) total else (p?.downloaded ?: d.downloadedBytes)
    val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
    val speed = p?.speedBps ?: 0L
    val lengths = chunks.map { if (it.end >= 0) it.end - it.start + 1 else total.coerceAtLeast(1) }
    val doneList = if (d.status == Status.COMPLETED) lengths else (p?.chunkBytes ?: chunks.map { it.downloaded })
    val color = statusColor(d.status)

    SwipeToDismissBox(
        state = swipe,
        modifier = Modifier.animateItem(),
        enableDismissFromStartToEnd = !selectionMode,
        enableDismissFromEndToStart = !selectionMode,
        backgroundContent = {
            val dir = swipe.dismissDirection
            val bg = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> C.Red.copy(alpha = 0.35f)
                SwipeToDismissBoxValue.EndToStart -> C.Amber.copy(alpha = 0.35f)
                else -> Color.Transparent
            }
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(bg).padding(horizontal = 24.dp),
                contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                if (dir != SwipeToDismissBoxValue.Settled) {
                    Icon(
                        if (dir == SwipeToDismissBoxValue.StartToEnd) Icons.Rounded.Delete
                        else if (d.status == Status.DOWNLOADING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null
                    )
                }
            }
        }
    ) {
        Box(
            Modifier
                .glass(RoundedCornerShape(22.dp), 0.06f, selected)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(kind.tint().copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) { Icon(kind.icon(), null, tint = kind.tint()) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        d.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall
                    )
                    val line = when (d.status) {
                        Status.DOWNLOADING -> if (speed > 0) formatSpeed(speed) else "در حال اتصال…"
                        Status.FAILED -> d.error ?: "ناموفق"
                        else -> statusLabel(d.status)
                    }
                    Text("$line • ${shamsiDate(d.createdAt)}", color = color, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SegmentedProgressBar(lengths, doneList, color)
                    Row {
                        Text(
                            if (total > 0) "${formatBytes(done)} از ${formatBytes(total)}" else formatBytes(done),
                            Modifier.weight(1f), color = C.TextLo, style = MaterialTheme.typography.labelSmall
                        )
                        val eta = if (speed > 0 && total > 0) " • " + formatEta((total - done) / speed) else ""
                        Text(
                            (if (total > 0) "$pct٪".toFa() else "") + eta,
                            color = C.TextLo, style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                when {
                    selectionMode -> Icon(
                        if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        null, tint = if (selected) C.Cyan else C.TextLo
                    )
                    d.status == Status.COMPLETED -> IconButton({
                        val ok = runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(Uri.parse(d.savePath), Storage.mimeOf(d.fileName))
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess
                        if (!ok) Toast.makeText(ctx, "برنامه‌ای برای باز کردن این فایل پیدا نشد", Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Rounded.FolderOpen, null, tint = C.Green) }
                    else -> IconButton(onToggle) {
                        Icon(
                            when (d.status) {
                                Status.DOWNLOADING -> Icons.Rounded.Pause
                                Status.FAILED -> Icons.Rounded.Refresh
                                else -> Icons.Rounded.PlayArrow
                            },
                            null, tint = color
                        )
                    }
                }
            }
        }
    }
}
