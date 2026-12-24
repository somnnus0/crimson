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
 * Дорогое дымчатое жидкое стекло (Smoked Obsidian Liquid Glass):
 * - Глубокая тёмная тонировка без дешёвой молочной плёнки.
 * - Ювелирная обводка 0.75dp с деликатным верхним отблеском.
 * - Кэшируется в drawWithCache: 0 FPS в простое, ZERO blur lag!
 */
@Composable
internal fun Modifier.mrttGlass(shape: Shape, selected: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val visual = LocalCrimsonVisual.current
    val glow = visual.glowFactor
    val style = visual.glassStyle
    val amoled = visual.amoledBlack

    if (style == "flat") {
        val bg = if (selected) colors.surfaceContainerHigh else colors.surfaceContainer
        val borderCol = if (selected) colors.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f)
        return this
            .clip(shape)
            .background(bg, shape)
            .border(if (selected) 0.9.dp else 0.7.dp, borderCol, shape)
    }

    val isLiquid = style == "liquid"
    val primary = colors.primary
    val topDark = if (amoled) Color(0xFF0A0A0D) else Color(0xFF15151A)
    val botDark = if (amoled) Color(0xFF040406) else Color(0xFF0D0D11)

    return this
        .clip(shape)
        .drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)

            // 1. Глубокая дымчатая база (никакой белёсой мути!)
            val baseBrush = if (selected) {
                Brush.verticalGradient(
                    listOf(
                        primary.copy(alpha = if (isLiquid) 0.14f else 0.11f),
                        botDark.copy(alpha = if (isLiquid) 0.88f else 0.94f),
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        topDark.copy(alpha = if (isLiquid) 0.84f else 0.93f),
                        botDark.copy(alpha = if (isLiquid) 0.90f else 0.96f),
                    )
                )
            }

            // 2. Очень деликатный шёлковый блик вдоль верхней кромки (как у тонированного стекла)
            val sheenBrush = if (isLiquid) {
                Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (selected) 0.065f else 0.048f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.25f, -h * 0.25f),
                    radius = w * 0.75f,
                )
            } else null

            // 3. Еле заметное нижнее преломление акцента (только если включено свечение)
            val tintBrush = if (isLiquid && glow > 0.05f) {
                Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = (if (selected) 0.12f else 0.045f) * glow),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.80f, h * 1.15f),
                    radius = w * 0.65f,
                )
            } else null

            onDrawBehind {
                drawRect(baseBrush)
                sheenBrush?.let { drawRect(it) }
                tintBrush?.let { drawRect(it) }
            }
        }
        .border(
            width = if (selected) 0.9.dp else 0.75.dp,
            brush = Brush.verticalGradient(
                listOf(
                    if (selected) primary.copy(alpha = 0.58f) else Color.White.copy(alpha = if (isLiquid) 0.12f else 0.08f),
                    if (selected) primary.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.025f),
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
    shape: Shape = RoundedCornerShape(22.dp),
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
