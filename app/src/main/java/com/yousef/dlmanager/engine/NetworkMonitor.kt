package com.yousef.dlmanager.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class NetworkMonitor(ctx: Context) {
    data class Net(val online: Boolean, val wifi: Boolean)

    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val _state = MutableStateFlow(from(cm.getNetworkCapabilities(cm.activeNetwork)))
    val state: StateFlow<Net> = _state

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _state.value = from(caps)
            }
            override fun onLost(network: Network) {
                _state.value = Net(online = false, wifi = false)
            }
        })
    }

    private fun from(c: NetworkCapabilities?) = Net(
        online = c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
        wifi = c?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            c?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
    )
}
