package app.crimson.vpn

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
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
 * Liquid Glass Power Button (3 customizable styles: "lens", "rings", "neon"):
 * - 0 FPS / 0% GPU both when idle AND when steadily connected!
 * - Lightweight rotating arc ONLY while connecting (disabled if reducedMotion = true).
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
    val visual = LocalCrimsonVisual.current
    val glow = visual.glowFactor
    val orbStyle = visual.orbStyle

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 1200f),
        label = "core_press",
    )

    val connectedBlend by animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 120 else 420, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "core_blend",
    )

    val glyphColor by animateColorAsState(
        targetValue = when {
            connected -> Color.White
            busy -> colors.secondary
            else -> Color(0xFFE6E4EA)
        },
        animationSpec = tween(320),
        label = "core_glyph",
    )

    val busyTransition = if (busy && !reducedMotion) rememberInfiniteTransition(label = "core_spin") else null
    val spinAngle = busyTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin_deg",
    )?.value ?: 0f
    val busyPulse = busyTransition?.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "busy_pulse",
    )?.value ?: 1f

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
            val r = size.minDimension * 0.41f

            // 1. Мягкое внешнее свечение с плавным переходом состояния
            if (glow > 0.01f) {
                val idleAlpha = 0.14f
                val connAlpha = 0.44f
                val mixedAlpha = idleAlpha + (connAlpha - idleAlpha) * connectedBlend
                val baseGlow = (if (busy) maxOf(mixedAlpha, 0.30f) else mixedAlpha) * glow
                val safeGlow = baseGlow.coerceAtMost(0.78f)
                val glowRadius = r * (1.48f + 0.12f * connectedBlend) * busyPulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = safeGlow),
                            colors.primary.copy(alpha = safeGlow * 0.32f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = Offset(cx, cy),
                )
            }

            when (orbStyle) {
                "neon" -> {
                    // Неоновый контур
                    drawCircle(color = Color(0xFF0A0B0E).copy(alpha = 0.88f), radius = r, center = Offset(cx, cy))
                    if (connected || glow > 0.5f) {
                        drawCircle(
                            color = colors.primary.copy(alpha = (if (connected) 0.35f else 0.14f) * glow),
                            radius = r,
                            center = Offset(cx, cy),
                            style = Stroke(width = 8.dp.toPx()),
                        )
                    }
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(colors.primary, colors.secondary, Color.White.copy(alpha = 0.72f), colors.primary),
                            center = Offset(cx, cy),
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (connected) 2.6.dp.toPx() else 1.8.dp.toPx()),
                    )
                }
                "rings" -> {
                    // Двойное кольцо (орбита HELIOS)
                    drawCircle(
                        color = if (connected) colors.primary.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.09f),
                        radius = r * 1.08f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = if (connected) {
                                listOf(colors.primary.copy(alpha = 0.36f), colors.primaryContainer.copy(alpha = 0.85f), Color(0xFF0A0B0E))
                            } else {
                                listOf(Color(0xFF1F2229), Color(0xFF121418), Color(0xFF0A0B0E))
                            },
                            center = Offset(cx, cy - r * 0.25f),
                            radius = r * 1.3f,
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                    )
                    drawCircle(
                        brush = Brush.verticalGradient(
                            listOf(
                                if (connected) colors.secondary else Color.White.copy(alpha = 0.32f),
                                colors.primary.copy(alpha = if (connected) 0.72f else 0.24f),
                            ),
                            startY = cy - r,
                            endY = cy + r,
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (connected) 2.2.dp.toPx() else 1.4.dp.toPx()),
                    )
                }
                else -> {
                    // "lens" (по умолчанию): Оптическая дымчатая линза Liquid Glass
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = if (connected) {
                                listOf(
                                    colors.primary.copy(alpha = 0.34f),
                                    colors.primaryContainer.copy(alpha = 0.84f),
                                    Color(0xFF0C0E12).copy(alpha = 0.94f),
                                )
                            } else {
                                listOf(
                                    Color(0xFF21242B).copy(alpha = 0.62f),
                                    Color(0xFF13151A).copy(alpha = 0.84f),
                                    Color(0xFF0A0B0E).copy(alpha = 0.94f),
                                )
                            },
                            center = Offset(cx, cy + r * 0.15f),
                            radius = r * 1.18f,
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                    )
                    // Верхний стеклянный блик линзы
                    val circleClip = Path().apply {
                        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
                    }
                    clipPath(circleClip) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                                center = Offset(cx - r * 0.18f, cy - r * 0.72f),
                                radius = r * 0.95f,
                            ),
                            radius = r * 0.95f,
                            center = Offset(cx - r * 0.18f, cy - r * 0.72f),
                        )
                    }
                    // Стеклянный кант с ярким верхним отблеском
                    drawCircle(
                        brush = Brush.verticalGradient(
                            colors = if (connected) {
                                listOf(Color.White.copy(alpha = 0.68f), colors.secondary.copy(alpha = 0.85f), colors.primary.copy(alpha = 0.42f))
                            } else {
                                listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.08f), colors.primary.copy(alpha = 0.22f))
                            },
                            startY = cy - r,
                            endY = cy + r,
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (connected) 2.dp.toPx() else 1.5.dp.toPx()),
                    )
                }
            }

            // Вращающаяся дуга ТОЛЬКО во время подключения
            if (busy && !reducedMotion) {
                val arcR = r * 1.08f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, colors.secondary, colors.primary, Color.Transparent),
                        center = Offset(cx, cy),
                    ),
                    startAngle = spinAngle,
                    sweepAngle = 215f,
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Чистый знак питания в центре
            val gR = r * 0.30f
            val strokeW = (r * 0.068f).coerceAtLeast(3.2.dp.toPx())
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
                start = Offset(cx, cy - gR * 1.26f),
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
            brush = Brush.verticalGradient(listOf(primary.copy(alpha = 0.28f), Color.Transparent)),
        )
        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(listOf(primary.copy(alpha = 0.7f), secondary)),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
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
        val cx = w * 0.50f
        val cy = h * 0.50f
        val outerR = w * 0.42f
        val innerR = w * 0.24f

        // Obsidian eclipse base
        drawCircle(color = Color(0xFF111318), radius = outerR, center = Offset(cx, cy))
        // Subtle solar corona halo
        drawCircle(
            brush = Brush.radialGradient(
                listOf(secondary.copy(alpha = 0.26f), primary.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(cx, cy),
                radius = outerR * 1.15f,
            ),
            radius = outerR,
            center = Offset(cx, cy),
        )
        // Precision outer ring
        drawCircle(
            brush = Brush.linearGradient(
                listOf(secondary, primary.copy(alpha = 0.55f), secondary.copy(alpha = 0.85f)),
                start = Offset(cx - outerR, cy - outerR),
                end = Offset(cx + outerR, cy + outerR),
            ),
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.072f),
        )
        // Cardinal solar rays (4 crisp micro ticks)
        val tickStroke = w * 0.062f
        val tIn = outerR * 0.78f
        val tOut = outerR * 1.08f
        drawLine(secondary, Offset(cx, cy - tOut), Offset(cx, cy - tIn), strokeWidth = tickStroke, cap = StrokeCap.Round)
        drawLine(primary, Offset(cx, cy + tIn), Offset(cx, cy + tOut), strokeWidth = tickStroke, cap = StrokeCap.Round)
        drawLine(primary, Offset(cx - tOut, cy), Offset(cx - tIn, cy), strokeWidth = tickStroke, cap = StrokeCap.Round)
        drawLine(secondary, Offset(cx + tIn, cy), Offset(cx + tOut, cy), strokeWidth = tickStroke, cap = StrokeCap.Round)
        // Central eclipsed sun core (crescent highlight + dark disc)
        drawCircle(
            brush = Brush.verticalGradient(listOf(secondary, primary)),
            radius = innerR,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = Color(0xFF0E1015),
            radius = innerR * 0.72f,
            center = Offset(cx - innerR * 0.22f, cy + innerR * 0.18f),
        )
    }
}

