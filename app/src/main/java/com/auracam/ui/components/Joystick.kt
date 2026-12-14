package com.auracam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.auracam.ui.theme.AuraColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign

/**
 * Analogue pan/tilt joystick: the further the knob is dragged, the faster the camera moves
 * (with a small dead zone and a gentle response curve for fine positioning).
 * Reports pan in -1..1 (right positive) and tilt in -1..1 (up positive); [onRelease] on lift-off.
 */
@Composable
fun Joystick(
    onMove: (pan: Float, tilt: Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnRelease by rememberUpdatedState(onRelease)
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var knob by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier
            .aspectRatio(1f)
            .onSizeChanged { boxSize = it }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragEnd = {
                        knob = Offset.Zero
                        currentOnRelease()
                    },
                    onDragCancel = {
                        knob = Offset.Zero
                        currentOnRelease()
                    },
                ) { change, drag ->
                    change.consume()
                    val radius = boxSize.width / 2f * 0.62f
                    var next = knob + drag
                    val length = hypot(next.x, next.y)
                    if (length > radius) next = next * (radius / length)
                    knob = next
                    val nx = shape(next.x / radius)
                    val ny = shape(-next.y / radius)
                    currentOnMove(nx, ny)
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val base = size.width / 2f
            val alpha = if (enabled) 1f else 0.4f
            drawCircle(AuraColors.PanelHigh.copy(alpha = alpha), base, center)
            drawCircle(AuraColors.TextLow.copy(alpha = 0.35f * alpha), base - 2f, center, style = Stroke(width = 2f))
            drawCircle(AuraColors.TextLow.copy(alpha = 0.2f * alpha), base * 0.62f, center, style = Stroke(width = 2f))
            drawCircle(
                (if (knob == Offset.Zero) AuraColors.Accent else Color.White).copy(alpha = alpha),
                base * 0.26f,
                center + knob,
            )
        }
    }
}

/** Dead zone of 12 %, then a curve that is gentle near the centre and full-speed at the edge. */
private fun shape(value: Float): Float {
    val v = value.coerceIn(-1f, 1f)
    val magnitude = abs(v)
    if (magnitude < 0.12f) return 0f
    val scaled = (magnitude - 0.12f) / 0.88f
    val curved = scaled.pow(1.4f)
    // Quantise so tiny finger jitters do not generate a flood of network commands.
    return (sign(v) * (Math.round(curved * 20f) / 20f)).coerceIn(-1f, 1f)
}
