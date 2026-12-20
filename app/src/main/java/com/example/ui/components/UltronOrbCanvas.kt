package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.OrbState
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCrimsonCore
import com.example.ui.theme.UltronCrimsonDeep
import com.example.ui.theme.UltronCyan
import com.example.ui.theme.UltronVoid
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun UltronOrbCanvas(
    state: OrbState,
    audioLevel: Float = 0f,
    size: Dp = 180.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "ultron_orb")

    val rotationSlow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    OrbState.EXECUTING -> 1600
                    OrbState.THINKING -> 2200
                    OrbState.RECOVERING -> 1800
                    OrbState.LISTENING -> 4800
                    OrbState.SPEAKING -> 3800
                    OrbState.ERROR -> 6500
                    OrbState.IDLE -> 11000
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation_slow",
    )

    val rotationReverse by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    OrbState.EXECUTING -> 1200
                    OrbState.THINKING -> 1700
                    OrbState.RECOVERING -> 1400
                    else -> 8500
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation_reverse",
    )

    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    OrbState.EXECUTING -> 520
                    OrbState.RECOVERING -> 560
                    OrbState.LISTENING -> 620
                    OrbState.SPEAKING -> 380
                    OrbState.THINKING -> 760
                    OrbState.ERROR -> 460
                    OrbState.IDLE -> 2200
                },
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    // Orb Color Specification:
    // IDLE -> Orange/Yellow, LISTENING -> Red animated waveform, THINKING -> Rotating Crimson/White,
    // SPEAKING -> Pulsing Red, RECOVERING -> Amber/Cyan sweep, EXECUTING -> Teal, ERROR -> Warning Orange.
    val accent = when (state) {
        OrbState.IDLE -> UltronAmber
        OrbState.ERROR -> Color(0xFFFF7A18)
        OrbState.EXECUTING -> UltronCyan
        OrbState.RECOVERING -> Color(0xFFFFC145)
        OrbState.LISTENING, OrbState.SPEAKING, OrbState.THINKING -> UltronCrimson
    }
    val brightCore = when (state) {
        OrbState.IDLE -> Color(0xFFFFE082)
        OrbState.ERROR -> Color(0xFFFFC28A)
        OrbState.EXECUTING -> Color(0xFF8CFFF7)
        OrbState.RECOVERING -> UltronCyan
        OrbState.THINKING -> Color.White
        OrbState.LISTENING, OrbState.SPEAKING -> UltronCrimsonCore
    }
    val deepGlow = when (state) {
        OrbState.IDLE -> Color(0xFF5D3A00)
        OrbState.ERROR -> Color(0xFF6B2800)
        OrbState.EXECUTING -> Color(0xFF004F4A)
        OrbState.RECOVERING -> Color(0xFF3E4A18)
        OrbState.LISTENING, OrbState.SPEAKING, OrbState.THINKING -> UltronCrimsonDeep
    }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val center = Offset(cx, cy)
        val radius = minOf(cx, cy)
        val reactiveBoost = if (state == OrbState.LISTENING) audioLevel.coerceIn(0f, 1f) * 0.14f else 0f

        // 1. Ambient radial halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.36f * pulse),
                    deepGlow.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = center,
                radius = radius * (1.0f + reactiveBoost),
            ),
            radius = radius,
            center = center,
        )

        // 2. Dark obsidian chassis ring
        drawCircle(
            color = UltronVoid.copy(alpha = 0.92f),
            radius = radius * 0.78f,
            center = center,
        )
        drawCircle(
            color = accent.copy(alpha = 0.30f),
            radius = radius * 0.78f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
        )

        // 3. Outer audio-reactive waveform ticks (LISTENING / SPEAKING)
        if (state == OrbState.LISTENING || state == OrbState.SPEAKING) {
            val waveR = radius * (0.84f + (pulse - 0.85f) * 0.7f + reactiveBoost)
            drawCircle(
                color = accent.copy(alpha = 0.6f),
                radius = waveR.coerceAtMost(radius * 0.97f),
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
            val tickCount = 28
            for (i in 0 until tickCount) {
                val angle = Math.toRadians((i * (360f / tickCount) + rotationSlow * 0.5f).toDouble())
                val innerR = radius * 0.79f
                val amp = if (state == OrbState.SPEAKING) {
                    (sin(i * 1.4f + rotationSlow * 0.09f) * 0.5f + 0.5f) * 0.12f
                } else {
                    (0.03f + reactiveBoost * 0.8f) * (sin(i * 0.9f + rotationSlow * 0.05f) * 0.5f + 0.5f)
                }
                val outerR = radius * (0.82f + amp)
                drawLine(
                    color = accent.copy(alpha = 0.82f),
                    start = Offset(cx + cos(angle).toFloat() * innerR, cy + sin(angle).toFloat() * innerR),
                    end = Offset(cx + cos(angle).toFloat() * outerR, cy + sin(angle).toFloat() * outerR),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // 4. Segmented rotating outer arc
        rotate(degrees = rotationSlow, pivot = center) {
            val arcRadius = radius * 0.68f
            val topLeft = Offset(cx - arcRadius, cy - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val sweep = when (state) {
                OrbState.THINKING -> 96f
                OrbState.RECOVERING -> 115f
                OrbState.EXECUTING -> 82f
                else -> 62f
            }
            for (angle in listOf(0f, 120f, 240f)) {
                drawArc(
                    color = accent.copy(alpha = if (state == OrbState.THINKING || state == OrbState.RECOVERING) 0.95f else 0.76f),
                    startAngle = angle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        // 5. Counter-rotating inner precision arc
        rotate(degrees = rotationReverse, pivot = center) {
            val innerArcR = radius * 0.54f
            val topLeft = Offset(cx - innerArcR, cy - innerArcR)
            val arcSize = Size(innerArcR * 2f, innerArcR * 2f)
            drawArc(
                color = brightCore.copy(alpha = 0.72f),
                startAngle = 30f,
                sweepAngle = if (state == OrbState.RECOVERING) 110f else 90f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = brightCore.copy(alpha = 0.48f),
                startAngle = 210f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // 6. Glowing reactor core
        val coreRadius = radius * (0.36f * pulse + reactiveBoost * 0.45f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF8EE),
                    brightCore,
                    accent,
                    deepGlow.copy(alpha = 0.8f),
                ),
                center = center,
                radius = coreRadius,
            ),
            radius = coreRadius,
            center = center,
        )

        // 7. Crisp inner glass ring
        drawCircle(
            color = Color.White.copy(alpha = 0.45f),
            radius = coreRadius * 0.52f,
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )

        // 8. Error warning bars
        if (state == OrbState.ERROR) {
            drawLine(
                color = Color.White.copy(alpha = 0.9f),
                start = Offset(cx, cy - coreRadius * 0.36f),
                end = Offset(cx, cy + coreRadius * 0.1f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 2.dp.toPx(),
                center = Offset(cx, cy + coreRadius * 0.28f),
            )
        }
    }
}
