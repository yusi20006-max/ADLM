package com.yousef.dlmanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yousef.dlmanager.ui.components.*
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.formatBytes
import com.yousef.dlmanager.util.kindOf
import com.yousef.dlmanager.util.toFa

sealed interface PostState {
    data object Loading : PostState
    data class Found(val items: List<Sniffed>) : PostState
    data class Failed(val msg: String) : PostState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostSheet(state: PostState, onDownload: (List<Sniffed>) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Sheet, contentColor = C.TextHi) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("فایل‌های پست", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            when (state) {
                PostState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = C.Cyan, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("در حال خواندن پست…", color = C.TextLo)
                }
                is PostState.Failed -> Text(state.msg, color = C.Amber, style = MaterialTheme.typography.bodyMedium)
                is PostState.Found -> {
                    GlassButton(
                        "دانلود همه (${state.items.size})".toFa(),
                        Modifier.fillMaxWidth(),
                        Icons.Rounded.Download
                    ) { onDownload(state.items); onDismiss() }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.items, key = { it.url }) { s ->
                            val kind = kindOf(s.name)
                            GlassCard(Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(kind.icon(), null, tint = kind.tint())
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                        val info = listOfNotNull(
                                            if (s.size > 0) formatBytes(s.size) else null,
                                            runCatching { android.net.Uri.parse(s.url).host }.getOrNull()
                                        ).joinToString(" • ")
                                        Text(info, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = C.TextLo)
                                    }
                                    GlassButton("دانلود") { onDownload(listOf(s)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
