package com.auracam.data.network

import java.net.InetAddress

/**
 * AURA CAM only talks to cameras on a private network (LAN or VPN). ONVIF/RTSP are unencrypted
 * and must never be pointed at a public address.
 */
object PrivateNetwork {

    /**
     * Allowed: 10/8, 172.16/12, 192.168/16, 169.254/16, 100.64/10 (CGNAT range used by Tailscale and
     * many VPNs), IPv6 unique-local fc00::/7 and link-local fe80::/10.
     */
    fun isAllowed(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isAnyLocalAddress || address.isMulticastAddress) return false
        if (address.isSiteLocalAddress || address.isLinkLocalAddress) return true
        val b = address.address
        return when (b.size) {
            4 -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xFF) in 64..127
            16 -> (b[0].toInt() and 0xFE) == 0xFC
            else -> false
        }
    }
}
