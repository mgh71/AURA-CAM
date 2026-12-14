package com.auracam.data.onvif

import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.CameraException.Kind
import com.auracam.domain.camera.PtzPreset
import com.auracam.domain.camera.PtzVelocity
import com.auracam.domain.camera.StreamProfile
import java.util.Locale

/** The ONVIF operations AURA CAM needs (Device, Media, PTZ and Events services). */
internal class OnvifApi(private val soap: SoapTransport) {

    @Volatile private var ptzTimeoutSupported = true

    // ---- Device service -------------------------------------------------------------------

    /**
     * GetSystemDateAndTime needs no authentication, so it doubles as a reachability probe and gives
     * us the camera's clock for the WS-Security timestamp.
     */
    fun syncClock(deviceUrl: String) {
        val response = soap.call(deviceUrl, "<tds:GetSystemDateAndTime/>", authenticate = false, readTimeoutMs = 5_000)
        val cameraMillis = OnvifParsers.parseUtcMillis(response)
        soap.clockOffsetMillis = if (cameraMillis != null) cameraMillis - System.currentTimeMillis() else 0L
    }

    fun deviceName(deviceUrl: String): String? {
        val r = soap.call(deviceUrl, "<tds:GetDeviceInformation/>")
        val maker = r.childText("Manufacturer")
        val model = r.childText("Model")
        return listOfNotNull(maker, model).joinToString(" ").ifBlank { null }
    }

    fun discoverServices(deviceUrl: String): OnvifServices {
        var found = try {
            val r = soap.call(deviceUrl, "<tds:GetCapabilities><tds:Category>All</tds:Category></tds:GetCapabilities>")
            OnvifParsers.parseCapabilities(r)
        } catch (e: CameraException) {
            if (e.kind == Kind.Auth) throw e
            OnvifServices(null, null, null)
        }
        if (found.media == null) {
            found = try {
                val r = soap.call(deviceUrl, "<tds:GetServices><tds:IncludeCapability>false</tds:IncludeCapability></tds:GetServices>")
                OnvifParsers.parseServices(r)
            } catch (e: CameraException) {
                if (e.kind == Kind.Auth) throw e
                found
            }
        }
        // Last resort: the de-facto standard paths used by almost every camera.
        val base = deviceUrl.substringBeforeLast('/')
        return OnvifServices(
            media = (found.media ?: "$base/media_service").let { OnvifParsers.rewriteHost(it, deviceUrl) },
            ptz = found.ptz?.let { OnvifParsers.rewriteHost(it, deviceUrl) },
            events = found.events?.let { OnvifParsers.rewriteHost(it, deviceUrl) },
        )
    }

    // ---- Media service --------------------------------------------------------------------

    fun getProfiles(mediaUrl: String): List<StreamProfile> =
        OnvifParsers.parseProfiles(soap.call(mediaUrl, "<trt:GetProfiles/>"))

    fun getStreamUri(mediaUrl: String, profileToken: String): String {
        val body = "<trt:GetStreamUri><trt:StreamSetup>" +
            "<tt:Stream>RTP-Unicast</tt:Stream><tt:Transport><tt:Protocol>RTSP</tt:Protocol></tt:Transport>" +
            "</trt:StreamSetup><trt:ProfileToken>${XmlUtil.escape(profileToken)}</trt:ProfileToken></trt:GetStreamUri>"
        return OnvifParsers.parseStreamUri(soap.call(mediaUrl, body))
            ?: throw CameraException("The camera returned no stream address", Kind.Protocol)
    }

    // ---- PTZ service ----------------------------------------------------------------------

    fun continuousMove(ptzUrl: String, profileToken: String, v: PtzVelocity) {
        fun body(withTimeout: Boolean): String {
            val sb = StringBuilder("<tptz:ContinuousMove><tptz:ProfileToken>")
            sb.append(XmlUtil.escape(profileToken)).append("</tptz:ProfileToken><tptz:Velocity>")
            if (v.pan != 0f || v.tilt != 0f) {
                sb.append("<tt:PanTilt x=\"").append(fmt(v.pan)).append("\" y=\"").append(fmt(v.tilt)).append("\"/>")
            }
            if (v.zoom != 0f) sb.append("<tt:Zoom x=\"").append(fmt(v.zoom)).append("\"/>")
            sb.append("</tptz:Velocity>")
            // Safety net: if the "stop" packet is ever lost, the camera stops by itself.
            if (withTimeout) sb.append("<tptz:Timeout>PT30S</tptz:Timeout>")
            sb.append("</tptz:ContinuousMove>")
            return sb.toString()
        }
        if (ptzTimeoutSupported) {
            try {
                soap.call(ptzUrl, body(withTimeout = true))
                return
            } catch (e: CameraException) {
                if (e.kind == Kind.Auth || e.kind == Kind.Network) throw e
                ptzTimeoutSupported = false // this firmware rejects the optional Timeout element
            }
        }
        soap.call(ptzUrl, body(withTimeout = false))
    }

