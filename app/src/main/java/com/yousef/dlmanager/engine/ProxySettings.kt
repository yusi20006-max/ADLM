package com.yousef.dlmanager.engine

import androidx.datastore.preferences.core.Preferences
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.yousef.dlmanager.data.SettingsKeys
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

data class ProxySettings(
    val type: Int = NONE,
    val host: String = "",
    val port: Int = 0,
    val user: String = "",
    val pass: String = ""
) {
    val active: Boolean get() = type != NONE && host.isNotBlank() && port in 1..65535

    companion object {
        const val NONE = 0
        const val HTTP = 1
        const val SOCKS5 = 2
    }
}

fun Preferences.toProxy() = ProxySettings(
    type = this[SettingsKeys.PROXY_TYPE] ?: ProxySettings.NONE,
    host = this[SettingsKeys.PROXY_HOST] ?: "",
    port = this[SettingsKeys.PROXY_PORT] ?: 0,
    user = this[SettingsKeys.PROXY_USER] ?: "",
    pass = this[SettingsKeys.PROXY_PASS] ?: ""
)

object HttpFactory {
    fun build(p: ProxySettings): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
        if (p.active) {
            val type = if (p.type == ProxySettings.SOCKS5) Proxy.Type.SOCKS else Proxy.Type.HTTP
            // آدرس حل‌نشده: برای SOCKS5 نام دامنه از طریق خود پروکسی resolve می‌شود
            b.proxy(Proxy(type, InetSocketAddress.createUnresolved(p.host, p.port)))
            if (p.type == ProxySettings.HTTP && p.user.isNotBlank()) {
                b.proxyAuthenticator(Authenticator { _, resp ->
                    if (resp.request.header("Proxy-Authorization") != null) null
                    else resp.request.newBuilder()
                        .header("Proxy-Authorization", Credentials.basic(p.user, p.pass))
                        .build()
                })
            }
        }
        return b.build()
    }

    /** احراز هویت SOCKS5 از طریق Authenticator سراسری جاوا انجام می‌شود */
    fun installSocksAuth(p: ProxySettings) {
        if (p.active && p.type == ProxySettings.SOCKS5 && p.user.isNotBlank()) {
            java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? =
                    if (requestorType == RequestorType.PROXY)
                        PasswordAuthentication(p.user, p.pass.toCharArray())
                    else null
            })
        } else {
            java.net.Authenticator.setDefault(null)
        }
    }
}

/** پروکسی مرورگر داخلی (WebView) */
object WebProxy {
    fun apply(p: ProxySettings) {
        runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
            val ctl = ProxyController.getInstance()
            val ex = Executor { it.run() }
            if (p.active) {
                val scheme = if (p.type == ProxySettings.SOCKS5) "socks5" else "http"
                val cfg = androidx.webkit.ProxyConfig.Builder()
                    .addProxyRule("$scheme://${p.host}:${p.port}")
                    .build()
                ctl.setProxyOverride(cfg, ex, Runnable {})
            } else {
                ctl.clearProxyOverride(ex, Runnable {})
            }
        }
    }
}
