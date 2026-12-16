package com.yousef.dlmanager.engine

import android.content.Context
import com.yousef.dlmanager.data.*
import com.yousef.dlmanager.storage.Storage
import com.yousef.dlmanager.util.withHeaders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object HlsParser {
    data class Variant(val url: String, val bandwidth: Long, val height: Int)
    data class Key(val method: String, val uri: String?, val iv: ByteArray?)
    data class Segment(val url: String, val seq: Long, val key: Key?)
    data class Media(val segments: List<Segment>, val initUrl: String?, val ended: Boolean)

    private val attrRe = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")

    private fun attrs(s: String): Map<String, String> =
        attrRe.findAll(s).associate { it.groupValues[1] to it.groupValues[2].trim().trim('"') }

    fun isMaster(text: String) = text.contains("#EXT-X-STREAM-INF")

    fun resolve(base: String, ref: String): String =
        runCatching { base.toHttpUrl().resolve(ref)?.toString() }.getOrNull() ?: ref

    fun master(text: String, base: String): List<Variant> {
        val lines = text.lines().map { it.trim() }
        val out = mutableListOf<Variant>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF:")) {
                val a = attrs(lines[i].substringAfter(':'))
                var j = i + 1
                while (j < lines.size && (lines[j].isEmpty() || lines[j].startsWith("#"))) j++
                if (j < lines.size) {
                    val bw = a["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: a["BANDWIDTH"]?.toLongOrNull() ?: 0L
                    val h = a["RESOLUTION"]?.substringAfter('x')?.toIntOrNull() ?: 0
                    out += Variant(resolve(base, lines[j]), bw, h)
                }
                i = j
            }
            i++
        }
        return out.distinctBy { it.url }
    }

    private fun ivBytes(s: String): ByteArray {
        val hex = s.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
        return ByteArray(16) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun media(text: String, base: String): Media {
        var seq = 0L
        var key: Key? = null
        var init: String? = null
        var ended = false
        val segs = mutableListOf<Segment>()
        for (raw in text.lines()) {
            val l = raw.trim()
            when {
                l.isEmpty() -> {}
                l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = l.substringAfter(':').trim().toLongOrNull() ?: 0L
                l.startsWith("#EXT-X-KEY:") -> {
                    val a = attrs(l.substringAfter(':'))
                    val m = a["METHOD"] ?: "NONE"
                    key = if (m == "NONE") null
                    else Key(m, a["URI"]?.let { resolve(base, it) }, a["IV"]?.let { ivBytes(it) })
                }
                l.startsWith("#EXT-X-MAP:") -> {
                    val a = attrs(l.substringAfter(':'))
                    if (a["BYTERANGE"] != null) throw IOException("استریم‌های BYTERANGE پشتیبانی نمی‌شوند")
                    init = a["URI"]?.let { resolve(base, it) }
                }
                l.startsWith("#EXT-X-BYTERANGE") -> throw IOException("استریم‌های BYTERANGE پشتیبانی نمی‌شوند")
                l == "#EXT-X-ENDLIST" -> ended = true
                l.startsWith("#") -> {}
                else -> { segs += Segment(resolve(base, l), seq, key); seq++ }
            }
        }
        return Media(segs, init, ended)
    }
}

