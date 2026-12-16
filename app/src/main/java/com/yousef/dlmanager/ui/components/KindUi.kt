package com.yousef.dlmanager.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.ui.theme.C
import com.yousef.dlmanager.util.Kind

fun Kind.icon(): ImageVector = when (this) {
    Kind.VIDEO -> Icons.Rounded.Movie
    Kind.AUDIO -> Icons.Rounded.MusicNote
    Kind.ARCHIVE -> Icons.Rounded.FolderZip
    Kind.APK -> Icons.Rounded.Android
    Kind.DOC -> Icons.Rounded.Description
    Kind.OTHER -> Icons.Rounded.InsertDriveFile
}

fun Kind.tint(): Color = when (this) {
    Kind.VIDEO -> C.Violet
    Kind.AUDIO -> C.Amber
    Kind.ARCHIVE -> C.Cyan
    Kind.APK -> C.Green
    Kind.DOC -> Color(0xFFFF8FB1)
    Kind.OTHER -> C.TextLo
}

fun statusLabel(s: Int): String = when (s) {
    Status.DOWNLOADING -> "در حال دانلود"
    Status.PAUSED -> "متوقف"
    Status.COMPLETED -> "کامل شده"
    Status.FAILED -> "ناموفق"
    else -> "در صف"
}

fun statusColor(s: Int): Color = when (s) {
    Status.DOWNLOADING -> C.Cyan
    Status.PAUSED, Status.QUEUED -> C.Amber
    Status.COMPLETED -> C.Green
    else -> C.Red
}
