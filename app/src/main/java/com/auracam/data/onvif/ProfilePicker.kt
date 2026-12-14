package com.auracam.data.onvif

import com.auracam.domain.camera.StreamProfile

internal object ProfilePicker {
    /**
     * Default live-view stream: the largest profile up to 1280 px wide (smooth on Wi-Fi/VPN and cheap
     * for the phone's decoder); if every profile is bigger, the smallest one. H.264 wins ties.
     * The user can still switch quality in the app.
     */
    fun pickDefault(profiles: List<StreamProfile>): StreamProfile {
        require(profiles.isNotEmpty())
        val byQuality = compareBy<StreamProfile>({ it.pixels }, { if (it.encoding == "H264") 1 else 0 })
        val fitting = profiles.filter { it.width in 1..1280 }
        return if (fitting.isNotEmpty()) fitting.maxWith(byQuality) else profiles.minWith(byQuality)
    }

    /** Profile used for PTZ commands: the first one that has a PTZ configuration. */
    fun ptzToken(profiles: List<StreamProfile>, fallback: StreamProfile): String =
        profiles.firstOrNull { it.hasPtz }?.token ?: fallback.token
}
