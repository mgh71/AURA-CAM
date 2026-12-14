package com.auracam.data.onvif

import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.CameraException.Kind
import java.net.URI
import java.net.URISyntaxException

/**
 * Turns whatever the user typed into candidate ONVIF device-service URLs.
 *
 *  - "http://192.168.1.50:8899/onvif/device_service"  -> used as is
 *  - "http://192.168.1.50:8899"                        -> path appended
 *  - "192.168.1.50:2020"                               -> one candidate
 *  - "192.168.1.50"                                    -> the usual ports are tried in order
 */
internal object TargetParser {
    private const val SERVICE_PATH = "/onvif/device_service"
    private val COMMON_PORTS = listOf(80, 6688, 8080, 2020, 8000, 8899, 8999, 5000)
    private val hostPort = Regex("^([A-Za-z0-9][A-Za-z0-9.\\-]*)(?::(\\d{1,5}))?$")

    fun candidates(raw: String): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) throw CameraException("Empty address", Kind.InvalidAddress)

        if (text.contains("://")) {
            val uri = try {
                URI(text)
            } catch (e: URISyntaxException) {
                throw CameraException("Invalid address: $text", Kind.InvalidAddress, e)
            }
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") {
                throw CameraException("Only http:// or https:// ONVIF addresses are accepted (not RTSP)", Kind.InvalidAddress)
            }
            if (uri.host.isNullOrBlank()) throw CameraException("Invalid address: $text", Kind.InvalidAddress)
            val path = uri.rawPath.orEmpty()
            return listOf(if (path.isEmpty() || path == "/") text.trimEnd('/') + SERVICE_PATH else text)
        }

        val match = hostPort.matchEntire(text.trimEnd('/'))
            ?: throw CameraException("Invalid address: $text", Kind.InvalidAddress)
        val host = match.groupValues[1]
        val port = match.groupValues[2].toIntOrNull()
        if (port != null) {
            if (port !in 1..65535) throw CameraException("Invalid port: $port", Kind.InvalidAddress)
            return listOf("http://$host:$port$SERVICE_PATH")
        }
        return COMMON_PORTS.map { if (it == 80) "http://$host$SERVICE_PATH" else "http://$host:$it$SERVICE_PATH" }
    }
}
