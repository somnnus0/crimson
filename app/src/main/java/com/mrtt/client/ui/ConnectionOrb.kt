package com.mrtt.client

import android.animation.ValueAnimator
import android.graphics.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import kotlin.math.*

@Composable
internal fun ConnectionOrb(connected: Boolean, busy: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) .93f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = .65f, stiffness = 1500f),
        label = "orb press",
    )
    var focused by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    val motion = remember { OrbMotion() }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            motion.lastFrame = 0L
            while (isActive && ValueAnimator.areAnimatorsEnabled()) frame = withFrameMillis { it }
        }
    }
    Box(
        modifier
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .drawWithCache {
                val artwork = OrbArtwork(
                    x = size.width / 2f,
                    y = size.height / 2f,
                    radius = (size.minDimension * .28f).coerceAtLeast(1f),
                    dp = 1.dp.toPx(),
                    day = colors.background.luminance() > .5f,
                    ink = colors.primary.toArgb(),
                    highlight = colors.secondary.toArgb(),
                    muted = colors.onSurfaceVariant.toArgb(),
                )
                onDrawBehind {
                    artwork.draw(drawContext.canvas.nativeCanvas, motion, frame, connected, busy, focused)
                }
            }
    )
}

private class OrbMotion {
    var lastFrame = 0L
    var wave = 0f
    var spin = 0f
    var lit = 0f
    var angle = 0f
    var phase = 0f

    fun advance(now: Long, connected: Boolean, busy: Boolean, animated: Boolean) {
        val targetWave = if (connected) 1f else if (busy) .65f else .28f
        val targetSpin = if (busy) 1f else 0f
        val targetLight = if (connected || busy) 1f else 0f
        if (!animated) {
            wave = targetWave; spin = targetSpin; lit = targetLight
            return
        }
        val dt = if (lastFrame == 0L) 8f else (now - lastFrame).coerceIn(0, 100).toFloat()
        lastFrame = now
        fun ease(value: Float, target: Float, ms: Float): Float {
            val next = value + (target - value) * (1f - exp(-dt / ms))
            return if (abs(next - target) < .004f) target else next
        }
        wave = ease(wave, targetWave, 320f)
        spin = ease(spin, targetSpin, 240f)
        lit = ease(lit, targetLight, 260f)
        angle = (angle + dt * (.14f + .26f * spin)) % 360f
        phase = (phase + dt * (.00038f + .0011f * spin)) % (2f * PI.toFloat())
    }
}

