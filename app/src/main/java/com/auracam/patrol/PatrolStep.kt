package com.auracam.patrol

import kotlin.math.abs

/**
 * One step of a patrol. After the step is performed the camera stays put for [dwellMinutes].
 *  - Preset: go to a saved position
 *  - Rotate: pan by [degrees] (positive = right, negative = left) using a timed move
 *  - Home:   go to the camera's home position
 */
data class PatrolStep(
    val kind: Kind,
    val presetToken: String = "",
    val label: String = "",
    val degrees: Int = 0,
    val dwellMinutes: Int = 15,
) {
    enum class Kind { Preset, Rotate, Home }

    /** Short text for lists and the notification. */
    val title: String
        get() = when (kind) {
            Kind.Preset -> label
            Kind.Rotate -> (if (degrees >= 0) "→ " else "← ") + abs(degrees) + "°"
            Kind.Home -> "Home"
        }

    fun encode(): String = when (kind) {
        Kind.Preset -> "P|${clean(presetToken)}|${clean(label)}|$dwellMinutes"
        Kind.Rotate -> "R|$degrees|$dwellMinutes"
        Kind.Home -> "H|$dwellMinutes"
    }

    companion object {
        const val MIN_DWELL = 1
        const val MAX_DWELL = 600

        private fun clean(text: String) = text.replace('|', '/').replace('\n', ' ')

        fun decode(line: String): PatrolStep? {
            val p = line.split('|')
            return try {
                when (p.firstOrNull()) {
                    "P" -> PatrolStep(Kind.Preset, presetToken = p[1], label = p[2], dwellMinutes = p[3].toInt())
                    "R" -> PatrolStep(Kind.Rotate, degrees = p[1].toInt(), dwellMinutes = p[2].toInt())
                    "H" -> PatrolStep(Kind.Home, dwellMinutes = p[1].toInt())
                    else -> null
                }?.let { it.copy(dwellMinutes = it.dwellMinutes.coerceIn(MIN_DWELL, MAX_DWELL)) }
            } catch (e: Exception) {
                null
            }
        }

        fun encodeAll(steps: List<PatrolStep>): String = steps.joinToString("\n") { it.encode() }

        fun decodeAll(text: String): List<PatrolStep> =
            text.lines().filter { it.isNotBlank() }.mapNotNull { decode(it) }

        /** The classic "turn 90° every N minutes": four quarter-turns, which returns to the start. */
        fun quarterTurns(dwellMinutes: Int): List<PatrolStep> =
            List(4) { PatrolStep(Kind.Rotate, degrees = 90, dwellMinutes = dwellMinutes) }
    }
}
