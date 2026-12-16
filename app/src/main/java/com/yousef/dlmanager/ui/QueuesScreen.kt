package com.yousef.dlmanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yousef.dlmanager.data.DownloadEntity
import com.yousef.dlmanager.data.PostAction
import com.yousef.dlmanager.data.QueueEntity
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.toFa

private fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60).toFa()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueuesScreen(vm: MainViewModel) {
    val queues by vm.queues.collectAsStateWithLifecycle()
    val all by vm.downloads.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("صف‌ها", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            GlassButton("صف جدید", icon = Icons.Rounded.Add) { adding = true }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(queues, key = { it.id }) { q ->
                QueueCard(q, all.filter { it.queueId == q.id }, vm)
            }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            containerColor = C.Sheet,
            title = { Text("صف جدید") },
            text = {
                OutlinedTextField(
                    name, { name = it }, singleLine = true,
                    label = { Text("نام صف (مثلاً شبانه)") }, colors = glassFieldColors()
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.addQueue(name.trim()); adding = false }) { Text("ساخت") }
            },
            dismissButton = { TextButton({ adding = false }) { Text("انصراف") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueueCard(q: QueueEntity, items: List<DownloadEntity>, vm: MainViewModel) {
    var pick by remember { mutableStateOf<Int?>(null) }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(q.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${items.count { it.status == Status.DOWNLOADING }} فعال • " +
                            "${items.count { it.status == Status.QUEUED }} در انتظار • ${items.size} کل".toFa(),
                        style = MaterialTheme.typography.bodySmall, color = C.TextLo
                    )
                }
                if (q.id != 1L) IconButton({ vm.deleteQueue(q.id) }) { Icon(Icons.Rounded.Delete, null, tint = C.Red) }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("حداکثر دانلود هم‌زمان", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton({ vm.saveQueue(q.copy(maxConcurrent = (q.maxConcurrent - 1).coerceAtLeast(1))) }) {
                    Icon(Icons.Rounded.Remove, null)
                }
                Text(q.maxConcurrent.toString().toFa(), style = MaterialTheme.typography.titleMedium)
                IconButton({ vm.saveQueue(q.copy(maxConcurrent = (q.maxConcurrent + 1).coerceAtMost(5))) }) {
                    Icon(Icons.Rounded.Add, null)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("زمان‌بندی خودکار", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = q.scheduled,
                    onCheckedChange = { on ->
                        vm.saveQueue(
                            if (on) q.copy(startMinute = 120, endMinute = 360)
                            else q.copy(startMinute = -1, endMinute = -1)
                        )
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = C.Cyan, checkedThumbColor = C.Bg)
                )
            }
            if (q.scheduled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("شروع: ${fmt(q.startMinute)}", Modifier.weight(1f), tint = C.Green) { pick = 0 }
                    GlassButton("پایان: ${fmt(q.endMinute)}", Modifier.weight(1f), tint = C.Amber) { pick = 1 }
                }
            }

            Text("پس از اتمام صف", style = MaterialTheme.typography.labelMedium, color = C.TextLo)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    PostAction.NONE to "هیچ‌کاری",
                    PostAction.CLOSE_APP to "بستن برنامه",
                    PostAction.WIFI_OFF to "یادآوری خاموش کردن وای‌فای"
                ).forEach { (a, label) ->
                    GlassChip(label, q.postAction == a) { vm.saveQueue(q.copy(postAction = a)) }
                }
            }
        }
    }

    pick?.let { which ->
        TimeDialog(
            initial = if (which == 0) q.startMinute else q.endMinute,
            onDismiss = { pick = null }
        ) { m ->
            vm.saveQueue(if (which == 0) q.copy(startMinute = m) else q.copy(endMinute = m))
            pick = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val st = rememberTimePickerState(initial / 60, initial % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Sheet,
        text = { TimePicker(state = st) },
        confirmButton = { TextButton({ onPick(st.hour * 60 + st.minute) }) { Text("تأیید") } },
        dismissButton = { TextButton(onDismiss) { Text("انصراف") } }
    )
}
