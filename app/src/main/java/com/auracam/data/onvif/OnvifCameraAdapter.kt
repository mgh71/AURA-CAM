package com.auracam.data.onvif

import android.content.Context
import android.net.wifi.WifiManager
import com.auracam.data.network.NetworkBinder
import com.auracam.data.network.PrivateNetwork
import com.auracam.domain.camera.CameraAdapter
import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.CameraException.Kind
import com.auracam.domain.camera.CameraSession
import com.auracam.domain.camera.DiscoveredCamera
import com.auracam.domain.camera.MotionEvent
import com.auracam.domain.camera.PtzPreset
import com.auracam.domain.camera.PtzVelocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.net.URLEncoder

/**
 * ONVIF implementation of [CameraAdapter]. Everything that touches the network runs on
 * Dispatchers.IO, and all PTZ/preset commands go through one mutex so "move" and "stop" can never
 * overtake each other.
 */
class OnvifCameraAdapter(context: Context) : CameraAdapter {
    private val appContext = context.applicationContext
    private val binder = NetworkBinder(appContext)
    private val soap = SoapTransport()
    private val api = OnvifApi(soap)
    private val commandLock = Mutex()

    private class Link(
        val deviceUrl: String,
        val mediaUrl: String,
        val ptzUrl: String?,
        val eventsUrl: String?,
        val ptzToken: String,
        val session: CameraSession,
        val username: String,
        val password: String,
    )

    @Volatile private var link: Link? = null
    private val diag = StringBuffer()

    private fun note(message: String) {
        diag.append(message).append('\n')
    }

    override fun diagnostics(): String = diag.toString().ifBlank { "No connection attempt yet." }

    override val session: CameraSession? get() = link?.session

    // ---- Discovery ------------------------------------------------------------------------

    override suspend fun discover(): List<DiscoveredCamera> = withContext(Dispatchers.IO) {
        val wifi = appContext.getSystemService(WifiManager::class.java)
        // Without a multicast lock many phones drop incoming multicast packets to save battery.
        val lock = wifi?.createMulticastLock("AuraCam.discovery")?.also {
            it.setReferenceCounted(false)
            it.acquire()
        }
        try {
            binder.bindToWifi()
            WsDiscovery.probe(DISCOVERY_TIMEOUT_MS, binder.wifiInterface())
                .filter { isPrivateHost(it.host) }
                .sortedBy { it.host }
        } catch (e: IOException) {
            throw CameraException(e.message ?: "Discovery failed", Kind.Network, e)
        } finally {
            if (lock != null && lock.isHeld) lock.release()
            if (link == null) binder.unbind()
        }
    }

    private fun isPrivateHost(host: String): Boolean = try {
        PrivateNetwork.isAllowed(InetAddress.getByName(host))
    } catch (e: Exception) {
        false
    }

    // ---- Connection -----------------------------------------------------------------------