class HlsDownloader(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val client: OkHttpClient,
    private val throttle: suspend (Int) -> Unit,
    private val log: suspend (String) -> Unit,
    private val report: (Progress) -> Unit
) {
    private val rx = AtomicLong(0)
    private val mergedBytes = AtomicLong(0)
    private val mergedCount = AtomicInteger(0)

    /** فایل را کامل می‌کند و حجم نهایی را برمی‌گرداند */
    suspend fun download(d0: DownloadEntity): Long {
        var d = d0
        var playlistUrl = d.url
        var text = fetchText(playlistUrl, d.headers)
        if (!text.contains("#EXTM3U")) throw IOException("این آدرس لیست پخش HLS معتبر نیست")

        if (HlsParser.isMaster(text)) {
            val best = HlsParser.master(text, playlistUrl)
                .maxWithOrNull(compareBy<HlsParser.Variant>({ it.height }, { it.bandwidth }))
                ?: throw IOException("هیچ کیفیتی در لیست پخش پیدا نشد")
            log("کیفیت انتخاب‌شده: " + if (best.height > 0) "${best.height}p" else "${best.bandwidth / 1000} kbps")
            playlistUrl = best.url
            text = fetchText(playlistUrl, d.headers)
        }

        val media = HlsParser.media(text, playlistUrl)
        if (!media.ended) throw IOException("پخش زنده (Live) پشتیبانی نمی‌شود")
        val segs = media.segments
        if (segs.isEmpty()) throw IOException("لیست پخش خالی است")
        if (segs.any { it.key != null && it.key.method != "AES-128" }) {
            throw IOException("رمزنگاری این استریم (SAMPLE-AES) پشتیبانی نمی‌شود")
        }
        val n = segs.size
        log("تعداد قطعه‌ها: $n")

        val existing = dao.chunks(d.id).firstOrNull()
        val base = if (existing == null) 0L else d.downloadedBytes
        val startIdx = existing?.downloaded?.toInt()?.coerceIn(0, n) ?: 0

        if (existing == null) {
            val ext = if (media.initUrl != null) "mp4" else "ts"
            val name = d.fileName.substringBeforeLast('.', d.fileName) + "." + ext
            if (name != d.fileName) {
                dao.updateFileName(d.id, name)
                d = d.copy(fileName = name)
            }
            dao.updateProgress(d.id, 0)
        }

        if (!d.savePath.startsWith("content://") && base == 0L && !File(d.savePath).exists()) {
            val tree = ctx.dataStore.data.first()[SettingsKeys.TREE_URI]
            val path = Storage.createDestination(ctx, d, tree)
            dao.updateSavePath(d.id, path)
            d = d.copy(savePath = path)
            log("فایل مقصد ساخته شد")
        }

        if (existing == null) {
            Storage.prepare(ctx, d.savePath, 0)
            dao.insertChunks(listOf(ChunkEntity(downloadId = d.id, idx = 0, start = 0, end = -1, downloaded = 0)))
        }
        val chunkId = dao.chunks(d.id).first().id

        mergedBytes.set(base)
        mergedCount.set(startIdx)
        val tmp = File(ctx.cacheDir, "hls_${d.id}").apply { deleteRecursively(); mkdirs() }
        val ready = List(n) { CompletableDeferred<Unit>() }
        val window = Semaphore(12)
        val next = AtomicInteger(startIdx)
        val keys = HashMap<String, ByteArray>()
        val initUrl = media.initUrl
        val headers = d.headers
        val savePath = d.savePath
        val id = d.id

        try {
            coroutineScope {
                val rep = launch { reporter(id, n, base) }
                val workers = List(d.threads.coerceIn(2, 8)) {
                    launch(Dispatchers.IO) {
                        while (true) {
                            window.acquire()
                            val i = next.getAndIncrement()
                            if (i >= n) { window.release(); break }
                            try {
                                fetchTo(segs[i].url, headers, File(tmp, "$i.tmp"))
                                ready[i].complete(Unit)
                            } catch (e: Throwable) {
                                ready[i].completeExceptionally(e)
                                throw e
                            }
                        }
                    }
                }

                Storage.openSink(ctx, savePath).use { sink ->
                    val ch = sink.channel
                    var pos = base
                    if (initUrl != null && pos == 0L) {
                        val f = File(tmp, "init.tmp")
                        fetchTo(initUrl, headers, f)
                        f.inputStream().use { pos += copy(ch, it, pos) }
                        f.delete()
                        mergedBytes.set(pos)
                        dao.updateProgress(id, pos)
                    }
                    for (i in startIdx until n) {
                        ready[i].await()
                        val f = File(tmp, "$i.tmp")
                        open(segs[i], f, headers, keys).use { pos += copy(ch, it, pos) }
                        f.delete()
                        mergedBytes.set(pos)
                        mergedCount.set(i + 1)
                        dao.updateProgress(id, pos)
                        dao.updateChunk(chunkId, (i + 1).toLong())
                        window.release()
                    }
                }
                workers.forEach { it.cancel() }
                rep.cancel()
            }
        } finally {
            tmp.deleteRecursively()
        }
        return mergedBytes.get()
    }

    private suspend fun reporter(id: Long, n: Int, base: Long) {
        var lastB = 0L
        var lastT = System.nanoTime()
        while (true) {
            delay(1000)
            val now = System.nanoTime()
            val got = rx.get()
            val speed = ((got - lastB) * 1_000_000_000L / (now - lastT).coerceAtLeast(1)).coerceAtLeast(0)
            lastB = got; lastT = now
            val mc = mergedCount.get()
            val mb = mergedBytes.get()
            val est = if (mc > 0) mb * n / mc else 0L
            val cur = base + got
            val shown = if (est > 0) minOf(cur, est) else cur
            if (est > 0) dao.updateTotal(id, est)
            report(Progress(id, shown, if (est > 0) est else -1L, speed, listOf(shown)))
        }
    }

    private suspend fun <T> retrying(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: DownloadEngine.HttpError) {
                if (e.code in listOf(401, 403, 404, 410) || attempt >= 5) throw e
            } catch (e: Exception) {
                if (attempt >= 5) throw e
            }
            attempt++
            log("تلاش مجدد $attempt از 5")
            delay(1000L * attempt)
        }
    }

    private suspend fun fetchText(url: String, headers: String?): String = retrying {
        client.newCall(Request.Builder().url(url).withHeaders(headers).build()).execute().use { r ->
            if (!r.isSuccessful) throw DownloadEngine.HttpError(r.code)
            r.body?.string() ?: throw IOException("پاسخ خالی")
        }
    }

    private suspend fun fetchBytes(url: String, headers: String?): ByteArray = retrying {
        client.newCall(Request.Builder().url(url).withHeaders(headers).build()).execute().use { r ->
            if (!r.isSuccessful) throw DownloadEngine.HttpError(r.code)
            r.body?.bytes() ?: throw IOException("پاسخ خالی")
        }
    }

    private suspend fun fetchTo(url: String, headers: String?, out: File) {
        retrying {
            var got = 0L
            try {
                client.newCall(Request.Builder().url(url).withHeaders(headers).build()).execute().use { r ->
                    if (!r.isSuccessful) throw DownloadEngine.HttpError(r.code)
                    val body = r.body ?: throw IOException("پاسخ خالی")
                    out.outputStream().use { os ->
                        val buf = ByteArray(32 * 1024)
                        val src = body.byteStream()
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val k = src.read(buf)
                            if (k < 0) break
                            os.write(buf, 0, k)
                            got += k
                            rx.addAndGet(k.toLong())
                            throttle(k)
                        }
                    }
                }
            } catch (e: Throwable) {
                rx.addAndGet(-got)
                throw e
            }
        }
    }

    private suspend fun open(
        seg: HlsParser.Segment, f: File, headers: String?, keys: MutableMap<String, ByteArray>
    ): InputStream {
        val k = seg.key ?: return f.inputStream()
        val uri = k.uri ?: throw IOException("آدرس کلید رمزنگاری پیدا نشد")
        val kb = keys[uri] ?: fetchBytes(uri, headers).also { keys[uri] = it }
        val iv = k.iv ?: ByteArray(16).also { arr ->
            var s = seg.seq
            for (x in 15 downTo 8) { arr[x] = (s and 0xff).toByte(); s = s shr 8 }
        }
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(kb, "AES"), IvParameterSpec(iv))
        return CipherInputStream(f.inputStream(), c)
    }

    private fun copy(ch: FileChannel, src: InputStream, start: Long): Long {
        val buf = ByteArray(64 * 1024)
        val bb = ByteBuffer.wrap(buf)
        var pos = start
        while (true) {
            val r = src.read(buf)
            if (r < 0) break
            bb.clear()
            bb.limit(r)
            while (bb.hasRemaining()) pos += ch.write(bb, pos)
        }
        return pos - start
    }
}