    fun stop(ptzUrl: String, profileToken: String) {
        soap.call(
            ptzUrl,
            "<tptz:Stop><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken>" +
                "<tptz:PanTilt>true</tptz:PanTilt><tptz:Zoom>true</tptz:Zoom></tptz:Stop>",
        )
    }

    fun getPresets(ptzUrl: String, profileToken: String): List<PtzPreset> =
        OnvifParsers.parsePresets(
            soap.call(ptzUrl, "<tptz:GetPresets><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken></tptz:GetPresets>"),
        )

    fun setPreset(ptzUrl: String, profileToken: String, name: String): PtzPreset {
        val r = soap.call(
            ptzUrl,
            "<tptz:SetPreset><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken>" +
                "<tptz:PresetName>${XmlUtil.escape(name)}</tptz:PresetName></tptz:SetPreset>",
        )
        val token = OnvifParsers.parsePresetToken(r)
            ?: throw CameraException("The camera did not return a preset token", Kind.Protocol)
        return PtzPreset(token, name)
    }

    fun removePreset(ptzUrl: String, profileToken: String, presetToken: String) {
        soap.call(
            ptzUrl,
            "<tptz:RemovePreset><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken>" +
                "<tptz:PresetToken>${XmlUtil.escape(presetToken)}</tptz:PresetToken></tptz:RemovePreset>",
        )
    }

    fun gotoPreset(ptzUrl: String, profileToken: String, presetToken: String) {
        soap.call(
            ptzUrl,
            "<tptz:GotoPreset><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken>" +
                "<tptz:PresetToken>${XmlUtil.escape(presetToken)}</tptz:PresetToken></tptz:GotoPreset>",
        )
    }

    fun gotoHome(ptzUrl: String, profileToken: String) {
        soap.call(
            ptzUrl,
            "<tptz:GotoHomePosition><tptz:ProfileToken>${XmlUtil.escape(profileToken)}</tptz:ProfileToken></tptz:GotoHomePosition>",
        )
    }

    // ---- Event service (PullPoint) --------------------------------------------------------

    /** Returns the address of the new pull-point subscription. */
    fun createPullPoint(eventsUrl: String): String {
        val r = soap.call(
            eventsUrl,
            "<tev:CreatePullPointSubscription><tev:InitialTerminationTime>PT10M</tev:InitialTerminationTime></tev:CreatePullPointSubscription>",
            action = "http://www.onvif.org/ver10/events/wsdl/EventPortType/CreatePullPointSubscriptionRequest",
        )
        val address = OnvifParsers.parseSubscriptionAddress(r)
            ?: throw CameraException("The camera returned no event subscription address", Kind.Protocol)
        return OnvifParsers.rewriteHost(address, eventsUrl)
    }

    /** Long-poll: blocks up to [timeoutSeconds] on the camera side. */
    fun pullMessages(subscriptionUrl: String, timeoutSeconds: Int = 5): List<OnvifNotification> {
        val r = soap.call(
            subscriptionUrl,
            "<tev:PullMessages><tev:Timeout>PT${timeoutSeconds}S</tev:Timeout><tev:MessageLimit>20</tev:MessageLimit></tev:PullMessages>",
            action = "http://www.onvif.org/ver10/events/wsdl/PullPointSubscription/PullMessagesRequest",
            readTimeoutMs = (timeoutSeconds + 8) * 1000,
        )
        return OnvifParsers.parseNotifications(r)
    }

    fun unsubscribe(subscriptionUrl: String) {
        soap.call(
            subscriptionUrl,
            "<wsnt:Unsubscribe/>",
            action = "http://docs.oasis-open.org/wsn/bw-2/SubscriptionManager/UnsubscribeRequest",
            readTimeoutMs = 4_000,
        )
    }

    /** Locale.ROOT: with a Persian locale the default formatter would emit Persian digits and a "٫" separator. */
    private fun fmt(value: Float): String = String.format(Locale.ROOT, "%.3f", value.coerceIn(-1f, 1f))
}
