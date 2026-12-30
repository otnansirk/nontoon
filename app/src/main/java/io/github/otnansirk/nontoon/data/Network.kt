package io.github.otnansirk.nontoon.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the device has a network at all (airplane mode, Wi-Fi and data off → offline). Deliberately not
 * "validated": some head units never pass the system's internet check although they work fine.
 */
object Network {
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    fun init(context: Context) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        _online.value = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                private var blocked = false
                private var internet = _online.value
                private fun publish() { _online.value = internet && !blocked }
                override fun onAvailable(network: Network) { internet = true; publish() }
                override fun onLost(network: Network) { internet = false; publish() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); publish()
                }
                override fun onBlockedStatusChanged(network: Network, isBlocked: Boolean) { blocked = isBlocked; publish() }
            })
        }
    }
}
