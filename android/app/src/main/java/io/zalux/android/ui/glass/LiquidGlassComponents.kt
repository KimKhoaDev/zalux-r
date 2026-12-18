package io.zalux.android.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.ui.theme.LocalZaluxColors
import kotlin.math.roundToInt

/**
 * Full-screen ambient background recorded into a [LayerBackdrop] so all
 * Liquid Glass cards, top bars, bubbles, and bottom pill docks refract it live.
 */
@Composable
fun AmbientGlassContainer(
    glassEnabled: Boolean,
    content: @Composable BoxScope.(backdrop: Backdrop) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val backdrop = rememberLayerBackdrop()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (glassEnabled) Modifier.layerBackdrop(backdrop) else Modifier)
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            colors = listOf(colors.bgTop, colors.bgBottom)
                        )
                    )
                    if (!colors.isPureOled) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.orbPrimary.copy(alpha = if (colors.isDark) 0.42f else 0.35f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.18f, size.height * 0.14f),
                                radius = size.maxDimension * 0.52f,
                            ),
                            center = Offset(size.width * 0.18f, size.height * 0.14f),
                            radius = size.maxDimension * 0.52f,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.orbSecondary.copy(alpha = if (colors.isDark) 0.30f else 0.28f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.85f, size.height * 0.72f),
                                radius = size.maxDimension * 0.48f,
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.72f),
                            radius = size.maxDimension * 0.48f,
                        )
                    }
                }
        )
        content(backdrop)
    }
}

@Composable
fun LiquidGlassSurface(
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(22f.dp),
    surfaceColor: Color = LocalZaluxColors.current.glassSurface,
    borderColor: Color = LocalZaluxColors.current.glassBorder,
    blurRadius: Dp = 14.dp,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    if (glassEnabled) {
        Box(
            modifier = modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(blurRadius.toPx())
                    lens(refractionHeight.toPx(), refractionAmount.toPx())
                },
                highlight = { Highlight.Default.copy(alpha = 0.75f) },
                shadow = { Shadow.Default.copy(alpha = 0.35f) },
                onDrawSurface = {
                    drawRect(surfaceColor)
                },
            ),
            content = content,
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(surfaceColor)
                .border(0.8.dp, borderColor, shape),
            content = content,
        )
    }
}

@Composable
fun LiquidGlassPillButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalZaluxColors.current.accent,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val alpha = if (enabled) 1f else 0.45f
    val pillShape = Capsule()
    val interaction = remember { MutableInteractionSource() }

    val glassMod = if (glassEnabled) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { pillShape },
            effects = {
                vibrancy()
                blur(8f.dp.toPx())
                lens(8f.dp.toPx(), 18f.dp.toPx())
            },
            highlight = { Highlight.Default.copy(alpha = 0.85f) },
            onDrawSurface = {
                drawRect(tint.copy(alpha = 0.78f * alpha))
            },
        )
    } else {
        Modifier
            .clip(pillShape)
            .background(tint.copy(alpha = 0.9f * alpha))
            .border(0.8.dp, Color.White.copy(alpha = 0.25f), pillShape)
    }

    Row(
        modifier = modifier
            .then(glassMod)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun LiquidGlassBottomTabs(
    selectedIndex: Int,
    tabsCount: Int,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalZaluxColors.current
    val pillShape = Capsule()
    val slideOffset = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex) {
        slideOffset.animateTo(
            targetValue = selectedIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        )
    }

    LiquidGlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = pillShape,
        surfaceColor = colors.glassElevated,
        blurRadius = 18.dp,
        refractionHeight = 14.dp,
        refractionAmount = 28.dp,
        modifier = modifier.height(58.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val tabWidth = maxWidth / tabsCount.coerceAtLeast(1)
            val indicatorX = with(androidx.compose.ui.platform.LocalDensity.current) {
                (slideOffset.value * tabWidth.toPx()).roundToInt()
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorX, 0) }
                    .width(tabWidth)
                    .height(50.dp)
                    .clip(pillShape)
                    .background(colors.accent.copy(alpha = if (colors.isDark) 0.28f else 0.16f))
                    .border(
                        width = 0.8.dp,
                        color = colors.accent.copy(alpha = 0.45f),
                        shape = pillShape,
                    )
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
