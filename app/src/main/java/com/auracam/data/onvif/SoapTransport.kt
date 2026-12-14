package com.auracam.data.onvif

import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.CameraException.Kind
import org.w3c.dom.Element
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URI
import java.net.URL

/**
 * SOAP 1.2 over HTTP with ONVIF authentication.
 *
 * Authentication strategy (what real cameras need in practice):
 *  1. every authenticated request carries a WS-Security UsernameToken digest, using the camera's own
 *     clock (see [clockOffsetMillis]) because many cameras reject tokens with a skewed timestamp;
 *  2. if the camera still answers 401 with a Digest/Basic challenge, the request is repeated once
 *     with the matching HTTP Authorization header.
 */
internal class SoapTransport(
    private val connectionFactory: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection },
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    @Volatile var username: String = ""
    @Volatile var password: String = ""

    /** camera UTC time minus phone UTC time. */
    @Volatile var clockOffsetMillis: Long = 0L

    private class Reply(val status: Int, val body: String, val challenge: String?)

    /**
     * Sends [body] (the inside of <s:Body>) and returns the first element of the response body.
     * @param action optional SOAP action; also sent as a WS-Addressing header (needed by the event service).
     */
    fun call(
        url: String,
        body: String,
        action: String? = null,
        authenticate: Boolean = true,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): Element {
        var httpAuthorization: String? = null
        var attempt = 0
        while (true) {
            attempt++
            val reply = post(url, buildEnvelope(body, authenticate, action), action, httpAuthorization, readTimeoutMs)
            if (reply.status == 401 && authenticate && attempt == 1 && username.isNotEmpty()) {
                val header = reply.challenge?.let {
                    HttpAuth.authorization(it, "POST", requestUri(url), username, password)
                }
                if (header != null) {
                    httpAuthorization = header
                    continue
                }
            }
            return interpret(reply)
        }
    }

    private fun buildEnvelope(body: String, authenticate: Boolean, action: String?): String {
        val header = StringBuilder()
        if (action != null) header.append("<wsa:Action>").append(XmlUtil.escape(action)).append("</wsa:Action>")
        if (authenticate && username.isNotEmpty()) {
            header.append(WsSecurity.header(username, password, nowMillis() + clockOffsetMillis))
        }
        val out = StringBuilder(body.length + 1200)
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        out.append("<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\"")
        out.append(" xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\"")
        out.append(" xmlns:trt=\"http://www.onvif.org/ver10/media/wsdl\"")
        out.append(" xmlns:tptz=\"http://www.onvif.org/ver20/ptz/wsdl\"")
        out.append(" xmlns:tev=\"http://www.onvif.org/ver10/events/wsdl\"")
        out.append(" xmlns:tt=\"http://www.onvif.org/ver10/schema\"")
        out.append(" xmlns:wsnt=\"http://docs.oasis-open.org/wsn/b-2\"")
        out.append(" xmlns:wsa=\"http://www.w3.org/2005/08/addressing\">")
        if (header.isNotEmpty()) out.append("<s:Header>").append(header).append("</s:Header>")
        out.append("<s:Body>").append(body).append("</s:Body></s:Envelope>")
        return out.toString()
    }

    private fun post(url: String, envelope: String, action: String?, authorization: String?, readTimeoutMs: Int): Reply {
        val connection = try {
            connectionFactory(URL(url))
        } catch (e: MalformedURLException) {
            throw CameraException("Invalid address: $url", Kind.InvalidAddress, e)
        } catch (e: IOException) {
            throw CameraException(e.message ?: "Cannot open connection", Kind.Network, e)
        }
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = readTimeoutMs
            connection.doOutput = true
            connection.useCaches = false
            val contentType = StringBuilder("application/soap+xml; charset=utf-8")
            if (action != null) contentType.append("; action=\"").append(action).append('"')
            connection.setRequestProperty("Content-Type", contentType.toString())
            connection.setRequestProperty("Accept", "application/soap+xml, text/xml, */*")
            connection.setRequestProperty("User-Agent", "AuraCam/1.0")
            if (authorization != null) connection.setRequestProperty("Authorization", authorization)

            connection.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { readLimited(it) } ?: ""
            return Reply(status, text, pickChallenge(connection))
        } catch (e: IOException) {
            // Android's HttpURLConnection throws this instead of returning 401 when the camera sends
            // a 401 without a WWW-Authenticate header.
            if (e.message?.contains("authentication challenge", ignoreCase = true) == true) {
                throw CameraException("Camera rejected the credentials", Kind.Auth, e)
            }
            throw CameraException(e.message ?: e.javaClass.simpleName, Kind.Network, e)
        } finally {
            connection.disconnect()
        }
    }

    private fun pickChallenge(connection: HttpURLConnection): String? {
        val values = connection.headerFields.entries
            .firstOrNull { it.key != null && it.key.equals("WWW-Authenticate", ignoreCase = true) }
            ?.value
            ?: return null
        return values.firstOrNull { it.trim().startsWith("Digest", ignoreCase = true) } ?: values.firstOrNull()
    }

    private fun interpret(reply: Reply): Element {
        val root = try {
            if (reply.body.isBlank()) null else XmlUtil.parse(reply.body)
        } catch (e: Exception) {
            null
        }
        val body = root?.child("Body")
        val fault = body?.child("Fault")
        if (fault != null) throw toException(fault)
        if (reply.status == 401 || reply.status == 403) throw CameraException("HTTP ${reply.status}", Kind.Auth)
        if (reply.status !in 200..299) throw CameraException("HTTP ${reply.status}", Kind.Protocol)
        return body?.elements()?.firstOrNull()
            ?: throw CameraException("Empty or invalid SOAP response", Kind.Protocol)
    }

    private fun toException(fault: Element): CameraException {
        val codes = fault.descendants("Value").joinToString(" ") { it.text() } + " " +
            (fault.childText("faultcode") ?: "")
        val reason = (fault.descendant("Text")?.text()
            ?: fault.childText("faultstring")
            ?: "SOAP fault").trim()
        val haystack = "$codes $reason".lowercase()
        val kind = when {
            "notauthorized" in haystack || "not authorized" in haystack ||
                "authority failure" in haystack || "failedauthentication" in haystack -> Kind.Auth
            "actionnotsupported" in haystack || "not supported" in haystack ||
                "notimplemented" in haystack -> Kind.Unsupported
            else -> Kind.Protocol
        }
        return CameraException(reason, kind)
    }

    private fun requestUri(url: String): String = try {
        val uri = URI(url)
        val path = uri.rawPath.takeUnless { it.isNullOrEmpty() } ?: "/"
        if (uri.rawQuery != null) "$path?${uri.rawQuery}" else path
    } catch (e: Exception) {
        "/"
    }

    private fun readLimited(stream: InputStream): String {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_RESPONSE_BYTES) throw IOException("Response too large")
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 4_000
        const val READ_TIMEOUT_MS = 10_000
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    }
}
