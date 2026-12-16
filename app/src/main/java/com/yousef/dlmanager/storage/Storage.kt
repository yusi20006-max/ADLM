package com.yousef.dlmanager.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.documentfile.provider.DocumentFile
import com.yousef.dlmanager.data.DownloadEntity
import java.io.Closeable
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

object Storage {

    const val FOLDER = "ADLM"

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

    /** دسترسی نوشتن تصادفی (در هر آفست) به فایل مقصد، چه content:// چه مسیر عادی */
    class Sink(
        val channel: FileChannel,
        val fd: FileDescriptor,
        private val owners: List<Closeable>
    ) : Closeable {
        override fun close() {
            owners.forEach { runCatching { it.close() } }
        }
    }

    fun openSink(ctx: Context, path: String): Sink {
        if (path.startsWith("content://")) {
            val pfd = ctx.contentResolver.openFileDescriptor(Uri.parse(path), "rw")
                ?: throw IOException("باز کردن فایل مقصد ممکن نیست")
            val fos = FileOutputStream(pfd.fileDescriptor)
            val ch = fos.channel
            return Sink(ch, pfd.fileDescriptor, listOf(ch, pfd))
        }
        val f = File(path).apply { parentFile?.mkdirs() }
        val raf = RandomAccessFile(f, "rw")
        return Sink(raf.channel, raf.fd, listOf(raf))
    }

    private fun isSeekable(ctx: Context, uri: Uri): Boolean = try {
        openSink(ctx, uri.toString()).use { Os.lseek(it.fd, 0, OsConstants.SEEK_CUR) }
        true
    } catch (e: Exception) {
        false
    }

    private fun createDocument(ctx: Context, name: String, treeUri: String?): Uri {
        val mime = mimeOf(name)
        if (treeUri != null) {
            val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))
            return tree?.takeIf { it.canWrite() }?.createFile(mime, name)?.uri
                ?: throw IOException("نوشتن در پوشه انتخاب‌شده ممکن نیست")
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.Downloads.IS_PENDING, 1)
            put(MediaStore.MediaColumns.DATE_EXPIRES, System.currentTimeMillis() / 1000 + 30L * 24 * 3600)
        }
        return ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("ساخت فایل در MediaStore ناموفق بود")
    }

    /**
     * فایل مقصد نهایی را از همان ابتدا می‌سازد و آدرس آن را برمی‌گرداند.
     * اگر مقصد از نوشتن تصادفی پشتیبانی نکند، به فایل موقت (روش قدیمی) برمی‌گردد.
     */
    fun createDestination(ctx: Context, d: DownloadEntity, treeUri: String?): String {
        val uri = createDocument(ctx, d.fileName, treeUri)
        if (isSeekable(ctx, uri)) return uri.toString()
        deleteQuiet(ctx, uri.toString())
        return tempFile(ctx, d.fileName).absolutePath
    }

    /** آماده‌سازی فایل تازه: خالی کردن و رزرو فضا. اگر جا نباشد همان لحظه خطا می‌دهد */
    fun prepare(ctx: Context, path: String, total: Long) {
        openSink(ctx, path).use { s ->
            try {
                Os.ftruncate(s.fd, 0)
                if (total > 0) {
                    try {
                        Os.posix_fallocate(s.fd, 0, total)
                    } catch (e: ErrnoException) {
                        if (e.errno == OsConstants.ENOSPC) throw e
                        runCatching { Os.ftruncate(s.fd, total) }
                    }
                }
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.ENOSPC) throw IOException("ENOSPC")
            }
        }
    }

    /** برای MediaStore فایل از حالت «در حال ساخت» خارج و در گالری/فایل‌منیجر دیده می‌شود */
    fun markComplete(ctx: Context, path: String) {
        val uri = Uri.parse(path)
        if (uri.authority != MediaStore.AUTHORITY) return
        val v = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        ctx.contentResolver.update(uri, v, null, null)
    }

    fun deleteQuiet(ctx: Context, path: String) {
        runCatching {
            if (path.startsWith("content://")) {
                val uri = Uri.parse(path)
                if (uri.authority == MediaStore.AUTHORITY) ctx.contentResolver.delete(uri, null, null)
                else DocumentsContract.deleteDocument(ctx.contentResolver, uri)
            } else if (path.isNotBlank()) {
                File(path).delete()
            }
        }
    }

    /** مسیر قدیمی: انتقال فایل موقت به مقصد نهایی (فقط برای دانلودهای نیمه‌کاره نسخه قبل و مقصدهای ناسازگار) */
    fun finalize(ctx: Context, d: DownloadEntity, treeUri: String?): String {
        val src = File(d.savePath)
        if (!src.exists()) throw IOException("فایل موقت پیدا نشد")
        val dest = createDocument(ctx, d.fileName, treeUri)
        try {
            ctx.contentResolver.openOutputStream(dest, "w")!!.use { out ->
                src.inputStream().use { it.copyTo(out, 64 * 1024) }
            }
        } catch (e: Exception) {
            deleteQuiet(ctx, dest.toString())
            throw e
        }
        markComplete(ctx, dest.toString())
        src.delete()
        return dest.toString()
    }
}
