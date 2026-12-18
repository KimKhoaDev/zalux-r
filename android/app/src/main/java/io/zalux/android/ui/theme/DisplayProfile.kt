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

    val isWatch = when (watchPref) {
        WatchModePref.Auto -> minDim < 360
        WatchModePref.AlwaysWatch -> true
        WatchModePref.AlwaysPhone -> false
    }

    val isRoundWatch = when (roundPref) {
        RoundInsetPref.Auto -> cfg.isScreenRound || (isWatch && abs(w - h) < 48)
        RoundInsetPref.On -> true
        RoundInsetPref.Off -> false
    }

    val isTwoPane = !isWatch && w >= 680

    val horizontalPad = when {
        isRoundWatch -> (w * 0.11f).dp.coerceIn(14.dp, 30.dp)
        isWatch -> 8.dp
        else -> 14.dp
    }
    val roundTopPad = if (isRoundWatch) (h * 0.08f).dp.coerceIn(12.dp, 26.dp) else 0.dp
    val roundBottomPad = if (isRoundWatch) (h * 0.09f).dp.coerceIn(14.dp, 28.dp) else 0.dp

    return DisplayProfile(
        widthDp = w,
        heightDp = h,
        isWatch = isWatch,
        isRoundWatch = isRoundWatch,
        isTwoPane = isTwoPane,
        horizontalPad = horizontalPad,
        roundTopPad = roundTopPad,
        roundBottomPad = roundBottomPad,
        minTouchTarget = if (isWatch) 38.dp else 46.dp,
        avatarSize = if (isWatch) 34.dp else 46.dp,
        maxPhotoDecodePx = if (isWatch) 280 else 720,
    )
}
