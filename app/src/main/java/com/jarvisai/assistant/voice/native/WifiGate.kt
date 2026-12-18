package com.jarvisai.assistant.voice.native

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Wi-Fi gate for the one-time model download. The model is ~90 MB, so it is
 * only fetched on an unmetered Wi-Fi connection unless the user explicitly
 * overrides it; afterwards everything runs offline.
 */
object WifiGate {

    fun isWifiConnected(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
