package com.yousef.dlmanager.util

import okhttp3.Request

object LinkUtil {
    private val media = setOf(
        "m3u8",
        "mp4", "mkv", "webm", "avi", "mov", "3gp", "flv", "m4v",
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus"
    )
    private val files = media + setOf(
        "zip", "rar", "7z", "tar", "gz", "iso", "apk", "xapk",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub"
    )

    fun ext(url: String): String =
        url.substringBefore('#').substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun isMedia(url: String) = ext(url) in media
    fun isFile(url: String) = ext(url) in files

    fun firstUrl(text: String?): String? = text?.let { Regex("https?://\\S+").find(it)?.value }

    fun quality(url: String): String? {
        Regex("(?<![0-9])(\\d{3,4})[pP](?![a-zA-Z])").find(url)?.let { return "${it.groupValues[1]}p" }
        Regex("(\\d{3,4})x(\\d{3,4})").find(url)?.let { return "${it.groupValues[2]}p" }
        return null
    }
}

/** هدرها به شکل «Key: value» و هر کدام در یک خط ذخیره می‌شوند */
fun Request.Builder.withHeaders(raw: String?): Request.Builder {
    raw?.lineSequence()?.forEach { l ->
        val i = l.indexOf(':')
        if (i > 0) runCatching { header(l.substring(0, i).trim(), l.substring(i + 1).trim()) }
    }
    return this
}
