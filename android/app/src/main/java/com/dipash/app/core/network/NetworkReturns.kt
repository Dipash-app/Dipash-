package com.dipash.app.core.network

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Calls [onReturn] each time the default network becomes validated (it reaches the internet), once per return:
 * a connection that only came up, or a validated one whose details change, doesn't call again until it was lost or
 * stopped being validated.
 */
class NetworkReturns(private val onReturn: () -> Unit) : ConnectivityManager.NetworkCallback() {
    private var working = false

    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
        changed(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))

    override fun onLost(network: Network) { working = false }

    /** The rule itself (the callback's only state), kept apart so it can be checked without a device. */
    fun changed(validated: Boolean) {
        if (validated && !working) onReturn()
        working = validated
    }
}
