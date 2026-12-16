package com.yousef.dlmanager.engine

import com.yousef.dlmanager.data.*
import com.yousef.dlmanager.util.withHeaders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class Progress(
    val id: Long,
    val downloaded: Long,
    val total: Long,
    val speedBps: Long,
    val chunkBytes: List<Long>
)

class DownloadEngine(private val dao: DownloadDao) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()

    private val _progress = MutableStateFlow<Map<Long, Progress>>(emptyMap())
    val progress: StateFlow<Map<Long, Progress>> = _progress

    @Volatile var speedLimitBps: Long = 0L          // 0 = نامحدود
    @Volatile var maxRetries: Int = 5
    @Volatile var onCompleted: (suspend (Long) -> Unit)? = null

    fun isActive(id: Long) = jobs[id]?.isActive == true

    fun start(id: Long) {
        if (isActive(id)) return
        jobs[id] = scope.launch { run(id) }
    }

    fun pause(id: Long) {
        jobs.remove(id)?.cancel()
        scope.launch {
            val d = dao.get(id) ?: return@launch
            if (d.status == Status.DOWNLOADING) dao.updateStatus(id, Status.PAUSED)
            log(id, "دانلود متوقف شد")
        }
    }

    /** بازگرداندن به صف بدون از دست رفتن بخش‌های دانلودشده */
    fun requeue(id: Long) {
        jobs.remove(id)?.cancel()
        scope.launch {
            dao.updateStatus(id, Status.QUEUED)
            _progress.update { it - id }
            log(id, "به صف برگشت")
        }
    }

    fun cancel(id: Long, deleteFile: Boolean = true) {
        jobs.remove(id)?.cancel()
        scope.launch {
            val d = dao.get(id)
            if (d != null && deleteFile) File(d.savePath).delete()
            dao.delete(id)
            _progress.update { it - id }
        }
    }

    fun pauseAll() = jobs.keys.toList().forEach { pause(it) }

    private suspend fun log(id: Long, msg: String) = dao.insertLog(LogEntity(downloadId = id, message = msg))

    private suspend fun run(id: Long) {
        var d = dao.get(id) ?: return
        try {
            dao.updateStatus(id, Status.DOWNLOADING)
            log(id, "اتصال به سرور…")

            if (d.totalBytes <= 0 || dao.chunks(id).isEmpty()) {
                d = probe(d)
                prepareChunks(d)
            }
            val file = File(d.savePath)
            file.parentFile?.mkdirs()
            if (!file.exists() || file.length() != d.totalBytes && d.totalBytes > 0) {
                RandomAccessFile(file, "rw").use { if (d.totalBytes > 0) it.setLength(d.totalBytes) }
            }

            val chunks = dao.chunks(id)
            val counters = chunks.map { AtomicLong(it.downloaded) }
            val total = d.totalBytes

            val reporter = scope.launch {
                var lastBytes = counters.sumOf { it.get() }
                var lastT = System.nanoTime()
                while (isActive) {
                    delay(1000)
                    val now = System.nanoTime()
                    val cur = counters.sumOf { it.get() }
                    val speed = ((cur - lastBytes) * 1_000_000_000L) / (now - lastT).coerceAtLeast(1)
                    lastBytes = cur; lastT = now
                    dao.updateProgress(id, cur)
                    chunks.forEachIndexed { i, c -> dao.updateChunk(c.id, counters[i].get()) }
                    _progress.update {
                        it + (id to Progress(id, cur, total, speed.coerceAtLeast(0), counters.map { c -> c.get() }))
                    }
                }
            }

            try {
                coroutineScope {
                    chunks.forEachIndexed { i, c ->
                        launch { downloadChunk(d, c, counters[i]) }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    reporter.cancelAndJoin()
                    val cur = counters.sumOf { it.get() }
                    dao.updateProgress(id, cur)
                    chunks.forEachIndexed { i, c -> dao.updateChunk(c.id, counters[i].get()) }
                }
            }

            dao.updateProgress(id, d.totalBytes.takeIf { it > 0 } ?: file.length())
            onCompleted?.invoke(id)
            dao.updateStatus(id, Status.COMPLETED)
            log(id, "دانلود با موفقیت کامل شد")
            _progress.update { it - id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = friendlyError(e)
            dao.updateStatus(id, Status.FAILED, msg)
            log(id, "خطا: $msg")
            _progress.update { it - id }
        } finally {
            jobs.remove(id)
        }
    }

    private suspend fun probe(d: DownloadEntity): DownloadEntity {
        val req = Request.Builder().url(d.url).header("Range", "bytes=0-0").withHeaders(d.headers).build()
        client.newCall(req).execute().use { r ->
            log(d.id, "پاسخ سرور: HTTP ${r.code}")
            if (!r.isSuccessful) throw HttpError(r.code)
            val ranged = r.code == 206
            val total = if (ranged) {
                r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
            } else {
                r.header("Content-Length")?.toLongOrNull() ?: -1L
            }
            val upd = d.copy(
                totalBytes = total,
                acceptRanges = ranged && total > 0,
                threads = if (ranged && total > 0) d.threads else 1
            )
            dao.update(upd)
            log(d.id, if (upd.acceptRanges) "سرور از Resume پشتیبانی می‌کند" else "سرور از Resume پشتیبانی نمی‌کند؛ دانلود تک‌تردی")
            return upd
        }
    }

    private suspend fun prepareChunks(d: DownloadEntity) {
        dao.deleteChunks(d.id)
        val list = if (!d.acceptRanges || d.totalBytes <= 0) {
            listOf(ChunkEntity(downloadId = d.id, idx = 0, start = 0, end = if (d.totalBytes > 0) d.totalBytes - 1 else -1))
        } else {
            val n = d.threads.coerceIn(1, 16)
            val size = d.totalBytes / n
            (0 until n).map { i ->
                val s = i * size
                val e = if (i == n - 1) d.totalBytes - 1 else s + size - 1
                ChunkEntity(downloadId = d.id, idx = i, start = s, end = e)
            }
        }
        dao.insertChunks(list)
    }

    private suspend fun downloadChunk(d: DownloadEntity, c: ChunkEntity, counter: AtomicLong) {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val done = counter.get()
            val from = c.start + done
            if (c.end >= 0 && from > c.end) return
            try {
                val rb = Request.Builder().url(d.url).withHeaders(d.headers)
                if (d.acceptRanges) {
                    rb.header("Range", "bytes=$from-${if (c.end >= 0) c.end else ""}")
                }
                client.newCall(rb.build()).execute().use { r ->
                    if (!r.isSuccessful) throw HttpError(r.code)
                    if (d.acceptRanges && r.code != 206) throw IOException("سرور Range را نادیده گرفت")
                    val body = r.body ?: throw IOException("پاسخ خالی")
                    RandomAccessFile(File(d.savePath), "rw").use { raf ->
                        raf.seek(from)
                        val buf = ByteArray(32 * 1024)
                        val src = body.byteStream()
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = src.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            counter.addAndGet(n.toLong())
                            throttle(n)
                        }
                    }
                }
                if (c.end < 0 || counter.get() >= c.end - c.start + 1) return
                throw IOException("اتصال زودتر از موعد بسته شد")
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpError) {
                if (e.code in listOf(401, 403, 404, 410) || attempt >= maxRetries) throw e
                attempt++
                backoff(d.id, attempt, e)
            } catch (e: Exception) {
                if (attempt >= maxRetries) throw e
                attempt++
                backoff(d.id, attempt, e)
            }
        }
    }

    private suspend fun backoff(id: Long, attempt: Int, e: Exception) {
        log(id, "تلاش مجدد $attempt از $maxRetries (${e.message})")
        delay(1000L * attempt * attempt)
    }

    private suspend fun throttle(bytes: Int) {
        val limit = speedLimitBps
        if (limit <= 0) return
        val activeThreads = jobs.size.coerceAtLeast(1) * 8
        val perThread = (limit / activeThreads).coerceAtLeast(1024)
        delay((bytes * 1000L / perThread).coerceAtMost(500))
    }

    /** جایگزینی لینک منقضی‌شده بدون از دست رفتن بخش‌های دانلودشده */
    suspend fun refreshLink(id: Long, newUrl: String) {
        val d = dao.get(id) ?: return
        val req = Request.Builder().url(newUrl).header("Range", "bytes=0-0").withHeaders(d.headers).build()
        client.newCall(req).execute().use { r ->
            val total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                ?: r.header("Content-Length")?.toLongOrNull() ?: -1
            if (!r.isSuccessful) throw HttpError(r.code)
            if (d.totalBytes > 0 && total != d.totalBytes) {
                throw IOException("حجم فایل لینک جدید با فایل قبلی یکسان نیست")
            }
        }
        dao.updateUrl(id, newUrl)
        log(id, "لینک جدید جایگزین شد")
    }

    class HttpError(val code: Int) : IOException("HTTP $code")

    private fun friendlyError(e: Exception): String = when {
        e is HttpError && e.code == 403 -> "دسترسی ممنوع است (۴۰۳)؛ لینک احتمالاً منقضی شده"
        e is HttpError && e.code == 404 -> "فایل در سرور پیدا نشد (۴۰۴)"
        e is HttpError -> "خطای سرور (${e.code})"
        e is java.net.UnknownHostException -> "اتصال اینترنت برقرار نیست"
        e is java.net.SocketTimeoutException -> "زمان اتصال به پایان رسید"
        e.message?.contains("ENOSPC") == true -> "حافظه دستگاه پر شده است"
        else -> e.message ?: "خطای نامشخص"
    }
}
