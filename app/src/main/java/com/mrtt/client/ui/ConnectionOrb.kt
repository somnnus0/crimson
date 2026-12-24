package com.mrtt.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Battery-friendly CRIMSON Power Core:
 * - Zero GPU frame loop when disconnected (0 FPS idle).
 * - Smooth lightweight Compose transition ONLY while connecting.
 * - Clean precision crimson double-bezel glow when connected.
 */
@Composable
internal fun ConnectionOrb(
    connected: Boolean,
    busy: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 1400f),
        label = "core_press",
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            connected -> colors.primary
            busy -> colors.secondary
            else -> Color(0xFF3A2428)
        },
        animationSpec = tween(320),
        label = "core_ring",
    )

    val glyphColor by animateColorAsState(
        targetValue = when {
            connected -> Color.White
            busy -> colors.secondary
            else -> Color(0xFFD6D6DC)
        },
        animationSpec = tween(260),
        label = "core_glyph",
    )

    val spinAngle = if (busy) {
        val transition = rememberInfiniteTransition(label = "core_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_deg",
        ).value
    } else {
        0f
    }

    val activeHaloAlpha = if (connected) {
        val transition = rememberInfiniteTransition(label = "core_breathe")
        transition.animateFloat(
            initialValue = 0.22f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "halo_alpha",
        ).value
    } else {
        0f
    }

    Box(
        modifier = modifier
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension * 0.40f

            // Ambient crimson halo ONLY when connected or connecting
            if (connected || busy) {
                val glowAlpha = if (connected) activeHaloAlpha else 0.26f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = glowAlpha),
                            colors.primary.copy(alpha = glowAlpha * 0.35f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = outerR * 1.48f,
                    ),
                    radius = outerR * 1.48f,
                    center = Offset(cx, cy),
                )
            }

            // Outer recessed carbon ring
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A1417), Color(0xFF0E0B0D)),
                    startY = cy - outerR,
                    endY = cy + outerR,
                ),
                radius = outerR,
                center = Offset(cx, cy),
            )

            // Outer metallic/crimson bezel stroke
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (connected) {
                        listOf(colors.secondary, colors.primary.copy(alpha = 0.65f))
                    } else {
                        listOf(ringColor.copy(alpha = 0.9f), ringColor.copy(alpha = 0.28f))
                    },
                    startY = cy - outerR,
                    endY = cy + outerR,
                ),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = if (connected) 2.2.dp.toPx() else 1.4.dp.toPx()),
            )

            // Inner core disc
            val innerR = outerR * 0.84f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (connected) {
                        listOf(Color(0xFF3E0A12), Color(0xFF1A090C), Color(0xFF100B0D))
                    } else {
                        listOf(Color(0xFF1D171A), Color(0xFF120F11), Color(0xFF0B0A0C))
                    },
                    center = Offset(cx, cy - innerR * 0.25f),
                    radius = innerR * 1.35f,
                ),
                radius = innerR,
                center = Offset(cx, cy),
            )

            // Subtle inner precision track
            drawCircle(
                color = if (connected) colors.primary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.06f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )

            // Rotating crimson progress arc when connecting
            if (busy) {
                val arcR = outerR * 1.07f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, colors.secondary, colors.primary, Color.Transparent),
                        center = Offset(cx, cy),
                    ),
                    startAngle = spinAngle,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Crisp Power Glyph
            val gR = outerR * 0.31f
            val strokeW = (outerR * 0.062f).coerceAtLeast(3.dp.toPx())
            drawArc(
                color = glyphColor,
                startAngle = -52f,
                sweepAngle = 284f,
                useCenter = false,
                topLeft = Offset(cx - gR, cy - gR),
                size = Size(gR * 2f, gR * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            drawLine(
                color = if (connected) colors.secondary else glyphColor,
                start = Offset(cx, cy - gR * 1.28f),
                end = Offset(cx, cy - gR * 0.14f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Crisp geometric CRIMSON shield emblem for top bar & drawer header */
@Composable
internal fun CrimsonShieldLogo(size: Dp = 32.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.24f)
            lineTo(w * 0.83f, h * 0.66f)
            cubicTo(w * 0.80f, h * 0.81f, w * 0.66f, h * 0.91f, w * 0.50f, h * 0.96f)
            cubicTo(w * 0.34f, h * 0.91f, w * 0.20f, h * 0.81f, w * 0.17f, h * 0.66f)
            lineTo(w * 0.12f, h * 0.24f)
            close()
        }
        drawPath(shield, color = Color(0xFF171114))
        drawPath(
            shield,
            color = primary,
            style = Stroke(width = w * 0.075f, join = StrokeJoin.Round),
        )
        val diamond = Path().apply {
            moveTo(w * 0.50f, h * 0.30f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.72f)
            lineTo(w * 0.32f, h * 0.50f)
            close()
        }
        drawPath(diamond, brush = Brush.verticalGradient(listOf(secondary, primary)))
    }
}

/** Razor-sharp circular Finland flag drawn via Canvas (works identically on all Android ROMs) */
@Composable
internal fun FinlandFlagBadge(size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val circlePath = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height))
        }
        clipPath(circlePath) {
            drawRect(Color.White)
            val finBlue = Color(0xFF003580)
            val crossH = this.size.height * 0.27f
            val crossW = this.size.width * 0.27f
            drawRect(
                color = finBlue,
                topLeft = Offset(0f, (this.size.height - crossH) / 2f),
                size = Size(this.size.width, crossH),
            )
            drawRect(
                color = finBlue,
                topLeft = Offset(this.size.width * 0.28f, 0f),
                size = Size(crossW, this.size.height),
            )
        }
        drawCircle(
            color = Color.White.copy(alpha = 0.18f),
            radius = r,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}
