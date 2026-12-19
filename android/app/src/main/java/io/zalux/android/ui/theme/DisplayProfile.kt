package io.zalux.android.ui.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.WatchModePref
import kotlin.math.abs

@Immutable
data class DisplayProfile(
    val widthDp: Int,
    val heightDp: Int,
    val isWatch: Boolean,
    val isRoundWatch: Boolean,
    val isTwoPane: Boolean,
    val horizontalPad: Dp,
    val roundTopPad: Dp,
    val roundBottomPad: Dp,
    val minTouchTarget: Dp,
    val avatarSize: Dp,
    val maxPhotoDecodePx: Int,
)

@Composable
fun rememberDisplayProfile(
    watchPref: WatchModePref,
    roundPref: RoundInsetPref,
): DisplayProfile {
    val cfg: Configuration = LocalConfiguration.current
    val w = cfg.screenWidthDp.coerceAtLeast(160)
    val h = cfg.screenHeightDp.coerceAtLeast(160)
    val minDim = minOf(w, h)

    val isWatch = false

    val isRoundWatch = when (roundPref) {
        RoundInsetPref.Auto -> cfg.isScreenRound
        RoundInsetPref.On -> true
        RoundInsetPref.Off -> false
    }

    val isTwoPane = w >= 680

    val horizontalPad = if (isRoundWatch) (w * 0.10f).dp.coerceIn(12.dp, 26.dp) else 12.dp
    val roundTopPad = if (isRoundWatch) (h * 0.07f).dp.coerceIn(10.dp, 22.dp) else 0.dp
    val roundBottomPad = if (isRoundWatch) (h * 0.08f).dp.coerceIn(12.dp, 24.dp) else 0.dp

    return DisplayProfile(
        widthDp = w,
        heightDp = h,
        isWatch = isWatch,
        isRoundWatch = isRoundWatch,
        isTwoPane = isTwoPane,
        horizontalPad = horizontalPad,
        roundTopPad = roundTopPad,
        roundBottomPad = roundBottomPad,
        minTouchTarget = 42.dp,
        avatarSize = 42.dp,
        maxPhotoDecodePx = 640,
    )
}
