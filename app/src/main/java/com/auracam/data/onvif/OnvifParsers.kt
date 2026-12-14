package com.auracam.data.onvif

import com.auracam.domain.camera.PtzPreset
import com.auracam.domain.camera.StreamProfile
import org.w3c.dom.Element
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Pure functions that turn ONVIF response elements into plain data. No I/O, so they are unit-testable. */
internal data class OnvifServices(val media: String?, val ptz: String?, val events: String?)

internal data class OnvifNotification(val topic: String, val items: Map<String, String>) {
    /** True for "motion started" style events across the common vendor topics. */
    val isMotionActive: Boolean
        get() = topic.contains("motion", ignoreCase = true) &&
            items.values.any { it.equals("true", ignoreCase = true) || it == "1" }
}

internal object OnvifParsers {
    const val NS_MEDIA = "http://www.onvif.org/ver10/media/wsdl"
    const val NS_PTZ = "http://www.onvif.org/ver20/ptz/wsdl"
    const val NS_EVENTS = "http://www.onvif.org/ver10/events/wsdl"

    /** Camera UTC time (epoch millis) from a GetSystemDateAndTimeResponse, or null if absent/garbled. */
    fun parseUtcMillis(response: Element): Long? {
        return try {
            val utc = response.descendant("UTCDateTime") ?: return null
            val time = utc.child("Time") ?: return null
            val date = utc.child("Date") ?: return null
            val year = date.childText("Year")?.toIntOrNull() ?: return null
            val month = date.childText("Month")?.toIntOrNull() ?: return null
            val day = date.childText("Day")?.toIntOrNull() ?: return null
            val hour = time.childText("Hour")?.toIntOrNull() ?: return null
            val minute = time.childText("Minute")?.toIntOrNull() ?: return null
            val second = time.childText("Second")?.toIntOrNull() ?: return null
            LocalDateTime.of(year, month, day, hour, minute, second)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }

    fun parseCapabilities(response: Element): OnvifServices {
        val caps = response.descendant("Capabilities") ?: return OnvifServices(null, null, null)
        return OnvifServices(
            media = caps.child("Media")?.childText("XAddr"),
            ptz = caps.child("PTZ")?.childText("XAddr"),
            events = caps.child("Events")?.childText("XAddr"),
        )
    }

    fun parseServices(response: Element): OnvifServices {
        var media: String? = null
        var ptz: String? = null
        var events: String? = null
        for (service in response.descendants("Service")) {
            val ns = service.childText("Namespace") ?: continue
            val xaddr = service.childText("XAddr") ?: continue
            when (ns) {
                NS_MEDIA -> media = media ?: xaddr
                NS_PTZ -> ptz = ptz ?: xaddr
                NS_EVENTS -> events = events ?: xaddr
            }
        }
        return OnvifServices(media, ptz, events)
    }

    fun parseProfiles(response: Element): List<StreamProfile> =
        response.children("Profiles").mapNotNull { p ->
            val token = p.attr("token") ?: return@mapNotNull null
            val video = p.child("VideoEncoderConfiguration") ?: return@mapNotNull null
            val resolution = video.child("Resolution")
            StreamProfile(
                token = token,
                name = p.childText("Name") ?: token,
                encoding = video.childText("Encoding")?.uppercase() ?: "?",
                width = resolution?.childText("Width")?.toIntOrNull() ?: 0,
                height = resolution?.childText("Height")?.toIntOrNull() ?: 0,
                hasPtz = p.child("PTZConfiguration") != null,
            )
        }

    fun parseStreamUri(response: Element): String? =
        response.descendant("MediaUri")?.childText("Uri") ?: response.descendant("Uri")?.text()?.takeIf { it.isNotEmpty() }

    fun parsePresets(response: Element): List<PtzPreset> =
        response.children("Preset").mapNotNull { p ->
            val token = p.attr("token") ?: return@mapNotNull null
            PtzPreset(token, p.childText("Name") ?: "Preset $token")
        }

    fun parsePresetToken(response: Element): String? = response.descendant("PresetToken")?.text()?.takeIf { it.isNotEmpty() }

    fun parseSubscriptionAddress(response: Element): String? =
        response.descendant("SubscriptionReference")?.descendant("Address")?.text()?.takeIf { it.isNotEmpty() }

    fun parseNotifications(response: Element): List<OnvifNotification> =
        response.descendants("NotificationMessage").map { n ->
            val topic = n.child("Topic")?.text() ?: ""
            val items = LinkedHashMap<String, String>()
            // Only <Data> items carry the state; <Source> items identify the video source.
            for (data in n.descendants("Data")) {
                for (item in data.children("SimpleItem")) {
                    val name = item.attr("Name") ?: continue
                    items[name] = item.attr("Value") ?: ""
                }
            }
            OnvifNotification(topic, items)
        }

    /**
     * Cameras often advertise an internal/NAT address in their service URLs. Always talk to the
     * address the user connected to; keep the advertised port and path.
     */
    fun rewriteHost(advertised: String, referenceUrl: String): String {
        return try {
            val adv = java.net.URI(advertised)
            val ref = java.net.URI(referenceUrl)
            val advHost = adv.host
            val refHost = ref.host
            if (advHost == null || refHost == null || advHost == refHost) advertised
            else advertised.replaceFirst("//$advHost", "//$refHost")
        } catch (e: Exception) {
            advertised
        }
    }
}
