package com.auracam.data.onvif

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * HTTP-level authentication fallback (RFC 7616 / 2617 Digest, and Basic). Some cameras demand it
 * in addition to, or instead of, the WS-Security header.
 */
internal object HttpAuth {
    private val random = SecureRandom()
    private val paramRegex = Regex("(\\w+)\\s*=\\s*(?:\"([^\"]*)\"|([^,\\s]+))")

    fun authorization(
        challenge: String,
        method: String,
        uri: String,
        user: String,
        pass: String,
        cnonce: String = randomHex(8),
        nc: String = "00000001",
    ): String? {
        val trimmed = challenge.trim()
        if (trimmed.startsWith("Digest", ignoreCase = true)) {
            val params = parseParams(trimmed.substring(6))
            val realm = params["realm"] ?: return null
            val nonce = params["nonce"] ?: return null
            val algorithm = (params["algorithm"] ?: "MD5").uppercase()
            val jca = when (algorithm) {
                "MD5", "MD5-SESS" -> "MD5"
                "SHA-256", "SHA-256-SESS" -> "SHA-256"
                else -> return null
            }
            val offered = params["qop"]?.split(',')?.map { it.trim() }
            val qop = offered?.firstOrNull { it.equals("auth", ignoreCase = true) }
            if (offered != null && qop == null) return null // only "auth-int" offered: unsupported

            var ha1 = hash(jca, "$user:$realm:$pass")
            if (algorithm.endsWith("-SESS")) ha1 = hash(jca, "$ha1:$nonce:$cnonce")
            val ha2 = hash(jca, "$method:$uri")
            val response = if (qop != null) {
                hash(jca, "$ha1:$nonce:$nc:$cnonce:$qop:$ha2")
            } else {
                hash(jca, "$ha1:$nonce:$ha2")
            }

            return buildString {
                append("Digest username=\"").append(quote(user)).append('"')
                append(", realm=\"").append(realm).append('"')
                append(", nonce=\"").append(nonce).append('"')
                append(", uri=\"").append(uri).append('"')
                append(", algorithm=").append(params["algorithm"] ?: "MD5")
                append(", response=\"").append(response).append('"')
                if (qop != null) {
                    append(", qop=").append(qop)
                    append(", nc=").append(nc)
                    append(", cnonce=\"").append(cnonce).append('"')
                }
                params["opaque"]?.let { append(", opaque=\"").append(it).append('"') }
            }
        }
        if (trimmed.startsWith("Basic", ignoreCase = true)) {
            val token = Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
            return "Basic $token"
        }
        return null
    }

    private fun parseParams(text: String): Map<String, String> =
        paramRegex.findAll(text).associate { m ->
            val quoted = m.groupValues[2]
            m.groupValues[1].lowercase() to quoted.ifEmpty { m.groupValues[3] }
        }

    private fun quote(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun hash(algorithm: String, text: String): String {
        val bytes = MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            out.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return out.toString()
    }

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount).also { random.nextBytes(it) }
        val out = StringBuilder(byteCount * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            out.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return out.toString()
    }

    private const val HEX = "0123456789abcdef"
}
