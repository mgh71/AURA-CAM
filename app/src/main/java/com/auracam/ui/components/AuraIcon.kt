package com.auracam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class IconKind { Camera, Route, Plug, Settings, Plus, Minus, Home, Pin, Trash, Chevron }

/**
 * Tiny drawn icon set. Drawing them keeps the app free of the (huge) material-icons-extended
 * library and of its deprecations.
 * [rotation] only affects [IconKind.Chevron] (0 = pointing up).
 */
@Composable
fun AuraIcon(kind: IconKind, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, rotation: Float = 0f) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(w * x, w * y)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, p(x1, y1), p(x2, y2), strokeWidth = stroke.width, cap = StrokeCap.Round)

        when (kind) {
            IconKind.Camera -> {
                drawRoundRect(tint, p(0.1f, 0.26f), Size(w * 0.8f, w * 0.52f), CornerRadius(w * 0.1f), style = stroke)
                drawCircle(tint, w * 0.15f, p(0.5f, 0.52f), style = stroke)
            }
            IconKind.Route -> {
                drawCircle(tint, w * 0.1f, p(0.22f, 0.78f), style = stroke)
                drawCircle(tint, w * 0.1f, p(0.78f, 0.22f), style = stroke)
                val path = Path().apply {
                    moveTo(w * 0.3f, w * 0.72f)
                    lineTo(w * 0.5f, w * 0.5f)
                    lineTo(w * 0.5f, w * 0.38f)
                    lineTo(w * 0.7f, w * 0.28f)
                }
                drawPath(path, tint, style = stroke)
            }
            IconKind.Plug -> {
                line(0.35f, 0.15f, 0.35f, 0.38f)
                line(0.65f, 0.15f, 0.65f, 0.38f)
                drawRoundRect(tint, p(0.2f, 0.38f), Size(w * 0.6f, w * 0.25f), CornerRadius(w * 0.08f), style = stroke)
                line(0.5f, 0.63f, 0.5f, 0.88f)
            }
            IconKind.Settings -> {
                drawCircle(tint, w * 0.16f, p(0.5f, 0.5f), style = stroke)
                for (i in 0 until 8) {
                    val a = Math.PI * 2 * i / 8
                    val c = cos(a).toFloat()
                    val s = sin(a).toFloat()
                    line(0.5f + c * 0.28f, 0.5f + s * 0.28f, 0.5f + c * 0.4f, 0.5f + s * 0.4f)
                }
                drawCircle(tint, w * 0.28f, p(0.5f, 0.5f), style = stroke)
            }
            IconKind.Plus -> {
                line(0.2f, 0.5f, 0.8f, 0.5f)
                line(0.5f, 0.2f, 0.5f, 0.8f)
            }
            IconKind.Minus -> line(0.2f, 0.5f, 0.8f, 0.5f)
            IconKind.Home -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, w * 0.5f)
                    lineTo(w * 0.5f, w * 0.18f)
                    lineTo(w * 0.86f, w * 0.5f)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.25f, w * 0.44f)
                    lineTo(w * 0.25f, w * 0.82f)
                    lineTo(w * 0.75f, w * 0.82f)
                    lineTo(w * 0.75f, w * 0.44f)
                }
                drawPath(body, tint, style = stroke)
            }
            IconKind.Pin -> {
                drawCircle(tint, w * 0.18f, p(0.5f, 0.38f), style = stroke)
                line(0.5f, 0.56f, 0.5f, 0.88f)
            }
            IconKind.Trash -> {
                line(0.18f, 0.28f, 0.82f, 0.28f)
                line(0.4f, 0.16f, 0.6f, 0.16f)
                val body = Path().apply {
                    moveTo(w * 0.27f, w * 0.28f)
                    lineTo(w * 0.32f, w * 0.86f)
                    lineTo(w * 0.68f, w * 0.86f)
                    lineTo(w * 0.73f, w * 0.28f)
                }
                drawPath(body, tint, style = stroke)
            }
            IconKind.Chevron -> drawChevron(tint, stroke, rotation)
        }
    }
}

private fun DrawScope.drawChevron(tint: Color, stroke: Stroke, degrees: Float) {
    val w = size.width
    rotate(degrees, pivot = Offset(w / 2f, w / 2f)) {
        val path = Path().apply {
            moveTo(w * 0.25f, w * 0.62f)
            lineTo(w * 0.5f, w * 0.36f)
            lineTo(w * 0.75f, w * 0.62f)
        }
        drawPath(path, tint, style = stroke)
    }
}
