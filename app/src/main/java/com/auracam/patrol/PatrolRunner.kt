package com.auracam.patrol

import com.auracam.domain.camera.CameraAdapter
import com.auracam.domain.camera.PtzPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Cycles the camera through saved presets with a dwell time. It lives at application scope (not in a
 * ViewModel) and is kept alive by [PatrolService], so it keeps running when the app is in the background.
 * Temporary camera/network failures are retried; it only gives up after [MAX_CONSECUTIVE_FAILURES].
 */
class PatrolRunner(
    private val camera: CameraAdapter,
    private val scope: CoroutineScope,
) {
    data class State(
        val running: Boolean = false,
        val currentName: String? = null,
        val failing: Boolean = false,
        val gaveUp: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    fun start(stops: List<PtzPreset>, dwellSeconds: Int) {
        if (stops.isEmpty() || _state.value.running) return
        _state.value = State(running = true)
        job = scope.launch {
            val self = coroutineContext[Job]
            var consecutiveFailures = 0
            try {
                while (isActive) {
                    for (stop in stops) {
                        if (!isActive) break
                        try {
                            camera.gotoPreset(stop.token)
                            consecutiveFailures = 0
                            _state.value = State(running = true, currentName = stop.name)
                            delay(dwellSeconds * 1000L)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // CameraException or any unexpected runtime error: never crash the app, retry.
                            consecutiveFailures++
                            _state.value = State(running = true, currentName = stop.name, failing = true)
                            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                                _state.value = State(running = false, gaveUp = true)
                                return@launch
                            }
                            delay(RETRY_DELAY_MS)
                        }
                    }
                }
            } finally {
                // Only the current run may reset the state (a stop() followed by a quick start()
                // must not be overwritten by the old, still-unwinding job).
                if (job === self && _state.value.running) _state.value = State(running = false)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = State(running = false)
    }

    private companion object {
        const val MAX_CONSECUTIVE_FAILURES = 20
        const val RETRY_DELAY_MS = 30_000L
    }
}
