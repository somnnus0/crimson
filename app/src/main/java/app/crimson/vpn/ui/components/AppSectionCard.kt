package app.crimson.vpn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.crimson.vpn.LocalCrimsonVisual

/**
 * Zero-Cost Optical Liquid Glass (iOS-style specular reflection + bottom refraction + bevel rim).
 * Uses drawWithCache so ALL shaders are allocated once on layout — 0 FPS idle, ZERO real-time blur overhead!
 */
@Composable
internal fun Modifier.mrttGlass(shape: Shape, selected: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val visual = LocalCrimsonVisual.current
    val glow = visual.glowFactor
    val style = visual.glassStyle

    if (style == "flat") {
        val bg = if (selected) colors.primaryContainer.copy(alpha = 0.65f) else colors.surfaceContainer
        val borderCol = if (selected) colors.primary.copy(alpha = 0.65f) else colors.outlineVariant.copy(alpha = 0.55f)
        return this
            .clip(shape)
            .background(bg, shape)
            .border(if (selected) 1.dp else 0.75.dp, borderCol, shape)
    }

    val isLiquid = style == "liquid"
    val primary = colors.primary
    val secondary = colors.secondary

    return this
        .clip(shape)
        .drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)

            // 1. Глубокая полупрозрачная основа стекла
            val baseBrush = if (selected) {
                Brush.verticalGradient(
                    listOf(
                        primary.copy(alpha = if (isLiquid) 0.24f else 0.18f),
                        Color(0xFF140D11).copy(alpha = if (isLiquid) 0.72f else 0.88f),
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isLiquid) 0.085f else 0.055f),
                        Color(0xFF0E0B0E).copy(alpha = if (isLiquid) 0.68f else 0.86f),
                    )
                )
            }

            // 2. Верхний оптический блик (specular highlight) — даёт эффект жидкого стекла
            val specularBrush = if (isLiquid) {
                Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.14f * (0.6f + 0.4f * glow)).coerceAtMost(0.24f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.26f, -h * 0.18f),
                    radius = w * 0.85f,
                )
            } else null

            // 3. Нижнее внутреннее преломление акцента (refraction tint)
            val refractionBrush = if (isLiquid && glow > 0.01f) {
                Brush.radialGradient(
                    colors = listOf(
                        (if (selected) secondary else primary).copy(alpha = (if (selected) 0.20f else 0.09f) * glow),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.78f, h * 1.18f),
                    radius = w * 0.78f,
                )
            } else null

            onDrawBehind {
                drawRect(baseBrush)
                specularBrush?.let { drawRect(it) }
                refractionBrush?.let { drawRect(it) }
            }
        }
        .border(
            width = if (selected) 1.1.dp else 0.85.dp,
            brush = Brush.verticalGradient(
                listOf(
                    if (selected) secondary.copy(alpha = (0.65f + 0.15f * glow).coerceAtMost(0.9f))
                    else Color.White.copy(alpha = if (isLiquid) 0.24f else 0.13f),
                    if (selected) primary.copy(alpha = 0.25f)
                    else primary.copy(alpha = if (isLiquid) (0.14f * glow).coerceAtMost(0.28f) else 0.07f),
                )
            ),
            shape = shape,
        )
}

@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(14.dp),
    border: BorderStroke? = null,
    color: Color? = null,
    shadowElevation: Dp? = null,
    tonalElevation: Dp? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = color == null && border == null
    Surface(
        shape = shape,
        color = if (glass) Color.Transparent else color ?: MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (glass) null else border,
        shadowElevation = shadowElevation ?: 0.dp,
        tonalElevation = tonalElevation ?: 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(if (glass) Modifier.mrttGlass(shape) else Modifier),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
