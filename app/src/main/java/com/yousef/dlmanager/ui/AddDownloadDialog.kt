package com.yousef.dlmanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yousef.dlmanager.data.QueueEntity
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.toFa

private fun buildUrls(text: String, serial: Boolean, from: String, to: String): List<String> {
    val lines = text.lines().map { it.trim() }
        .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
    if (!serial) return lines
    val a = from.toIntOrNull() ?: return emptyList()
    val b = to.toIntOrNull() ?: return emptyList()
    if (b < a || b - a > 999) return emptyList()
    val width = b.toString().length
    return lines.filter { '*' in it }.flatMap { pat ->
        (a..b).map { n -> pat.replace("*", n.toString().padStart(width, '0')) }
    }
}

@Composable
fun AddDownloadDialog(
    initial: String,
    queues: List<QueueEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>, Int, Long) -> Unit
) {
    var queueId by remember { mutableLongStateOf(1L) }
    var text by remember { mutableStateOf(initial) }
    var serial by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf("20") }
    var threads by remember { mutableFloatStateOf(8f) }
    val urls = remember(text, serial, from, to) { buildUrls(text, serial, from, to) }
    val shape = RoundedCornerShape(28.dp)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .background(C.Sheet.copy(alpha = 0.95f), shape)
                .glass(shape, 0.07f)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("افزودن دانلود", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                label = { Text("لینک‌ها (هر خط یک لینک)") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                colors = glassFieldColors(),
                shape = RoundedCornerShape(16.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(serial, { serial = it }, colors = CheckboxDefaults.colors(checkedColor = C.Cyan))
                Text("تولید لینک سریالی با * ", style = MaterialTheme.typography.bodyMedium)
            }
            if (serial) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        from, { from = it.filter(Char::isDigit) }, Modifier.weight(1f),
                        label = { Text("از") }, singleLine = true, colors = glassFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        to, { to = it.filter(Char::isDigit) }, Modifier.weight(1f),
                        label = { Text("تا") }, singleLine = true, colors = glassFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Text(
                    "نمونه: https://site.com/file_*.zip",
                    style = MaterialTheme.typography.labelSmall, color = C.TextLo
                )
            }
            Column {
                Text("تعداد تردها: ${threads.toInt()}".toFa(), style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = threads, onValueChange = { threads = it },
                    valueRange = 1f..16f, steps = 14,
                    colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Cyan)
                )
            }
            if (queues.size > 1) {
                Text("صف", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    queues.forEach { q -> GlassChip(q.name, q.id == queueId) { queueId = q.id } }
                }
            }
            Text(
                if (urls.isEmpty()) "لینک معتبری وارد نشده است" else "${urls.size} لینک آماده دانلود".toFa(),
                style = MaterialTheme.typography.bodySmall,
                color = if (urls.isEmpty()) C.Amber else C.Green
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("شروع", Modifier.weight(1f), tint = C.Cyan, enabled = urls.isNotEmpty()) {
                    onConfirm(urls, threads.toInt(), queueId)
                }
                GlassButton("انصراف", Modifier.weight(1f), tint = C.TextLo) { onDismiss() }
            }
        }
    }
}
