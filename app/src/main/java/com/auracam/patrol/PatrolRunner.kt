package com.auracam.patrol

import com.auracam.domain.camera.CameraAdapter
import com.auracam.domain.camera.PtzVelocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Runs a list of [PatrolStep]s in a loop. It lives at application scope (not in a ViewModel) and is
 * kept alive by [PatrolService], so it keeps running when the app is in the background.
 * Temporary camera/network failures are retried; it only gives up after [MAX_CONSECUTIVE_FAILURES].
 */
class PatrolRunner(
    private val camera: CameraAdapter,
    private val scope: CoroutineScope,
) {
    data class State(
        val running: Boolean = false,
        val currentName: String? = null,
        val stepIndex: Int = -1,
        val failing: Boolean = false,
        val gaveUp: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    /** @param degreesPerSecond measured turning speed at [ROTATE_SPEED] (see the calibration in the app). */
    fun start(steps: List<PatrolStep>, degreesPerSecond: Float) {
        if (steps.isEmpty() || _state.value.running) return
        _state.value = State(running = true)
        job = scope.launch {
            val self = coroutineContext[Job]
            var consecutiveFailures = 0
            try {
                while (isActive) {
                    for ((index, step) in steps.withIndex()) {
                        if (!isActive) break
                        try {
                            perform(step, degreesPerSecond)
                            consecutiveFailures = 0
                            _state.value = State(running = true, currentName = step.title, stepIndex = index)
                            delay(step.dwellMinutes * 60_000L)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // CameraException or any unexpected runtime error: never crash the app, retry.
                            consecutiveFailures++
                            _state.value = State(running = true, currentName = step.title, stepIndex = index, failing = true)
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

    private suspend fun perform(step: PatrolStep, degreesPerSecond: Float) {
        when (step.kind) {
            PatrolStep.Kind.Preset -> camera.gotoPreset(step.presetToken)
            PatrolStep.Kind.Home -> camera.gotoHome()
            PatrolStep.Kind.Rotate -> rotate(step.degrees, degreesPerSecond)
        }
    }

    /** Timed pan: speed is fixed, so duration = degrees / (degrees per second). */
    private suspend fun rotate(degrees: Int, degreesPerSecond: Float) {
        if (degrees == 0 || degreesPerSecond <= 0f) return
        val millis = (abs(degrees) / degreesPerSecond * 1000f).toLong()
        val pan = if (degrees > 0) ROTATE_SPEED else -ROTATE_SPEED
        camera.move(PtzVelocity(pan, 0f))
        try {
            delay(millis)
        } finally {
            // Whatever happens (cancel, error) the camera must not keep turning.
            withContext(NonCancellable) {
                repeat(3) { attempt ->
                    try {
                        camera.stop()
                        return@withContext
                    } catch (e: Exception) {
                        if (attempt < 2) delay(200)
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = State(running = false)
    }

    companion object {
        /** Joystick-equivalent speed used for timed rotations. */
        const val ROTATE_SPEED = 0.5f
        private const val MAX_CONSECUTIVE_FAILURES = 20
        private const val RETRY_DELAY_MS = 30_000L
    }
}
