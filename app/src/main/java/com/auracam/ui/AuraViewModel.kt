package com.auracam.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auracam.AuraApplication
import com.auracam.R
import com.auracam.domain.camera.CameraException
import com.auracam.domain.camera.CameraException.Kind
import com.auracam.domain.camera.PtzVelocity
import com.auracam.patrol.PatrolRunner
import com.auracam.patrol.PatrolService
import com.auracam.patrol.PatrolStep
import com.auracam.domain.camera.PtzPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

class AuraViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AuraApplication).container
    private val camera = container.camera

    fun diagnosticsText(): String = camera.diagnostics()
    private val settings = container.settings
    private val patrol = container.patrol

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = Channel<UiText>(Channel.BUFFERED)
    val messages: Flow<UiText> = _messages.receiveAsFlow()

    private sealed interface PtzCommand {
        data class Move(val velocity: PtzVelocity) : PtzCommand
        data object Stop : PtzCommand
    }

    // CONFLATED: only the newest command matters, and Stop is never reordered before an older Move.
    private val ptzCommands = Channel<PtzCommand>(Channel.CONFLATED)
    private var lastVelocity = PtzVelocity(0f, 0f, 0f)
    private var lastMoveSentAt = 0L
    private var lastErrorAt = 0L
    private var motionJob: Job? = null
    private var discoverJob: Job? = null

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

    init {
        viewModelScope.launch {
            for (command in ptzCommands) runPtz(command)
        }
        viewModelScope.launch {
            patrol.state.collect { p -> _state.update { it.copy(patrol = p) } }
        }
        val existing = camera.session
        if (existing != null) {
            // The process outlived the Activity (e.g. patrol running): re-attach to the live connection.
            _state.update { it.copy(session = existing, tab = AppTab.Camera) }
            refreshPresets()
        } else if (_state.value.host.isNotBlank() && _state.value.username.isNotBlank() && _state.value.password.isNotBlank()) {
            connect()
        }
    }

    private fun initialState(): UiState {
        val remember = settings.rememberPassword
        return UiState(
            host = settings.host,
            username = settings.username,
            password = if (remember) settings.savedPassword().orEmpty() else "",
            rememberPassword = remember,
            patrolSteps = PatrolStep.decodeAll(settings.patrolSteps),
            degreesPerSecond = settings.degreesPerSecond,
            patrol = patrol.state.value,
        )
    }

    // ---- Navigation & form ----------------------------------------------------------------

    fun selectTab(tab: AppTab) = _state.update { it.copy(tab = tab) }
    fun onHostChange(value: String) = _state.update { it.copy(host = value) }
    fun onUsernameChange(value: String) = _state.update { it.copy(username = value) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value) }

    fun onRememberChange(value: Boolean) {
        settings.rememberPassword = value
        if (!value) settings.savePassword(null)
        _state.update { it.copy(rememberPassword = value) }
    }

    fun setLanguage(code: String) {
        settings.language = code
    }

    fun forgetSavedCredentials() {
        settings.forgetCredentials()
        _state.update { it.copy(password = "", rememberPassword = false) }
        message(R.string.msg_credentials_forgotten)
    }

    // ---- Discovery & connection -----------------------------------------------------------

    fun discover() {
        if (_state.value.discovering) return
        _state.update { it.copy(discovering = true, discoveryDone = false) }
        discoverJob = viewModelScope.launch {
            try {
                val found = camera.discover()
                _state.update { it.copy(discovered = found, discovering = false, discoveryDone = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraException) {
                _state.update { it.copy(discovering = false, discoveryDone = true) }
                report(e, force = true)
            }
        }
    }

    fun useDiscovered(host: String) = _state.update { it.copy(host = host) }

    fun connect() {
        val s = _state.value
        if (s.connecting) return
        if (s.host.isBlank()) return message(R.string.err_host_required)
        if (s.username.isBlank() || s.password.isBlank()) return message(R.string.err_credentials_required)
        _state.update { it.copy(connecting = true) }
        viewModelScope.launch {
            try {
                stopMotionJob()
                val session = camera.connect(s.host.trim(), s.username.trim(), s.password)
                settings.host = s.host.trim()
                settings.username = s.username.trim()
                settings.savePassword(if (s.rememberPassword) s.password else null)
                _state.update {
                    it.copy(
                        connecting = false, session = session, tab = AppTab.Camera,
                        presets = emptyList(), motionMonitoring = false,
                    )
                }
                message(R.string.msg_connected, session.displayName)
                refreshPresets()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraException) {
                _state.update { it.copy(connecting = false) }
                report(e, force = true)
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            patrol.stop()
            stopMotionJob()
            try {
                camera.stop()
            } catch (e: CameraException) {
                // best effort: the camera also stops by itself (move timeout)
            }
            camera.disconnect()
            _state.update {
                it.copy(session = null, presets = emptyList(), motionMonitoring = false, tab = AppTab.Setup)
            }
        }
    }

    fun selectProfile(token: String) {
        viewModelScope.launch {
            try {
                val session = camera.selectProfile(token)
                _state.update { it.copy(session = session) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraException) {
                report(e)
            }
        }
    }

    fun streamUri(): String? = camera.streamUriWithCredentials()

    // ---- PTZ ------------------------------------------------------------------------------

    /** Called continuously while the joystick is held. Values are -1..1, tilt positive = up. */
    fun ptzMove(pan: Float, tilt: Float, zoom: Float = 0f) {
        val velocity = PtzVelocity(pan, tilt, zoom)
        if (velocity.isZero) return ptzStop()
        val now = System.currentTimeMillis()
        val changedEnough = abs(velocity.pan - lastVelocity.pan) >= 0.05f ||
            abs(velocity.tilt - lastVelocity.tilt) >= 0.05f ||
            velocity.zoom != lastVelocity.zoom
        if (!changedEnough || now - lastMoveSentAt < 80) return
        lastVelocity = velocity
        lastMoveSentAt = now
        ptzCommands.trySend(PtzCommand.Move(velocity))
    }

    fun ptzStop() {
        lastVelocity = PtzVelocity(0f, 0f, 0f)
        ptzCommands.trySend(PtzCommand.Stop)
    }

    private suspend fun runPtz(command: PtzCommand) {
        try {
            when (command) {
                is PtzCommand.Move -> camera.move(command.velocity)
                PtzCommand.Stop -> stopWithRetry()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CameraException) {
            report(e)
        }
    }

    /** A lost "stop" would leave the camera moving, so it is worth retrying. */
    private suspend fun stopWithRetry() {
        var attempt = 0
        while (true) {
            try {
                camera.stop()
                return
            } catch (e: CameraException) {
                attempt++
                if (attempt >= 3 || e.kind == Kind.NotConnected || e.kind == Kind.Unsupported) throw e
                delay(150)
            }
        }
    }

    fun goHome() = launchCamera { camera.gotoHome() }

    fun gotoPreset(token: String) = launchCamera { camera.gotoPreset(token) }

    fun savePreset(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        launchCamera {
            camera.savePreset(clean)
            refreshPresetsNow()
            message(R.string.msg_preset_saved, clean)
        }
    }

    fun deletePreset(token: String) = launchCamera {
        camera.removePreset(token)
        setSteps(_state.value.patrolSteps.filterNot { it.kind == PatrolStep.Kind.Preset && it.presetToken == token })
        refreshPresetsNow()
    }

    private fun refreshPresets() {
        launchCamera { refreshPresetsNow() }
    }

    private suspend fun refreshPresetsNow() {
        val presets = camera.presets()
        _state.update { it.copy(presets = presets) }
    }

    private fun launchCamera(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraException) {
                report(e)
            }
        }
    }

    // ---- Motion events --------------------------------------------------------------------

    fun setMotionMonitoring(enabled: Boolean) {
        stopMotionJob()
        if (!enabled) {
            _state.update { it.copy(motionMonitoring = false) }
            return
        }
        _state.update { it.copy(motionMonitoring = true) }
        motionJob = viewModelScope.launch {
            try {
                camera.motionEvents().collect { event ->
                    val time = Instant.ofEpochMilli(event.epochMillis).atZone(ZoneId.systemDefault()).format(timeFormat)
                    _state.update { it.copy(motionMarkers = (listOf(time) + it.motionMarkers).take(MAX_MARKERS)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(motionMonitoring = false) }
                report(e as? CameraException ?: CameraException(e.message.orEmpty(), Kind.Network, e), force = true)
            }
        }
    }

    fun clearMotionMarkers() = _state.update { it.copy(motionMarkers = emptyList()) }

    private fun stopMotionJob() {
        motionJob?.cancel()
        motionJob = null
    }

    // ---- Patrol ---------------------------------------------------------------------------

    private fun setSteps(steps: List<PatrolStep>) {
        settings.patrolSteps = PatrolStep.encodeAll(steps)
        _state.update { it.copy(patrolSteps = steps) }
    }

    fun addPresetStep(preset: PtzPreset) =
        setSteps(_state.value.patrolSteps + PatrolStep(PatrolStep.Kind.Preset, presetToken = preset.token, label = preset.name))

    fun addRotateStep(degrees: Int) =
        setSteps(_state.value.patrolSteps + PatrolStep(PatrolStep.Kind.Rotate, degrees = degrees.coerceIn(-360, 360)))

    fun addHomeStep() = setSteps(_state.value.patrolSteps + PatrolStep(PatrolStep.Kind.Home))

    fun removeStep(index: Int) {
        val steps = _state.value.patrolSteps
        if (index in steps.indices) setSteps(steps.filterIndexed { i, _ -> i != index })
    }

    fun moveStep(index: Int, delta: Int) {
        val steps = _state.value.patrolSteps.toMutableList()
        val target = index + delta
        if (index !in steps.indices || target !in steps.indices) return
        val item = steps.removeAt(index)
        steps.add(target, item)
        setSteps(steps)
    }

    fun setStepDwell(index: Int, minutes: Int) {
        val steps = _state.value.patrolSteps
        if (index !in steps.indices) return
        val clamped = minutes.coerceIn(PatrolStep.MIN_DWELL, PatrolStep.MAX_DWELL)
        setSteps(steps.mapIndexed { i, s -> if (i == index) s.copy(dwellMinutes = clamped) else s })
    }

    /** Ready-made plan: turn 90 degrees every [dwellMinutes] minutes (four steps = one full circle). */
    fun applyQuarterTurnTemplate(dwellMinutes: Int) = setSteps(PatrolStep.quarterTurns(dwellMinutes))

    fun applyPresetTourTemplate(dwellMinutes: Int) = setSteps(
        _state.value.presets.map {
            PatrolStep(PatrolStep.Kind.Preset, presetToken = it.token, label = it.name, dwellMinutes = dwellMinutes)
        },
    )

    fun clearSteps() = setSteps(emptyList())

    /** Pans for [CALIBRATION_SECONDS] so the user can measure how far the camera turned. */
    fun testRotation() {
        if (_state.value.calibrating) return
        _state.update { it.copy(calibrating = true) }
        viewModelScope.launch {
            try {
                camera.move(PtzVelocity(PatrolRunner.ROTATE_SPEED, 0f))
                delay(CALIBRATION_SECONDS * 1000L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraException) {
                report(e, force = true)
            } finally {
                try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { stopWithRetry() }
                } catch (e: Exception) {
                    // best effort
                }
                _state.update { it.copy(calibrating = false) }
            }
        }
    }

    /** The user measured that the test rotation turned the camera by [degrees]. */
    fun applyCalibration(degrees: Float) {
        if (degrees <= 0f || degrees > 720f) return
        val dps = degrees / CALIBRATION_SECONDS
        settings.degreesPerSecond = dps
        _state.update { it.copy(degreesPerSecond = dps) }
    }

    fun togglePatrol() {
        val s = _state.value
        if (s.patrol.running) {
            patrol.stop()
            return
        }
        if (s.session == null) return message(R.string.err_not_connected)
        if (s.patrolSteps.isEmpty()) return message(R.string.err_patrol_need_steps)
        patrol.start(s.patrolSteps, s.degreesPerSecond)
        PatrolService.start(getApplication())
    }

    // ---- Messages -------------------------------------------------------------------------

    private fun message(id: Int, vararg args: Any) {
        _messages.trySend(UiText.Res(id, args.toList()))
    }

    private fun report(e: CameraException, force: Boolean = false) {
        // Don't flood the user while a joystick drag fails repeatedly.
        val now = System.currentTimeMillis()
        if (!force && now - lastErrorAt < 2_000) return
        lastErrorAt = now
        val text = when (e.kind) {
            Kind.MissingCredentials -> UiText.Res(R.string.err_credentials_required)
            Kind.InvalidAddress -> UiText.Res(R.string.err_invalid_address)
            Kind.PublicAddress -> UiText.Res(R.string.err_public_address)
            Kind.Auth -> UiText.Res(R.string.err_auth)
            Kind.Network -> UiText.Res(R.string.err_network, listOf(e.message.orEmpty()))
            Kind.Unsupported -> UiText.Res(R.string.err_unsupported)
            Kind.NotConnected -> UiText.Res(R.string.err_not_connected)
            Kind.NoProfile -> UiText.Res(R.string.err_no_profile)
            Kind.Protocol, Kind.Other -> UiText.Res(R.string.err_protocol, listOf(e.message.orEmpty()))
        }
        _messages.trySend(text)
    }

    override fun onCleared() {
        // The connection and patrol deliberately outlive the screen (see AppContainer); only
        // screen-bound work is stopped here.
        stopMotionJob()
        discoverJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val MAX_MARKERS = 20
        const val CALIBRATION_SECONDS = 5
    }
}