    override suspend fun connect(target: String, username: String, password: String): CameraSession =
        withContext(Dispatchers.IO) {
            commandLock.withLock {
                if (username.isBlank() || password.isBlank()) {
                    throw CameraException("Username and password are required", Kind.MissingCredentials)
                }
                disconnectLocked()
                diag.setLength(0)
                note("AURA CAM connection log")
                note("Android API ${android.os.Build.VERSION.SDK_INT}, device ${android.os.Build.MODEL}")

                val candidates = TargetParser.candidates(target)
                note("Candidates: ${candidates.size} (first: ${candidates.first()})")
                val host = URI(candidates.first()).host
                val address = try {
                    InetAddress.getByName(host)
                } catch (e: UnknownHostException) {
                    throw CameraException("Unknown host: $host", Kind.InvalidAddress, e)
                }
                if (!PrivateNetwork.isAllowed(address)) {
                    throw CameraException("Refusing to connect to a public address: $host", Kind.PublicAddress)
                }
                binder.bindFor(address)
                note("Address $host resolved to ${address.hostAddress}")

                soap.username = username
                soap.password = password
                soap.clockOffsetMillis = 0L

                try {
                    val deviceUrl = findDeviceService(candidates)
                    note("Device service: $deviceUrl")
                    val services = api.discoverServices(deviceUrl)
                    note("Services: media=${services.media} ptz=${services.ptz} events=${services.events}")
                    val mediaUrl = services.media ?: throw CameraException("No media service", Kind.Unsupported)
                    val profiles = api.getProfiles(mediaUrl)
                    if (profiles.isEmpty()) throw CameraException("The camera returned no video profile", Kind.NoProfile)

                    note("Profiles: " + profiles.joinToString { "${it.token}:${it.width}x${it.height}:${it.encoding}:ptz=${it.hasPtz}" })
                    val chosen = ProfilePicker.pickDefault(profiles)
                    val streamUri = resolveStreamUri(mediaUrl, chosen.token, deviceUrl)
                    val name = try {
                        api.deviceName(deviceUrl)
                    } catch (e: CameraException) {
                        null
                    } ?: host

                    val ptzToken = ProfilePicker.ptzToken(profiles, chosen)
                    val session = CameraSession(
                        displayName = name,
                        host = host,
                        profiles = profiles.sortedByDescending { it.pixels },
                        activeProfile = chosen,
                        streamUri = streamUri,
                        canPtz = services.ptz != null && profiles.any { it.hasPtz },
                        canReceiveEvents = services.events != null,
                    )
                    link = Link(deviceUrl, mediaUrl, services.ptz, services.events, ptzToken, session, username, password)
                    note("OK. Stream: ${session.streamUri}")
                    session
                } catch (e: CancellationException) {
                    resetState()
                    throw e
                } catch (e: CameraException) {
                    note("FAILED (${e.kind}): ${e.message}")
                    resetState()
                    throw e
                } catch (e: Exception) {
                    note("FAILED (unexpected ${e.javaClass.simpleName}): ${e.message}")
                    resetState()
                    throw CameraException(e.message ?: e.javaClass.simpleName, Kind.Other, e)
                }
            }
        }

    /** Tries each candidate URL with an unauthenticated call; a 401 still proves the service is there. */
    private fun findDeviceService(candidates: List<String>): String {
        var lastError: CameraException? = null
        for (url in candidates) {
            try {
                api.syncClock(url)
                note("  $url -> reachable")
                return url
            } catch (e: CameraException) {
                note("  $url -> ${e.kind}: ${e.message}")
                if (e.kind == Kind.Auth) return url
                lastError = e
            }
        }
        throw lastError ?: CameraException("Camera not reachable", Kind.Network)
    }

    private fun resolveStreamUri(mediaUrl: String, token: String, deviceUrl: String): String {
        val raw = api.getStreamUri(mediaUrl, token)
        val uri = try {
            URI(raw)
        } catch (e: Exception) {
            throw CameraException("Invalid stream address from camera", Kind.Protocol, e)
        }
        if (!"rtsp".equals(uri.scheme, ignoreCase = true) || uri.host == null) {
            throw CameraException("The camera returned a non-RTSP stream address", Kind.Protocol)
        }
        // Use the address we connected to (cameras often advertise an internal one), and drop any
        // credentials the camera may have embedded; ours are added only when the player starts.
        val deviceHost = URI(deviceUrl).host
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        val path = uri.rawPath.orEmpty()
        val query = if (uri.rawQuery != null) "?${uri.rawQuery}" else ""
        return "rtsp://$deviceHost$port$path$query"
    }

    override suspend fun selectProfile(token: String): CameraSession = withContext(Dispatchers.IO) {
        commandLock.withLock {
            val current = requireLink()
            val profile = current.session.profiles.firstOrNull { it.token == token }
                ?: throw CameraException("Unknown profile", Kind.Other)
            val streamUri = resolveStreamUri(current.mediaUrl, profile.token, current.deviceUrl)
            val updated = current.session.copy(activeProfile = profile, streamUri = streamUri)
            link = Link(
                current.deviceUrl, current.mediaUrl, current.ptzUrl, current.eventsUrl,
                current.ptzToken, updated, current.username, current.password,
            )
            updated
        }
    }

