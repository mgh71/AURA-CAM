package com.auracam.data.onvif

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/** WS-Security UsernameToken (PasswordDigest) as required by ONVIF. */
internal object WsSecurity {
    private val random = SecureRandom()
    private val createdFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

    private const val NS_WSSE =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
    private const val NS_WSU =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd"
    private const val TYPE_DIGEST =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest"
    private const val ENCODING_BASE64 =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary"

    /** Base64( SHA1( nonce + created + password ) ) */
    fun digest(nonce: ByteArray, created: String, password: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(nonce)
        sha1.update(created.toByteArray(Charsets.UTF_8))
        sha1.update(password.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(sha1.digest())
    }

    fun header(
        username: String,
        password: String,
        timeMillis: Long,
        nonce: ByteArray = ByteArray(16).also { random.nextBytes(it) },
    ): String {
        val created = createdFormat.format(Instant.ofEpochMilli(timeMillis))
        val digest = digest(nonce, created, password)
        val nonceB64 = Base64.getEncoder().encodeToString(nonce)
        return "<wsse:Security s:mustUnderstand=\"1\" xmlns:wsse=\"$NS_WSSE\" xmlns:wsu=\"$NS_WSU\">" +
            "<wsse:UsernameToken>" +
            "<wsse:Username>${XmlUtil.escape(username)}</wsse:Username>" +
            "<wsse:Password Type=\"$TYPE_DIGEST\">$digest</wsse:Password>" +
            "<wsse:Nonce EncodingType=\"$ENCODING_BASE64\">$nonceB64</wsse:Nonce>" +
            "<wsu:Created>$created</wsu:Created>" +
            "</wsse:UsernameToken></wsse:Security>"
    }
}