@Composable
internal fun CountryFlagBadge(countryCode: String, size: Dp = 28.dp) {
    val cc = countryCode.uppercase()
    if (cc == "FI") {
        FinlandFlagBadge(size)
        return
    }
    if (cc in setOf("US", "DE", "NL", "EE", "PL", "SE")) {
        Canvas(modifier = Modifier.size(size)) {
            val circle = Path().apply { addOval(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height)) }
            clipPath(circle) {
                when (cc) {
                    "US" -> {
                        val w = this.size.width
                        val h = this.size.height
                        drawRect(Color(0xFFB22234))
                        for (stripe in 1..5 step 2) {
                            drawRect(Color.White, Offset(0f, h * stripe / 10f), Size(w, h / 10f))
                        }
                        drawRect(Color.White, Offset(0f, h * 7 / 10f), Size(w, h / 10f))
                        drawRect(Color.White, Offset(0f, h * 9 / 10f), Size(w, h / 10f))
                        drawRect(Color(0xFF3C3B6E), Offset(0f, 0f), Size(w * 0.50f, h * 0.54f))
                        val starR = w * 0.036f
                        for (ry in 0..2) {
                            for (rx in 0..2) {
                                val sx = w * (0.12f + rx * 0.125f + (if (ry == 1) 0.05f else 0f))
                                val sy = h * (0.12f + ry * 0.135f)
                                drawCircle(Color.White, starR, Offset(sx, sy))
                            }
                        }
                    }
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
            drawCircle(Color.White.copy(alpha = 0.18f), radius = this.size.minDimension / 2f, style = Stroke(1.dp.toPx()))
        }
        return
    }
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
        drawCircle(Color.White.copy(alpha = 0.20f), radius = r, style = Stroke(1.dp.toPx()))
    }
}