    override fun streamUriWithCredentials(): String? {
        val l = link ?: return null
        val uri = URI(l.session.streamUri)
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        val query = if (uri.rawQuery != null) "?${uri.rawQuery}" else ""
        return "rtsp://${enc(l.username)}:${enc(l.password)}@${uri.host}$port${uri.rawPath.orEmpty()}$query"
    }

    override suspend fun disconnect() {
        withContext(Dispatchers.IO) { commandLock.withLock { disconnectLocked() } }
    }

    private fun disconnectLocked() {
        resetState()
    }

    private fun resetState() {
        link = null
        soap.username = ""
        soap.password = ""
        soap.clockOffsetMillis = 0L
        binder.unbind()
    }

    // ---- PTZ ------------------------------------------------------------------------------

    override suspend fun move(velocity: PtzVelocity) {
        withLink { l -> api.continuousMove(requirePtz(l), l.ptzToken, velocity) }
    }

    override suspend fun stop() {
        withLink { l -> api.stop(requirePtz(l), l.ptzToken) }
    }

    override suspend fun presets(): List<PtzPreset> =
        withLink { l -> api.getPresets(requirePtz(l), l.ptzToken) }

    override suspend fun savePreset(name: String): PtzPreset =
        withLink { l -> api.setPreset(requirePtz(l), l.ptzToken, name) }

    override suspend fun removePreset(token: String) {
        withLink { l -> api.removePreset(requirePtz(l), l.ptzToken, token) }
    }

    override suspend fun gotoPreset(token: String) {
        withLink { l -> api.gotoPreset(requirePtz(l), l.ptzToken, token) }
    }

    override suspend fun gotoHome() {
        withLink { l -> api.gotoHome(requirePtz(l), l.ptzToken) }
    }

    private suspend fun <T> withLink(block: (Link) -> T): T = withContext(Dispatchers.IO) {
        commandLock.withLock { block(requireLink()) }
    }

    private fun requireLink(): Link = link ?: throw CameraException("Not connected", Kind.NotConnected)

    private fun requirePtz(l: Link): String =
        l.ptzUrl ?: throw CameraException("This camera has no PTZ service", Kind.Unsupported)

    // ---- Events ---------------------------------------------------------------------------

    override fun motionEvents(): Flow<MotionEvent> = flow {
        val l = requireLink()
        val eventsUrl = l.eventsUrl ?: throw CameraException("This camera has no event service", Kind.Unsupported)
        var failures = 0
        while (currentCoroutineContext().isActive) {
            var subscription: String? = null
            try {
                val created = withContext(Dispatchers.IO) { api.createPullPoint(eventsUrl) }
                subscription = created
                val renewAt = System.currentTimeMillis() + SUBSCRIPTION_LIFETIME_MS
                while (currentCoroutineContext().isActive && System.currentTimeMillis() < renewAt) {
                    val notifications = withContext(Dispatchers.IO) { api.pullMessages(created) }
                    failures = 0
                    if (notifications.any { it.isMotionActive }) emit(MotionEvent(System.currentTimeMillis()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e as? CameraException ?: CameraException(e.message ?: e.javaClass.simpleName, Kind.Network, e)
                // Unsupported / auth problems will not fix themselves; transient network errors might.
                if (failure.kind == Kind.Unsupported || failure.kind == Kind.Auth || ++failures >= MAX_EVENT_FAILURES) throw failure
                delay(3_000)
            } finally {
                val toClose = subscription
                if (toClose != null) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        try {
                            api.unsubscribe(toClose)
                        } catch (e: Exception) {
                            // best effort: the subscription expires on its own
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val DISCOVERY_TIMEOUT_MS = 4_000
        const val SUBSCRIPTION_LIFETIME_MS = 8 * 60 * 1000L
        const val MAX_EVENT_FAILURES = 5
    }
}
