package com.auracam.domain.camera

import kotlinx.coroutines.flow.Flow

/** A camera found on the local network (WS-Discovery). */
data class DiscoveredCamera(
    val id: String,
    val name: String,
    val host: String,
    val serviceUrl: String,
)

/** One video profile (stream quality) exposed by the camera. */
data class StreamProfile(
    val token: String,
    val name: String,
    val encoding: String,
    val width: Int,
    val height: Int,
    val hasPtz: Boolean,
) {
    val pixels: Int get() = width * height
    val label: String
        get() = if (width > 0 && height > 0) "${width}x$height" else name
}

/** A PTZ preset stored on the camera itself (survives app restarts and reboots of the phone). */
data class PtzPreset(val token: String, val name: String)

/** Normalised joystick velocity: every component is in -1.0..1.0. Positive tilt = up. */
data class PtzVelocity(val pan: Float, val tilt: Float, val zoom: Float = 0f) {
    val isZero: Boolean get() = pan == 0f && tilt == 0f && zoom == 0f
}

data class MotionEvent(val epochMillis: Long)

/** Everything the UI needs to know about an established connection. */
data class CameraSession(
    val displayName: String,
    val host: String,
    val profiles: List<StreamProfile>,
    val activeProfile: StreamProfile,
    /** RTSP address WITHOUT credentials. Credentials are added only when the player is created. */
    val streamUri: String,
    val canPtz: Boolean,
    val canReceiveEvents: Boolean,
)

class CameraException(
    message: String,
    val kind: Kind = Kind.Other,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Kind {
        MissingCredentials,
        InvalidAddress,
        PublicAddress,
        Auth,
        Network,
        Unsupported,
        NotConnected,
        NoProfile,
        Protocol,
        Other,
    }
}

/**
 * Protocol boundary. The UI and patrol logic only know this interface; ONVIF is one implementation.
 * Implementations must be safe to call from any coroutine and must serialise commands themselves.
 */
interface CameraAdapter {
    /** The currently connected session, or null. Survives Activity recreation (process-wide). */
    val session: CameraSession?

    suspend fun discover(): List<DiscoveredCamera>
    suspend fun connect(target: String, username: String, password: String): CameraSession
    suspend fun selectProfile(token: String): CameraSession

    /** RTSP address including credentials, for the media player only. Never log or display it. */
    fun streamUriWithCredentials(): String?

    suspend fun move(velocity: PtzVelocity)
    suspend fun stop()
    suspend fun presets(): List<PtzPreset>
    suspend fun savePreset(name: String): PtzPreset
    suspend fun removePreset(token: String)
    suspend fun gotoPreset(token: String)
    suspend fun gotoHome()

    /** Cold flow: collecting subscribes to camera events, cancelling unsubscribes. */
    fun motionEvents(): Flow<MotionEvent>

    suspend fun disconnect()

    /** Human-readable log of the last connection attempt (no passwords). For support/debugging. */
    fun diagnostics(): String
}
