package io.zalux.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.zalux.android.bridge.PhotoCache
import io.zalux.android.ui.theme.LocalZaluxColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val avatarPalettes = listOf(
    listOf(Color(0xFF2196F3), Color(0xFF00BCD4)),
    listOf(Color(0xFF7C4DFF), Color(0xFF536DFE)),
    listOf(Color(0xFFE91E63), Color(0xFFFF7043)),
    listOf(Color(0xFF009688), Color(0xFF4CAF50)),
    listOf(Color(0xFFFF9800), Color(0xFFFF5722)),
    listOf(Color(0xFF3F51B5), Color(0xFF2196F3)),
)

private val sdfTime = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.getDefault()) }
private val sdfDate = ThreadLocal.withInitial { SimpleDateFormat("dd/MM", Locale.getDefault()) }
private val sdfDayHeader = ThreadLocal.withInitial { SimpleDateFormat("dd 'tháng' MM, yyyy", Locale("vi", "VN")) }
private val tlCalNow = ThreadLocal.withInitial { Calendar.getInstance() }
private val tlCalTarget = ThreadLocal.withInitial { Calendar.getInstance() }

@Composable
fun ZaluxAvatar(
    name: String,
    avatarUrl: String,
    size: Dp,
    online: Boolean = false,
    isCloud: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalZaluxColors.current
    val bmp by produceState(initialValue = PhotoCache.peek(avatarUrl), avatarUrl) {
        if (avatarUrl.isNotBlank() && value == null) {
            value = PhotoCache.load(avatarUrl, 96)
        }
    }
    val palette = if (isCloud) {
        listOf(Color(0xFF0068FF), Color(0xFF36B3FF))
    } else {
        avatarPalettes[abs(name.hashCode()) % avatarPalettes.size]
    }
    val initials = if (isCloud) {
        "☁"
    } else {
        name.trim()
            .split(' ')
            .filter { it.isNotEmpty() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifEmpty { "Z" }
    }

    Box(
        modifier = Modifier
            .size(size)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.linearGradient(palette)),
            contentAlignment = Alignment.Center,
        ) {
            val loaded = bmp
            if (loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = initials,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.36f).sp,
                )
            }
        }
        if (online) {
            val dotSize = (size * 0.28f).coerceIn(9.dp, 14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(colors.onlineGreen)
                    .border(2.dp, colors.bgTop, CircleShape),
            )
        }
    }
}

@Composable
fun PhotoImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxDimPx: Int = 640,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val colors = LocalZaluxColors.current
    val bmp: ImageBitmap? by produceState(initialValue = PhotoCache.peek(url), url, maxDimPx) {
        if (url.isNotBlank() && value == null) {
            value = PhotoCache.load(url, maxDimPx)
        }
    }
    Box(
        modifier = modifier.background(colors.glassSurface),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bmp
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        } else {
            ZaluxLoadingLogo(size = 28.dp)
        }
    }
}

@Composable
fun ZaluxLoadingLogo(
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "zalux_pulse")
    val scale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.04f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = 750,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "scale",
    )
    Image(
        painter = androidx.compose.ui.res.painterResource(id = io.zalux.android.R.drawable.zalux_logo),
        contentDescription = "Zalux",
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentScale = ContentScale.Fit,
    )
}

fun formatShortTime(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val now = tlCalNow.get()!!.apply { timeInMillis = System.currentTimeMillis() }
    val cal = tlCalTarget.get()!!.apply { timeInMillis = tsMs }
    val sameDay =
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        sdfTime.get()?.format(Date(tsMs)).orEmpty()
    } else {
        sdfDate.get()?.format(Date(tsMs)).orEmpty()
    }
}

fun formatClockOnly(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return sdfTime.get()?.format(Date(tsMs)).orEmpty()
}

fun formatDayDivider(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val now = tlCalNow.get()!!.apply { timeInMillis = System.currentTimeMillis() }
    val cal = tlCalTarget.get()!!.apply { timeInMillis = tsMs }
    if (now.get(Calendar.YEAR) == cal.get(Calendar.YEAR)) {
        val diff = now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR)
        if (diff == 0) return "Hôm nay"
        if (diff == 1) return "Hôm qua"
    }
    return sdfDayHeader.get()?.format(Date(tsMs)).orEmpty()
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

fun formatDurationSec(raw: Long): String {
    if (raw <= 0L) return ""
    val secs = if (raw > 10_000L) raw / 1000L else raw
    val m = secs / 60L
    val s = secs % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}
