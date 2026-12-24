package app.crimson.vpn

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Gothic-refined CRIMSON Power Core:
 * - 0 FPS / 0% GPU when idle OR steadily connected.
 * - Tap = connect / disconnect; Long press = quick reconnect.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConnectionOrb(
    connected: Boolean,
    busy: Boolean,
    label: String,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 1400f),
        label = "core_press",
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            connected -> colors.primary
            busy -> colors.secondary
            else -> colors.outlineVariant
        },
        animationSpec = tween(240),
        label = "core_ring",
    )

    val glyphColor by animateColorAsState(
        targetValue = when {
            connected -> Color.White
            busy -> colors.secondary
            else -> Color(0xFFD2D0D8)
        },
        animationSpec = tween(220),
        label = "core_glyph",
    )

    val spinAngle = if (busy && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "core_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_deg",
        ).value
    } else {
        0f
    }

    Box(
        modifier = modifier
            .semantics { contentDescription = label }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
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

            if (connected || busy) {
                val glowAlpha = if (connected) 0.36f else 0.24f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = glowAlpha),
                            colors.primary.copy(alpha = glowAlpha * 0.26f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = outerR * 1.48f,
                    ),
                    radius = outerR * 1.48f,
                    center = Offset(cx, cy),
                )
            }

            // Subtle gothic outer filigree ring
            drawCircle(
                color = if (connected) colors.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.045f),
                radius = outerR * 1.07f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.8.dp.toPx()),
            )

            // Recessed carbon body
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF171216), Color(0xFF0A080B)),
                    startY = cy - outerR,
                    endY = cy + outerR,
                ),
                radius = outerR,
                center = Offset(cx, cy),
            )

            // Precision crimson bezel
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (connected) {
                        listOf(colors.secondary, colors.primary.copy(alpha = 0.55f))
                    } else {
                        listOf(ringColor.copy(alpha = 0.95f), ringColor.copy(alpha = 0.25f))
                    },
                    startY = cy - outerR,
                    endY = cy + outerR,
                ),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = if (connected) 2.2.dp.toPx() else 1.4.dp.toPx()),
            )

            val innerR = outerR * 0.83f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (connected) {
                        listOf(colors.primaryContainer.copy(alpha = 0.95f), Color(0xFF16070A), Color(0xFF0B080A))
                    } else {
                        listOf(Color(0xFF1B1519), Color(0xFF100D10), Color(0xFF080709))
                    },
                    center = Offset(cx, cy - innerR * 0.22f),
                    radius = innerR * 1.35f,
                ),
                radius = innerR,
                center = Offset(cx, cy),
            )

            drawCircle(
                color = if (connected) colors.primary.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.055f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 0.9.dp.toPx()),
            )

            if (busy && !reducedMotion) {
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
                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Power glyph
            val gR = outerR * 0.30f
            val strokeW = (outerR * 0.06f).coerceAtLeast(2.8.dp.toPx())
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

@Composable
internal fun SpeedSparkline(
    samples: List<Float>,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(26.dp),
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val linePath = Path()
        val fillPath = Path()
        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - ((v / maxVal).coerceIn(0f, 1f) * (size.height * 0.82f)) - 2f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(primary.copy(alpha = 0.24f), Color.Transparent)
            ),
        )
        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(listOf(primary.copy(alpha = 0.6f), secondary)),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
internal fun CrimsonShieldLogo(size: Dp = 32.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.06f)
            lineTo(w * 0.88f, h * 0.22f)
            lineTo(w * 0.83f, h * 0.66f)
            cubicTo(w * 0.80f, h * 0.81f, w * 0.66f, h * 0.91f, w * 0.50f, h * 0.97f)
            cubicTo(w * 0.34f, h * 0.91f, w * 0.20f, h * 0.81f, w * 0.17f, h * 0.66f)
            lineTo(w * 0.12f, h * 0.22f)
            close()
        }
        drawPath(shield, color = Color(0xFF140E11))
        drawPath(shield, color = primary, style = Stroke(width = w * 0.072f, join = StrokeJoin.Round))
        val diamond = Path().apply {
            moveTo(w * 0.50f, h * 0.29f)
            lineTo(w * 0.67f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.72f)
            lineTo(w * 0.33f, h * 0.50f)
            close()
        }
        drawPath(diamond, brush = Brush.verticalGradient(listOf(secondary, primary)))
    }
}

/** Масштабируемый значок флага для любых будущих локаций */
@Composable
internal fun CountryFlagBadge(countryCode: String, size: Dp = 28.dp) {
    val cc = countryCode.uppercase()
    if (cc == "FI") {
        FinlandFlagBadge(size)
        return
    }
    if (cc in setOf("DE", "NL", "EE", "PL", "SE")) {
        Canvas(modifier = Modifier.size(size)) {
            val circle = Path().apply { addOval(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height)) }
            clipPath(circle) {
                when (cc) {
                    "DE" -> {
                        drawRect(Color(0xFF111111), Offset(0f, 0f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color(0xFFDD0000), Offset(0f, this.size.height / 3f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color(0xFFFFCE00), Offset(0f, this.size.height * 2f / 3f), Size(this.size.width, this.size.height / 3f))
                    }
                    "NL" -> {
                        drawRect(Color(0xFFAE1C28), Offset(0f, 0f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color.White, Offset(0f, this.size.height / 3f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color(0xFF21468B), Offset(0f, this.size.height * 2f / 3f), Size(this.size.width, this.size.height / 3f))
                    }
                    "EE" -> {
                        drawRect(Color(0xFF0072CE), Offset(0f, 0f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color(0xFF111111), Offset(0f, this.size.height / 3f), Size(this.size.width, this.size.height / 3f))
                        drawRect(Color.White, Offset(0f, this.size.height * 2f / 3f), Size(this.size.width, this.size.height / 3f))
                    }
                    "PL" -> {
                        drawRect(Color.White, Offset(0f, 0f), Size(this.size.width, this.size.height / 2f))
                        drawRect(Color(0xFFDC143C), Offset(0f, this.size.height / 2f), Size(this.size.width, this.size.height / 2f))
                    }
                    "SE" -> {
                        drawRect(Color(0xFF006AA7))
                        drawRect(Color(0xFFFECC00), Offset(0f, this.size.height * 0.39f), Size(this.size.width, this.size.height * 0.22f))
                        drawRect(Color(0xFFFECC00), Offset(this.size.width * 0.30f, 0f), Size(this.size.width * 0.22f, this.size.height))
                    }
                }
            }
            drawCircle(Color.White.copy(alpha = 0.16f), radius = this.size.minDimension / 2f, style = Stroke(1.dp.toPx()))
        }
        return
    }
    // Универсальный готический монограмм-бейдж для любой другой страны
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = cc.take(2).ifBlank { "GL" },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
internal fun FinlandFlagBadge(size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val circlePath = Path().apply {
            addOval(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height))
        }
        clipPath(circlePath) {
            drawRect(Color.White)
            val finBlue = Color(0xFF003580)
            val crossH = this.size.height * 0.27f
            val crossW = this.size.width * 0.27f
            drawRect(finBlue, Offset(0f, (this.size.height - crossH) / 2f), Size(this.size.width, crossH))
            drawRect(finBlue, Offset(this.size.width * 0.28f, 0f), Size(crossW, this.size.height))
        }
        drawCircle(Color.White.copy(alpha = 0.18f), radius = r, style = Stroke(1.dp.toPx()))
    }
}
