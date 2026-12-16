package com.yousef.dlmanager.ui

import android.app.Application
import android.content.ClipboardManager
import android.net.Uri
import android.webkit.CookieManager
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yousef.dlmanager.App
import com.yousef.dlmanager.data.*
import com.yousef.dlmanager.engine.Progress
import com.yousef.dlmanager.engine.HlsParser
import com.yousef.dlmanager.engine.QueueScheduler
import com.yousef.dlmanager.service.DownloadController
import com.yousef.dlmanager.storage.Storage
import com.yousef.dlmanager.util.Kind
import com.yousef.dlmanager.util.LinkUtil
import com.yousef.dlmanager.util.PostException
import com.yousef.dlmanager.util.PostResolver
import com.yousef.dlmanager.util.kindOf
import com.yousef.dlmanager.util.withHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

enum class Filter(val label: String, val kind: Kind? = null) {
    ALL("همه"), ACTIVE("در حال دانلود"), QUEUED("در صف"), PAUSED("متوقف‌شده"),
    FAILED("ناموفق"), DONE("تکمیل‌شده"),
    VIDEO("ویدئو", Kind.VIDEO), AUDIO("صوتی", Kind.AUDIO), ARCHIVE("فشرده", Kind.ARCHIVE),
    APK("APK", Kind.APK), DOC("اسناد", Kind.DOC)
}

enum class SortBy(val label: String) { DATE("جدیدترین"), NAME("نام"), SIZE("حجم") }