private class OrbArtwork(
    private val x: Float,
    private val y: Float,
    private val radius: Float,
    private val dp: Float,
    private val day: Boolean,
    private val ink: Int,
    private val highlight: Int,
    private val muted: Int,
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Path()
    private val box = RectF()
    private val tile = Shader.TileMode.CLAMP
    private val angle = Math.toRadians(241.0).toFloat()
    private val glow = RadialGradient(x, y, radius * 1.65f, alpha(ink, 110), Color.TRANSPARENT, tile)
    private val bodyIdle = ComposeShader(
        RadialGradient(
            x, y + radius * .55f, radius * 1.45f,
            alpha(if (day) Color.WHITE else Color.rgb(34, 24, 27), 235),
            alpha(if (day) Color.rgb(235, 228, 230) else Color.rgb(16, 13, 15), 220),
            tile,
        ),
        RadialGradient(
            x + radius * .65f * cos(angle), y + radius * .65f * sin(angle), radius * .85f,
            alpha(ink, if (day) 38 else 42), Color.TRANSPARENT, tile,
        ),
        PorterDuff.Mode.SRC_OVER,
    )
    private val bodyActive = ComposeShader(
        RadialGradient(
            x, y + radius * .5f, radius * 1.45f,
            alpha(ink, if (day) 75 else 115),
            alpha(if (day) Color.rgb(255, 226, 228) else Color.rgb(28, 8, 11), 235),
            tile,
        ),
        RadialGradient(
            x + radius * .6f * cos(angle), y + radius * .6f * sin(angle), radius * .85f,
            alpha(highlight, if (day) 115 else 155), Color.TRANSPARENT, tile,
        ),
        PorterDuff.Mode.SRC_OVER,
    )
    private val rimIdle = LinearGradient(
        0f, y - radius, 0f, y + radius,
        alpha(if (day) Color.BLACK else Color.WHITE, if (day) 38 else 75),
        alpha(ink, 70),
        tile,
    )
    private val rimActive = LinearGradient(
        0f, y - radius, 0f, y + radius,
        alpha(highlight, 245),
        alpha(ink, 165),
        tile,
    )
    private val runner = SweepGradient(
        x, y,
        intArrayOf(Color.TRANSPARENT, highlight, ink, Color.TRANSPARENT),
        floatArrayOf(0f, .48f, .62f, .64f),
    )
    private val theta = FloatArray(144) { it * (2 * PI / 144).toFloat() }
    private val xs = FloatArray(theta.size) { cos(theta[it]) }
    private val ys = FloatArray(theta.size) { sin(theta[it]) }
    private val waveSin = FloatArray(theta.size) { sin(8 * theta[it]) }
    private val waveCos = FloatArray(theta.size) { cos(8 * theta[it]) }
    private val curveSin = FloatArray(theta.size) { sin(3 * theta[it]) }
    private val curveCos = FloatArray(theta.size) { cos(3 * theta[it]) }

    fun draw(canvas: Canvas, state: OrbMotion, now: Long, connected: Boolean, busy: Boolean, focused: Boolean) {
        val animated = now != 0L && ValueAnimator.areAnimatorsEnabled()
        state.advance(now, connected, busy, animated)
        val wave = state.wave
        val spin = state.spin
        val lit = state.lit

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * dp
        if (lit > .01f && animated) repeat(3) { index ->
            val travel = ((now % 3200) / 3200f + index / 3f) % 1f
            paint.color = alpha(ink, ((1f - travel).pow(2) * 110f * wave).toInt())
            canvas.drawCircle(x, y, radius * (1.06f + .56f * travel), paint)
        }

        paint.style = Paint.Style.FILL
        if (lit > .01f) {
            paint.shader = glow
            paint.alpha = (255f * lit).toInt()
            canvas.drawCircle(x, y, radius * 1.65f, paint)
        }

        edge.rewind()
        val s8 = sin(state.phase * 8); val c8 = cos(state.phase * 8)
        val s3 = sin(state.phase * 3); val c3 = cos(state.phase * 3)
        for (i in theta.indices) {
            val swell = 1f + wave * (.055f * (waveSin[i] * c8 + waveCos[i] * s8) + .018f * (curveSin[i] * c3 - curveCos[i] * s3))
            val px = x + radius * swell * xs[i]
            val py = y + radius * swell * ys[i]
            if (i == 0) edge.moveTo(px, py) else edge.lineTo(px, py)
        }
        edge.close()

        paint.shader = bodyIdle
        paint.alpha = 255
        canvas.drawPath(edge, paint)

        if (lit > .01f) {
            paint.shader = bodyActive
            paint.alpha = (255f * lit).toInt()
            canvas.drawPath(edge, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.shader = if (lit > .35f) rimActive else rimIdle
        paint.alpha = 255
        paint.strokeWidth = (1.3f + .6f * lit) * dp
        canvas.drawPath(edge, paint)

        if (focused) {
            paint.shader = null; paint.color = highlight; paint.strokeWidth = 2f * dp
            canvas.drawCircle(x, y, radius * 1.2f, paint)
        }
        if (spin > .01f) {
            canvas.save()
            canvas.rotate(state.angle * 2f, x, y)
            paint.shader = runner; paint.alpha = (255f * spin).toInt()
            paint.strokeWidth = 3.2f * dp; paint.strokeCap = Paint.Cap.ROUND
            val ring = radius * 1.15f
            box.set(x - ring, y - ring, x + ring, y + ring)
            canvas.drawArc(box, 0f, 225f, false, paint)
            canvas.restore()
        }

        paint.shader = null
        val glyphColor = ColorUtils.blendARGB(muted, if (day) ink else Color.WHITE, lit)
        paint.color = glyphColor
        paint.strokeWidth = radius * .06f
        paint.strokeCap = Paint.Cap.ROUND
        val glyph = radius * .33f
        box.set(x - glyph, y - glyph, x + glyph, y + glyph)
        canvas.drawArc(box, -55f, 290f, false, paint)
        canvas.drawLine(x, y - glyph * 1.3f, x, y - glyph * .15f, paint)
    }

    private fun alpha(color: Int, value: Int) = ColorUtils.setAlphaComponent(color, value.coerceIn(0, 255))
}
