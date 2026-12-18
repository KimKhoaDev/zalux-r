package io.zalux.android.ui.glass

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorFilter
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Authentic Kyant0 LiquidBottomTabs with combined backdrop refraction, damped drag pill,
 * chromatic aberration on drag/scale, and interactive specular highlight.
 */
@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    height: Dp = 62.dp,
    glassEnabled: Boolean = true,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable RowScope.() -> Unit,
) {
    val liveGlass = canUseLiveGlass(glassEnabled)
    val accentColor = if (isDarkTheme) Color(0xFF1A8CFF) else Color(0xFF0068FF)
    val containerColor =
        if (isDarkTheme) Color(0xFF1B2332).copy(alpha = 0.56f)
        else Color(0xFFFAFAFA).copy(alpha = 0.58f)

    if (!liveGlass) {
        // Lightweight high-FPS fallback for Android 7–11 or when user toggles glass off
        BoxWithConstraints(
            modifier = modifier
                .clip(Capsule())
                .background(containerColor)
                .border(0.75.dp, Color.White.copy(alpha = if (isDarkTheme) 0.16f else 0.72f), Capsule())
                .height(height)
                .fillMaxWidth()
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val tabWidth = maxWidth / tabsCount.coerceAtLeast(1)
            val idx = selectedTabIndex().coerceIn(0, (tabsCount - 1).coerceAtLeast(0))
            val pillOffset = remember { Animatable(idx.toFloat()) }
            LaunchedEffect(idx) {
                pillOffset.animateTo(idx.toFloat(), spring(0.78f, 480f))
            }
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = (tabWidth * pillOffset.value).toPx()
                    }
                    .size(tabWidth, height - 8.dp)
                    .clip(Capsule())
                    .background(
                        if (isDarkTheme) Color.White.copy(alpha = 0.12f)
                        else Color.Black.copy(alpha = 0.08f)
                    )
            )
            Row(modifier = Modifier.fillMaxWidth().height(height - 8.dp)) {
                CompositionLocalProvider(LocalLiquidBottomTabScale provides { 1f }) {
                    content()
                }
            }
        }
        return
    }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val scaleFactor = remember { { 1f } }

    val layerBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount.coerceAtLeast(1)
        }
        val offsetAnimation = remember { Animatable(0f) }
        val coroutineScope = rememberCoroutineScope()

        var currentIndex by remember {
            mutableIntStateOf(selectedTabIndex().coerceIn(0, (tabsCount - 1).coerceAtLeast(0)))
        }
        val dampedDragAnimation = remember(coroutineScope, tabsCount, tabWidth) {
            DampedDragAnimation(
                animationScope = coroutineScope,
                initialValue = currentIndex.toFloat(),
                valueRange = 0f..(tabsCount - 1).coerceAtLeast(1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 76f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    coroutineScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 400f, 0.5f))
                    }
                    onTabSelected(targetIndex)
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth.coerceAtLeast(1f) * if (isRtl) -1f else 1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    coroutineScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        LaunchedEffect(selectedTabIndex()) {
            val externalIndex = selectedTabIndex().coerceIn(0, (tabsCount - 1).coerceAtLeast(0))
            if (externalIndex != currentIndex) {
                currentIndex = externalIndex
                dampedDragAnimation.animateToValue(externalIndex.toFloat())
            }
        }

        val interactiveHighlight = remember(coroutineScope, dampedDragAnimation, tabWidth) {
            InteractiveHighlight(
                animationScope = coroutineScope,
                position = { size, offset ->
                    Offset(
                        (dampedDragAnimation.value + 0.5f) * tabWidth + offset.x * 0.1f,
                        size.height / 2f,
                    )
                },
            )
        }

        Row(
            modifier = Modifier
                .graphicsLayer {
                    val offset = offsetAnimation.value
                    val maxOverscroll = 6f.dp.toPx()
                    translationX =
                        if (abs(offset) < 1f) 0f
                        else sign(offset) * maxOverscroll * (1f - 1f / (1f + abs(offset) / 60f))
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(10f.dp.toPx())
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(20f.dp.toPx(), 20f.dp.toPx())
                        }
                    },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 2f.dp.toPx() / size.width.coerceAtLeast(1f), progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(interactiveHighlight.drawHighlightModifier)
                .height(height)
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = {
                CompositionLocalProvider(LocalLiquidBottomTabScale provides scaleFactor) {
                    content()
                }
            },
        )

        // Bright active layer recorded into layerBackdrop so the floating lens magnifies active tint
        CompositionLocalProvider(LocalLiquidBottomTabScale provides { 1.1f }) {
            Row(
                modifier = Modifier
                    .alpha(0f)
                    .layerBackdrop(layerBackdrop)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        effects = {
                            val matrix = ColorMatrix().apply { setToSaturation(2f) }
                            colorFilter(ColorFilter.colorMatrix(matrix))
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .height(height - 8.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // Translucent frosted lens pill sliding above the bar
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    val translation =
                        (dampedDragAnimation.value * tabWidth)
                            .fastCoerceIn(0f, (tabsCount - 1).coerceAtLeast(0) * tabWidth)
                    translationX = if (isRtl) -translation else translation
                }
                .then(interactiveHighlight.modifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, layerBackdrop),
                    shape = { Capsule() },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8.dp * progress,
                            alpha = progress,
                        )
                    },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                10f.dp.toPx() * progress,
                                14f.dp.toPx() * progress,
                                chromaticAberration = true,
                            )
                        }
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 5000f
                        scaleX /= 1f - (velocity * 0.65f).fastCoerceIn(-0.18f, 0.18f)
                        scaleY *= 1f - (velocity * 0.45f).fastCoerceIn(-0.14f, 0.14f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isDarkTheme) Color.White.copy(0.11f)
                            else Color.Black.copy(0.08f),
                            alpha = 1f - progress * 0.7f,
                        )
                        drawRect(accentColor.copy(alpha = 0.08f * (1f - progress)))
                    },
                )
                .size(with(density) { tabWidth.toDp() }, height - 8.dp),
        )
    }
}