data class Sniffed(
    val url: String,
    val name: String,
    val page: String?,
    val ua: String?,
    val size: Long = -1,
    val quality: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    private val dao = app.db.dao()
    private val engine = app.engine

    private fun <T> Flow<T>.hot(init: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val downloads = dao.observeAll().hot(emptyList())
    val chunks = dao.observeAllChunks().map { l -> l.groupBy { it.downloadId } }.hot(emptyMap())
    val progress: StateFlow<Map<Long, Progress>> = engine.progress

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(Filter.ALL)
    val sort = MutableStateFlow(SortBy.DATE)
    val selection = MutableStateFlow<Set<Long>>(emptySet())
    val pendingUrl = MutableStateFlow<String?>(null)
    val history = MutableStateFlow<Map<Long, List<Long>>>(emptyMap())

    val treeUri = app.dataStore.data.map { it[SettingsKeys.TREE_URI] }.hot<String?>(null)
    val speedLimit = app.dataStore.data.map { it[SettingsKeys.SPEED_LIMIT] ?: 0L }.hot(0L)

    val queues = dao.observeQueues().hot(emptyList())
    val wifiOnly = app.wifiOnly.hot(false)
    val clipWatch = app.dataStore.data.map { it[SettingsKeys.CLIP_WATCH] ?: true }.hot(true)
    val clipUrl = MutableStateFlow<String?>(null)
    val sniffed = MutableStateFlow<List<Sniffed>>(emptyList())
    @Volatile var browserUrl: String = "https://www.google.com"
    private var lastClip: String? = null
    private val http = OkHttpClient()

    val visible = combine(downloads, query, filter, sort) { list, q, f, s ->
        val l = list.filter { matches(it, f) && (q.isBlank() || it.fileName.contains(q.trim(), true)) }
        when (s) {
            SortBy.DATE -> l.sortedByDescending { it.createdAt }
            SortBy.NAME -> l.sortedBy { it.fileName.lowercase() }
            SortBy.SIZE -> l.sortedByDescending { it.totalBytes }
        }
    }.hot(emptyList())

    init {
        viewModelScope.launch {
            while (true) {
                delay(1000)
                val p = engine.progress.value
                history.update { h ->
                    p.mapValues { (id, pr) -> ((h[id] ?: emptyList()) + pr.speedBps).takeLast(60) }
                }
            }
        }
    }

    private fun matches(d: DownloadEntity, f: Filter) = when (f) {
        Filter.ALL -> true
        Filter.ACTIVE -> d.status == Status.DOWNLOADING
        Filter.QUEUED -> d.status == Status.QUEUED
        Filter.PAUSED -> d.status == Status.PAUSED
        Filter.FAILED -> d.status == Status.FAILED
        Filter.DONE -> d.status == Status.COMPLETED
        else -> kindOf(d.fileName) == f.kind
    }

    fun logs(id: Long) = dao.observeLogs(id)

    fun add(urls: List<String>, threads: Int, queueId: Long = 1) {
        val posts = urls.filter { PostResolver.isPost(it) }
        if (posts.isNotEmpty()) openPost(posts.first())
        viewModelScope.launch {
            urls.filter { !PostResolver.isPost(it) }
                .forEach { DownloadController.enqueue(app, it, threads, queueId) }
        }
    }

    fun start(id: Long) = app.queues.manualStart(id)
    fun pause(id: Long) = engine.pause(id)
    fun delete(id: Long) = engine.cancel(id)

    fun toggle(d: DownloadEntity) {
        when (d.status) {
            Status.DOWNLOADING -> pause(d.id)
            Status.COMPLETED -> Unit
            else -> start(d.id)
        }
    }

    fun startAll() {
        viewModelScope.launch {
            downloads.value
                .filter { it.status == Status.PAUSED || it.status == Status.FAILED }
                .forEach { dao.updateStatus(it.id, Status.QUEUED) }
            app.queues.kick()
        }
    }

    fun pauseAll() = engine.pauseAll()

    fun toggleSelect(id: Long) = selection.update { if (id in it) it - id else it + id }
    fun clearSelection() { selection.value = emptySet() }
    fun selectAll() { selection.value = visible.value.map { it.id }.toSet() }

    fun startSelected() {
        val ids = selection.value
        downloads.value.filter { it.id in ids && it.status != Status.COMPLETED && it.status != Status.DOWNLOADING }
            .forEach { start(it.id) }
        clearSelection()
    }

    fun pauseSelected() { selection.value.forEach { pause(it) }; clearSelection() }
    fun deleteSelected() { selection.value.forEach { delete(it) }; clearSelection() }

    fun refreshLink(id: Long, url: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val msg = try {
                withContext(Dispatchers.IO) { engine.refreshLink(id, url) }
                start(id)
                "لینک جایگزین شد و دانلود ادامه پیدا کرد"
            } catch (e: Exception) {
                e.message ?: "تازه کردن لینک ناموفق بود"
            }
            onDone(msg)
        }
    }

    suspend fun hash(d: DownloadEntity, algo: String): String = withContext(Dispatchers.IO) {
        val md = MessageDigest.getInstance(algo)
        val stream = if (d.savePath.startsWith("content://"))
            app.contentResolver.openInputStream(Uri.parse(d.savePath))
        else File(d.savePath).inputStream()
        stream!!.use { s ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    fun setTree(uri: Uri) {
        viewModelScope.launch {
            runCatching { Storage.persistTree(app, uri) }
            app.dataStore.edit { it[SettingsKeys.TREE_URI] = uri.toString() }
        }
    }

    fun clearTree() {
        viewModelScope.launch { app.dataStore.edit { it.remove(SettingsKeys.TREE_URI) } }
    }

    fun setSpeedLimit(bps: Long) {
        engine.speedLimitBps = bps
        viewModelScope.launch { app.dataStore.edit { it[SettingsKeys.SPEED_LIMIT] = bps } }
    }

    // ---- صف‌ها ----
    private suspend fun resched() = QueueScheduler.reschedule(app, dao.queues())

    fun saveQueue(q: QueueEntity) { viewModelScope.launch { dao.updateQueue(q); resched() } }
    fun addQueue(name: String) { viewModelScope.launch { dao.insertQueue(QueueEntity(name = name)) } }
    fun deleteQueue(id: Long) {
        if (id == 1L) return
        viewModelScope.launch { dao.moveQueue(id, 1); dao.deleteQueue(id); resched() }
    }

    fun setWifiOnly(v: Boolean) { viewModelScope.launch { app.dataStore.edit { it[SettingsKeys.WIFI_ONLY] = v } } }
    fun setClipWatch(v: Boolean) { viewModelScope.launch { app.dataStore.edit { it[SettingsKeys.CLIP_WATCH] = v } } }

    // ---- کلیپ‌بورد (فقط وقتی پنجره فوکوس دارد) ----
    fun checkClipboard() {
        viewModelScope.launch {
            if (app.dataStore.data.first()[SettingsKeys.CLIP_WATCH] == false) return@launch
            val cm = app.getSystemService(ClipboardManager::class.java)
            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString()
            val url = LinkUtil.firstUrl(text) ?: return@launch
            if (url == lastClip || !(LinkUtil.isFile(url) || PostResolver.isPost(url))) return@launch
            lastClip = url
            if (downloads.value.none { it.url == url }) clipUrl.value = url
        }
    }

    // ---- لینک پست کانال (تلگرام / ایتا / بله) ----
    val post = MutableStateFlow<PostState?>(null)
    private var postJob: kotlinx.coroutines.Job? = null

    fun closePost() { postJob?.cancel(); post.value = null }

    fun openPost(url: String) {
        postJob?.cancel()
        post.value = PostState.Loading
        postJob = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { PostResolver.resolve(app.engine.client, url) } }
            val media = r.getOrNull()
            if (media == null) {
                val e = r.exceptionOrNull()
                post.value = PostState.Failed(
                    when (e) {
                        is PostException -> e.message ?: "خواندن پست ناموفق بود"
                        is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException ->
                            "اتصال به سرور برقرار نشد. اگر t.me فیلتر است، پروکسی را در تنظیمات فعال کن."
                        else -> e?.message ?: "خواندن پست ناموفق بود"
                    }
                )
                return@launch
            }
            val items = media.map { Sniffed(it.url, it.name, url, PostResolver.UA) }
            post.value = PostState.Found(items)
            items.forEach { s ->
                launch {
                    val size = probeSize(s)
                    post.update { st ->
                        if (st is PostState.Found)
                            st.copy(items = st.items.map { if (it.url == s.url) it.copy(size = size) else it })
                        else st
                    }
                }
            }
        }
    }

    fun downloadPost(items: List<Sniffed>) {
        viewModelScope.launch {
            items.forEach { s ->
                val th = if (s.size in 1L..(2L shl 20)) 1 else 8
                DownloadController.enqueue(app, s.url, th, 1, headersFor(s), s.name)
            }
        }
    }

    // ---- شکارچی لینک ----
    fun headersFor(s: Sniffed): String = buildString {
        s.ua?.let { append("User-Agent: ").append(it).append('\n') }
        s.page?.let { append("Referer: ").append(it).append('\n') }
        CookieManager.getInstance().getCookie(s.url)?.let { append("Cookie: ").append(it).append('\n') }
    }

    fun sniff(url: String, page: String?, ua: String?, name: String? = null) {
        if (sniffed.value.any { it.url == url }) return
        val s = Sniffed(url, name ?: Storage.fileNameFor(url), page, ua, quality = LinkUtil.quality(url))
        sniffed.update { if (it.any { x -> x.url == url }) it else it + s }
        viewModelScope.launch {
            val size = probeSize(s)
            sniffed.update { l -> l.map { if (it.url == url) it.copy(size = size) else it } }
        }
    }

    fun clearSniffed() { sniffed.value = emptyList() }

    fun download(s: Sniffed) {
        viewModelScope.launch { DownloadController.enqueue(app, s.url, 8, 1, headersFor(s), s.name) }
    }

    private suspend fun probeSize(s: Sniffed): Long = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(s.url).header("Range", "bytes=0-0").withHeaders(headersFor(s)).build()
            app.engine.client.newCall(req).execute().use { r ->
                r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                    ?: r.header("Content-Length")?.toLongOrNull() ?: -1L
            }
        }.getOrDefault(-1L)
    }
}
