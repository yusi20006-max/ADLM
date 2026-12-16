package com.yousef.dlmanager.util

import java.util.Locale

fun String.toFa(): String = buildString {
    for (c in this@toFa) append(if (c in '0'..'9') '۰' + (c - '0') else c)
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes بایت".toFa()
    val units = arrayOf("کیلوبایت", "مگابایت", "گیگابایت", "ترابایت")
    var v = bytes.toDouble()
    var i = -1
    do { v /= 1024; i++ } while (v >= 1024 && i < units.lastIndex)
    return (String.format(Locale.US, "%.1f", v).replace('.', '٫') + " " + units[i]).toFa()
}

fun formatSpeed(bps: Long): String = formatBytes(bps) + " بر ثانیه"

fun formatEta(seconds: Long): String = when {
    seconds < 60 -> "کمتر از یک دقیقه"
    seconds < 3600 -> "${seconds / 60} دقیقه".toFa()
    else -> "${seconds / 3600} ساعت و ${(seconds % 3600) / 60} دقیقه".toFa()
}
