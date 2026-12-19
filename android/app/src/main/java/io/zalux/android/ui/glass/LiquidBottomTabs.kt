package io.zalux.android.ui.glass

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule

/**
 * Clean, single-pass LiquidBottomTabs with genuine Kyant0 backdrop refraction behind
 * the dock, smooth GPU-accelerated pill sliding, and zero wobble or tap interception.
 */
@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    height: Dp = 58.dp,
    glassEnabled: Boolean = true,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable RowScope.() -> Unit,
) {
    val count = tabsCount.coerceAtLeast(1)
    val idx = selectedTabIndex().coerceIn(0, count - 1)
    val liveGlass = canUseLiveGlass(glassEnabled)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current

    val containerColor = if (isDarkTheme) {
        Color(0xFF101829).copy(alpha = if (liveGlass) 0.36f else 0.90f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = if (liveGlass) 0.46f else 0.94f)
    }
    val pillFill = if (isDarkTheme) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color(0xFF0068FF).copy(alpha = 0.12f)
    }
    val pillBorder = if (isDarkTheme) {
        Color.White.copy(alpha = 0.30f)
    } else {
        Color.White.copy(alpha = 0.85f)
    }

    val pillPos = remember { Animatable(idx.toFloat()) }
    LaunchedEffect(idx) {
        pillPos.animateTo(
            targetValue = idx.toFloat(),
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        )
    }

    var dragAccum by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .then(
                if (liveGlass) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        highlight = { Highlight.Default.copy(alpha = 0.82f) },
                        shadow = {
                            Shadow(
                                radius = 16.dp,
                                color = Color.Black.copy(alpha = if (isDarkTheme) 0.42f else 0.16f),
                            )
                        },
                        effects = {
                            vibrancy()
                            blur(10.dp.toPx())
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                lens(14.dp.toPx(), 22.dp.toPx(), chromaticAberration = true)
                            }
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                } else {
                    Modifier
                        .clip(Capsule())
                        .background(containerColor)
                        .border(
                            0.75.dp,
                            Color.White.copy(alpha = if (isDarkTheme) 0.16f else 0.72f),
                            Capsule(),
                        )
                }
            )
            .pointerInput(count, idx) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onDragEnd = {
                        val threshold = size.width / (count * 2.2f)
                        if (dragAccum > threshold && idx < count - 1) {
                            onTabSelected(idx + 1)
                        } else if (dragAccum < -threshold && idx > 0) {
                            onTabSelected(idx - 1)
                        }
                        dragAccum = 0f
                    },
                    onDragCancel = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragAccum += if (isRtl) -dragAmount else dragAmount
                    },
                )
            }
            .height(height)
            .fillMaxWidth()
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val innerWidthPx = with(density) { (maxWidth - 0.dp).toPx() }.coerceAtLeast(1f)
        val tabWidthDp = maxWidth / count
        val tabWidthPx = innerWidthPx / count

        // Smooth active kyant0-style pill indicator behind tabs
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val x = (pillPos.value * tabWidthPx).coerceIn(0f, (count - 1) * tabWidthPx)
                    translationX = if (isRtl) -x else x
                }
                .size(tabWidthDp, height - 8.dp)
                .clip(Capsule())
                .background(pillFill)
                .border(0.85.dp, pillBorder, Capsule()),
        )

        // Single clean tab row
        CompositionLocalProvider(LocalLiquidBottomTabScale provides { 1f }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height - 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
