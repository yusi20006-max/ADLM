package com.yousef.dlmanager.util

enum class Kind(val label: String) {
    VIDEO("ویدئو"), AUDIO("صوتی"), ARCHIVE("فشرده"), APK("APK"), DOC("اسناد"), OTHER("سایر")
}

fun kindOf(name: String): Kind = when (name.substringAfterLast('.', "").lowercase()) {
    "mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "ts", "m4v" -> Kind.VIDEO
    "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma" -> Kind.AUDIO
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso" -> Kind.ARCHIVE
    "apk", "xapk", "apks", "aab" -> Kind.APK
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv" -> Kind.DOC
    else -> Kind.OTHER
}
