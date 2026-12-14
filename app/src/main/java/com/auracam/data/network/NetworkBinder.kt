package com.auracam.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Many cameras create their own Wi-Fi network without internet. Android then prefers mobile data
 * for new connections, so requests to 192.168.x.x silently go nowhere. Binding the process to the
 * Wi-Fi network when the camera is on that link fixes this; when the camera is reached through a VPN
 * (not on the Wi-Fi link) the binding is removed so the VPN route is used.
 */
class NetworkBinder(context: Context) {
    private val connectivity: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    private fun wifiNetwork(): Network? {
        val cm = connectivity ?: return null
        return cm.allNetworks.firstOrNull { network ->
            val caps = cm.getNetworkCapabilities(network)
            // A VPN network also reports the underlying Wi-Fi transport; we want the real Wi-Fi.
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    /** Bind to Wi-Fi if [target] is on-link there, otherwise use the default route (e.g. a VPN). */
    fun bindFor(target: InetAddress) {
        val cm = connectivity ?: return
        val wifi = wifiNetwork()
        val properties = wifi?.let { cm.getLinkProperties(it) }
        val onLink = properties != null &&
            properties.routes.any { route -> !route.isDefaultRoute && route.matches(target) }
        cm.bindProcessToNetwork(if (onLink) wifi else null)
    }

    /** For multicast discovery, which is Wi-Fi only by nature. */
    fun bindToWifi() {
        connectivity?.bindProcessToNetwork(wifiNetwork())
    }

    fun unbind() {
        connectivity?.bindProcessToNetwork(null)
    }

    fun wifiInterface(): NetworkInterface? {
        val cm = connectivity ?: return null
        val name = wifiNetwork()?.let { cm.getLinkProperties(it)?.interfaceName } ?: return null
        return try {
            NetworkInterface.getByName(name)
        } catch (e: Exception) {
            null
        }
    }
}
