package com.yousef.dlmanager.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.documentfile.provider.DocumentFile
import com.yousef.dlmanager.data.DownloadEntity
import java.io.File
import java.io.IOException

object Storage {

    fun fileNameFor(url: String): String {
        val raw = URLUtil.guessFileName(url, null, null)
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "download_${System.currentTimeMillis()}" }
    }

    fun tempFile(ctx: Context, name: String): File {
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "downloads").apply { mkdirs() }
        return File(dir, "${System.currentTimeMillis()}_$name.part")
    }

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun persistTree(ctx: Context, uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    }

    /** فایل کامل‌شده را به مقصد نهایی منتقل می‌کند و آدرس content:// آن را برمی‌گرداند */
    fun finalize(ctx: Context, d: DownloadEntity, treeUri: String?): String {
        val src = File(d.savePath)
        if (!src.exists()) throw IOException("فایل موقت پیدا نشد")
        val mime = mimeOf(d.fileName)
        val resolver = ctx.contentResolver

        val dest: Uri
        var pendingMedia = false
        if (treeUri != null) {
            val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))
            dest = tree?.takeIf { it.canWrite() }?.createFile(mime, d.fileName)?.uri
                ?: throw IOException("نوشتن در پوشه انتخاب‌شده ممکن نیست")
        } else {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, d.fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DLManager")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            dest = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("ساخت فایل در MediaStore ناموفق بود")
            pendingMedia = true
        }

        try {
            resolver.openOutputStream(dest, "w")!!.use { out ->
                src.inputStream().use { it.copyTo(out, 64 * 1024) }
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(dest, null, null) }
            throw e
        }
        if (pendingMedia) {
            val v = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(dest, v, null, null)
        }
        src.delete()
        return dest.toString()
    }
}
