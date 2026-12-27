package com.xtreamtv.launcher.data.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

object TailscaleController {

    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"
    const val RECEIVER_CLASS = "com.tailscale.ipn.IPNReceiver"
    const val ACTION_CONNECT = "com.tailscale.ipn.CONNECT_VPN"
    const val ACTION_DISCONNECT = "com.tailscale.ipn.DISCONNECT_VPN"

    fun actionForToggle(currentlyConnected: Boolean): String =
        if (currentlyConnected) ACTION_DISCONNECT else ACTION_CONNECT

    fun isInstalled(context: Context): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(TAILSCALE_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching {
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }

    fun observeVpnState(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        trySend(isVpnActive(context))

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(isVpnActive(context))
            }

            override fun onLost(network: Network) {
                trySend(isVpnActive(context))
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                trySend(isVpnActive(context))
            }
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val registered = runCatching {
            cm.registerNetworkCallback(request, callback)
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()

    fun observeNetworkRestored(context: Context): Flow<Unit> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            close()
            return@callbackFlow
        }

        var hadInitial = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!hadInitial) {
                    hadInitial = true
                    return
                }
                trySend(Unit)
            }
        }

        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    fun connectVpn(context: Context): Boolean = sendAction(context, ACTION_CONNECT)

    fun disconnectVpn(context: Context): Boolean = sendAction(context, ACTION_DISCONNECT)

    fun toggleVpn(context: Context, currentlyConnected: Boolean): Boolean =
        sendAction(context, actionForToggle(currentlyConnected))

    private fun sendAction(context: Context, action: String): Boolean {
        val intent = Intent(action).apply {
            component = ComponentName(TAILSCALE_PACKAGE, RECEIVER_CLASS)
        }
        return runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }
}
