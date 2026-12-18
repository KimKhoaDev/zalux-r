package io.zalux.android.ui.glass

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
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

/**
 * Hardware capability + user preference check for Kyant0 live backdrop shaders.
 * Blur requires Android 12+ (API 31); Lens dispersion requires Android 13+ (API 33).
 */
fun canUseLiveGlass(userEnabled: Boolean): Boolean =
    userEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Ambient gradient + orb background.
 * Screens place scrollable content + this background inside `.layerBackdrop(contentBackdrop)` so
 * ONLY floating chrome overlays refract live scrolling pixels — keeping LazyColumn at 60/120fps.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
) {
    val colors = LocalZaluxColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.verticalGradient(colors = listOf(colors.bgTop, colors.bgBottom)))
                if (!colors.isPureOled) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.orbPrimary.copy(alpha = if (colors.isDark) 0.44f else 0.34f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.16f, size.height * 0.14f),
                            radius = size.maxDimension * 0.54f,
                        ),
                        center = Offset(size.width * 0.16f, size.height * 0.14f),
                        radius = size.maxDimension * 0.54f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.orbSecondary.copy(alpha = if (colors.isDark) 0.32f else 0.28f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.86f, size.height * 0.72f),
                            radius = size.maxDimension * 0.50f,
                        ),
                        center = Offset(size.width * 0.86f, size.height * 0.72f),
                        radius = size.maxDimension * 0.50f,
                    )
                }
            }
    )
}

/**
 * Root container recording its entire [scrollableContent] layer into a single [Backdrop]
 * so [floatingOverlay] elements (TopBar, LiquidBottomTabs, Composer, Dialogs) genuinely refract
 * scrolling conversations and photos underneath.
 */
@Composable
fun LiquidGlassStage(
    glassEnabled: Boolean,
    scrollableContent: @Composable BoxScope.() -> Unit,
    floatingOverlay: @Composable BoxScope.(backdrop: Backdrop) -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val liveGlass = canUseLiveGlass(glassEnabled)
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (liveGlass) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            AmbientGlassBackground()
            scrollableContent()
        }
        floatingOverlay(backdrop)
    }
}

/**
 * Floating chrome surface (Top Bar, Composer, Modals) with authentic Kyant0 refraction & blur.
 * Never use inside scrolling LazyColumn items — use [FastCard] for list rows and bubbles.
 */
@Composable
fun FloatingGlassSurface(
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(22.dp),
    blurRadius: Dp = 14.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 20.dp,
    tintColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalZaluxColors.current
    val surfaceColor = tintColor ?: if (colors.isDark) {
        Color(0xFF141D30).copy(alpha = 0.60f)
    } else {
        Color(0xFFFAFBFD).copy(alpha = 0.72f)
    }

    if (canUseLiveGlass(glassEnabled)) {
        Box(
            modifier = modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    highlight = { Highlight.Default.copy(alpha = 0.55f) },
                    shadow = {
                        Shadow(
                            radius = 12.dp,
                            color = Color.Black.copy(alpha = if (colors.isDark) 0.34f else 0.12f),
                        )
                    },
                    effects = {
                        vibrancy()
                        blur(blurRadius.toPx())
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(refractionHeight.toPx(), refractionAmount.toPx())
                        }
                    },
                    onDrawSurface = { drawRect(surfaceColor) },
                ),
            content = content,
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(if (colors.isDark) colors.glassElevated else Color.White.copy(alpha = 0.92f))
                .border(0.75.dp, colors.glassBorder, shape),
            content = content,
        )
    }
}

/**
 * Zero-shader fast card for scrolling rows, message bubbles, contact cards, and watch tiles.
 */
@Composable
fun FastCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(18.dp),
    surfaceColor: Color? = null,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalZaluxColors.current
    val fill = surfaceColor ?: colors.glassSurface
    val border = borderColor ?: colors.glassBorder

    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(0.6.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        content = content,
    )
}

/**
 * Zero-shader GPU-free spring toggle for use inside scrolling LazyColumns (SettingsScreen).
 */
@Composable
fun FastSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalZaluxColors.current
    val offColor = if (colors.isDark) Color(0xFF475569).copy(alpha = 0.65f) else Color(0xFFCBD5E1)
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF34C759) else offColor,
        label = "fastSwitchTrack",
    )
    val thumbProgress = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked) {
        thumbProgress.animateTo(
            targetValue = if (checked) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 620f),
        )
    }
    val travelPx = with(LocalDensity.current) { 22.dp.toPx() }

    Box(
        modifier = modifier
            .size(50.dp, 28.dp)
            .clip(Capsule())
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = thumbProgress.value * travelPx }
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
