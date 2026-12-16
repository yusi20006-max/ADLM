package com.yousef.dlmanager.util

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class PostMedia(val url: String, val name: String)

class PostException(msg: String) : IOException(msg)

object PostResolver {
    const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val tgHosts = setOf("t.me", "telegram.me", "telegram.dog")
    private val otherHosts = setOf("eitaa.com", "ble.ir", "bale.ai")

    data class Ref(val host: String, val channel: String, val id: String, val priv: Boolean, val telegram: Boolean)

    fun parse(url: String): Ref? {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return null
        val tg = host in tgHosts
        if (!tg && host !in otherHosts) return null
        val seg = u.path.orEmpty().split('/').filter { it.isNotEmpty() }.toMutableList()
        if (tg && seg.firstOrNull() == "s") seg.removeAt(0)
        if (seg.size < 2 || !seg.last().all { it.isDigit() }) return null
        val priv = tg && seg[0] == "c"
        val channel = if (priv) seg[1] else seg[0]
        return Ref(host, channel, seg.last(), priv, tg)
    }

    fun isPost(url: String) = parse(url) != null

    private val videoRe = Regex("""<video[^>]*?\ssrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val sourceRe = Regex("""<source[^>]*?\ssrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val audioRe = Regex("""<audio[^>]*?\ssrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val photoRe = Regex("""tgme_widget_message_photo_wrap[^>]*background-image:\s*url\(['"]?([^'")]+)['"]?\)""", RegexOption.IGNORE_CASE)
    private val ogRe = Regex("""<meta[^>]+(?:property|name)=["']og:(video(?::url|:secure_url)?|audio|image)["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ogRe2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']og:(video(?::url|:secure_url)?|audio|image)["']""", RegexOption.IGNORE_CASE)
    private val hrefRe = Regex("""<a[^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private fun unescape(s: String) = s
        .replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    private fun fetch(client: OkHttpClient, url: String): String {
        val req = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept-Language", "fa,en;q=0.8")
            .build()
        client.newCall(req).execute().use { r ->
            if (r.code == 404) throw PostException("پست پیدا نشد")
            if (!r.isSuccessful) throw PostException("خطای سرور (${r.code})")
            return r.body?.string() ?: throw PostException("پاسخ خالی")
        }
    }

    /** تابع blocking است؛ از Dispatchers.IO صدا بزن */
    fun resolve(client: OkHttpClient, url: String): List<PostMedia> {
        val r = parse(url) ?: throw PostException("لینک پست معتبر نیست")
        if (r.priv) throw PostException("کانال‌های خصوصی (t.me/c/…) نیاز به ورود با حساب دارند و پشتیبانی نمی‌شوند")
        val page = if (r.telegram) "https://t.me/${r.channel}/${r.id}?embed=1&mode=tme" else url.trim()
        val html = fetch(client, page)

        val seen = LinkedHashMap<String, String>()
        fun add(raw: String, type: String) {
            val abs = page.toHttpUrlOrNull()?.resolve(unescape(raw).trim())?.toString() ?: return
            if (abs.startsWith("http")) seen.putIfAbsent(abs, type)
        }

        videoRe.findAll(html).forEach { add(it.groupValues[1], "video") }
        sourceRe.findAll(html).forEach { add(it.groupValues[1], "video") }
        audioRe.findAll(html).forEach { add(it.groupValues[1], "audio") }
        photoRe.findAll(html).forEach { add(it.groupValues[1], "photo") }

        val og = mutableListOf<Pair<String, String>>()
        ogRe.findAll(html).forEach { og += it.groupValues[1] to it.groupValues[2] }
        ogRe2.findAll(html).forEach { og += it.groupValues[2] to it.groupValues[1] }
        og.filter { it.first.startsWith("video") }.forEach { add(it.second, "video") }
        og.filter { it.first == "audio" }.forEach { add(it.second, "audio") }

        hrefRe.findAll(html).forEach {
            val h = unescape(it.groupValues[1])
            if (LinkUtil.isFile(h)) add(h, "file")
        }
        if (seen.isEmpty()) og.filter { it.first == "image" }.forEach { add(it.second, "photo") }

        if (seen.isEmpty()) {
            throw PostException(
                "فایل قابل دانلودی در این پست پیدا نشد. ممکن است پست فقط متن باشد، " +
                    "فایل از نوع سند باشد (پیش‌نمایش عمومی سند نمی‌دهد)، یا کانال خصوصی/محدود باشد."
            )
        }

        val base = "${r.channel}_${r.id}"
        val list = seen.entries.toList()
        return list.mapIndexed { i, e ->
            var ext = LinkUtil.ext(e.key)
            if (ext.isBlank() || ext.length > 5 || !ext.all { it.isLetterOrDigit() }) {
                ext = when (e.value) { "video" -> "mp4"; "audio" -> "ogg"; else -> "jpg" }
            }
            val stem = if (list.size > 1) "${base}_${i + 1}" else base
            PostMedia(e.key, "$stem.$ext")
        }
    }
}
