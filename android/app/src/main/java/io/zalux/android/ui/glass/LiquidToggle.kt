package io.zalux.android.ui.glass

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Kyant0 LiquidToggle: draggable refractive switch with chromatic dispersion thumb.
 */
@Composable
fun LiquidToggle(
    selected: () -> Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    glassEnabled: Boolean = true,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
) {
    val accentColor = if (isDarkTheme) Color(0xFF34C759) else Color(0xFF34C759)
    val trackOffColor = if (isDarkTheme) Color(0xFF5A5A60).copy(0.6f) else Color(0xFF787880).copy(0.32f)
    val isSelected = selected()

    if (!canUseLiveGlass(glassEnabled)) {
        val trackColor by animateColorAsState(if (isSelected) accentColor else trackOffColor, label = "track")
        val thumbOffset = remember { Animatable(if (isSelected) 1f else 0f) }
        LaunchedEffect(isSelected) {
            thumbOffset.animateTo(if (isSelected) 1f else 0f, spring(0.75f, 520f))
        }
        Box(
            modifier = modifier
                .clip(Capsule())
                .background(trackColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Switch,
                    onClick = { onSelect(!isSelected) },
                )
                .size(56.dp, 28.dp)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset((thumbOffset.value * 28.dp.toPx()).roundToInt(), 0) }
                    .size(22.dp)
                    .clip(Capsule())
                    .background(Color.White)
            )
        }
        return
    }

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 24f.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }

    val dampedDragAnimation = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = if (isSelected) 1f else 0f,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.45f,
            onDragStarted = { didDrag = false },
            onDragStopped = {
                if (didDrag) {
                    val target = targetValue >= 0.5f
                    onSelect(target)
                    animateToValue(if (target) 1f else 0f)
                } else {
                    val next = !selected()
                    onSelect(next)
                    animateToValue(if (next) 1f else 0f)
                }
            },
            onDrag = { _, dragAmount ->
                didDrag = true
                updateValue((targetValue + dragAmount.x / dragWidth * if (isLtr) 1f else -1f).fastCoerceIn(0f, 1f))
            },
        )
    }

    LaunchedEffect(isSelected) {
        if (isSelected != (dampedDragAnimation.targetValue >= 0.5f)) {
            dampedDragAnimation.animateToValue(if (isSelected) 1f else 0f)
        }
    }

    val trackBackdrop = rememberLayerBackdrop()

    Box(
        modifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .layerBackdrop(trackBackdrop)
                .clip(Capsule())
                .drawBehind {
                    val fraction = dampedDragAnimation.value
                    drawRect(androidx.compose.ui.graphics.lerp(trackOffColor, accentColor, fraction))
                }
                .size(56.dp, 28.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Switch,
                    onClick = { onSelect(!isSelected) },
                ),
        )

        Box(
            Modifier
                .graphicsLayer {
                    val fraction = dampedDragAnimation.value
                    val padding = 2f.dp.toPx()
                    translationX =
                        if (isLtr) lerp(padding, padding + dragWidth, fraction)
                        else lerp(-padding, -(padding + dragWidth), fraction)
                }
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, trackBackdrop),
                    shape = { Capsule() },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress,
                        )
                    },
                    shadow = { Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.08f)) },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(radius = 4.dp * progress, alpha = progress)
                    },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        blur(6f.dp.toPx() * (1f - progress))
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                6f.dp.toPx() * progress,
                                8f.dp.toPx() * progress,
                                chromaticAberration = true,
                            )
                        }
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress * 0.85f))
                    },
                )
                .size(32.dp, 24.dp),
        )
    }
}
