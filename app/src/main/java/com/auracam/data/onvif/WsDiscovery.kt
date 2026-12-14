package com.auracam.data.onvif

import com.auracam.domain.camera.DiscoveredCamera
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

/** WS-Discovery (UDP multicast) probe for ONVIF network video transmitters. */
internal object WsDiscovery {
    private const val GROUP = "239.255.255.250"
    private const val PORT = 3702

    fun probeMessage(messageId: String = UUID.randomUUID().toString()): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
            "<e:Envelope xmlns:e=\"http://www.w3.org/2003/05/soap-envelope\"" +
            " xmlns:w=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\"" +
            " xmlns:d=\"http://schemas.xmlsoap.org/ws/2005/04/discovery\"" +
            " xmlns:dn=\"http://www.onvif.org/ver10/network/wsdl\">" +
            "<e:Header><w:MessageID>uuid:$messageId</w:MessageID>" +
            "<w:To e:mustUnderstand=\"true\">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>" +
            "<w:Action e:mustUnderstand=\"true\">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>" +
            "</e:Header><e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>"

    /** Parses one ProbeMatches datagram. Returns an empty list for anything that is not a valid answer. */
    fun parse(xml: String): List<DiscoveredCamera> {
        val root = XmlUtil.parse(xml)
        return root.descendants("ProbeMatch").mapNotNull { match ->
            val xaddrs = match.childText("XAddrs")?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: return@mapNotNull null
            // Prefer a plain IPv4 http(s) address; ignore IPv6 / link-local entries cameras sometimes append.
            val serviceUrl = xaddrs.firstOrNull { isIpv4Http(it) } ?: return@mapNotNull null
            val host = try {
                URI(serviceUrl).host
            } catch (e: Exception) {
                null
            } ?: return@mapNotNull null
            val scopes = match.childText("Scopes")?.split(Regex("\\s+")).orEmpty()
            val name = scopeValue(scopes, "/name/") ?: scopeValue(scopes, "/hardware/") ?: host
            val id = match.descendant("EndpointReference")?.childText("Address") ?: serviceUrl
            DiscoveredCamera(id = id, name = name, host = host, serviceUrl = serviceUrl)
        }
    }

    private fun isIpv4Http(url: String): Boolean =
        Regex("^https?://\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE).matches(url)

    private fun scopeValue(scopes: List<String>, marker: String): String? {
        val scope = scopes.firstOrNull { it.startsWith("onvif://", ignoreCase = true) && it.contains(marker) } ?: return null
        val raw = scope.substringAfter(marker)
        return try {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8").trim().ifEmpty { null }
        } catch (e: Exception) {
            raw.ifEmpty { null }
        }
    }

    /** Blocking probe. Call from a background thread. */
    fun probe(timeoutMs: Int, networkInterface: NetworkInterface?): List<DiscoveredCamera> {
        val found = LinkedHashMap<String, DiscoveredCamera>()
        MulticastSocket().use { socket ->
            socket.timeToLive = 4
            if (networkInterface != null) {
                try {
                    socket.setNetworkInterface(networkInterface)
                } catch (e: Exception) {
                    // fall back to the default interface
                }
            }
            val group = InetAddress.getByName(GROUP)
            val payload = probeMessage().toByteArray(Charsets.UTF_8)
            fun send() = socket.send(DatagramPacket(payload, payload.size, group, PORT))

            send()
            val start = System.currentTimeMillis()
            var resent = false
            val buffer = ByteArray(65_535)
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                val remaining = timeoutMs - elapsed
                if (remaining <= 0) break
                // UDP is lossy: send the probe a second time after ~1.2 s.
                if (!resent && elapsed >= 1_200) {
                    send()
                    resent = true
                }
                socket.soTimeout = remaining.coerceIn(1L, 600L).toInt()
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                val cameras = try {
                    parse(text)
                } catch (e: Exception) {
                    emptyList()
                }
                for (camera in cameras) found.putIfAbsent(camera.id, camera)
            }
        }
        return found.values.toList()
    }
}
