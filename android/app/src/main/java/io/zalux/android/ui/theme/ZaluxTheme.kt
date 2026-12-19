package io.zalux.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.zalux.android.R
import io.zalux.android.model.ThemePref

val BeVietnamPro = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_bold, FontWeight.Bold),
)

@Immutable
data class ZaluxColors(
    val isDark: Boolean,
    val isPureOled: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val glassSurface: Color,
    val glassElevated: Color,
    val glassTint: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val bubbleMe: Color,
    val bubbleMeText: Color,
    val bubbleThem: Color,
    val bubbleThemText: Color,
    val unreadBadge: Color,
    val onlineGreen: Color,
    val danger: Color,
)

val LocalZaluxColors = staticCompositionLocalOf { darkZaluxColors(pureOled = false) }

fun darkZaluxColors(pureOled: Boolean): ZaluxColors = ZaluxColors(
    isDark = true,
    isPureOled = pureOled,
    bgTop = if (pureOled) Color(0xFF000000) else Color(0xFF070C17),
    bgBottom = if (pureOled) Color(0xFF000000) else Color(0xFF0C162B),
    orbPrimary = if (pureOled) Color(0xFF0A2454) else Color(0xFF0E47A1),
    orbSecondary = if (pureOled) Color(0xFF0B2E3B) else Color(0xFF0C6B7E),
    glassSurface = if (pureOled) Color(0xCC11151E) else Color(0xA6141D30),
    glassElevated = if (pureOled) Color(0xE6181F2D) else Color(0xC81A253D),
    glassTint = Color(0xFF0F264A).copy(alpha = 0.28f),
    glassBorder = Color.White.copy(alpha = 0.16f),
    textPrimary = Color(0xFFF3F6FC),
    textSecondary = Color(0xFF9EB0CC),
    accent = Color(0xFF1A8CFF),
    accentSoft = Color(0xFF143C72),
    bubbleMe = Color(0xFF007AFF),
    bubbleMeText = Color.White,
    bubbleThem = Color(0xCC192338),
    bubbleThemText = Color(0xFFF1F5FB),
    unreadBadge = Color(0xFFFF3B5C),
    onlineGreen = Color(0xFF28CD41),
    danger = Color(0xFFFF453A),
)

fun lightZaluxColors(): ZaluxColors = ZaluxColors(
    isDark = false,
    isPureOled = false,
    bgTop = Color(0xFFEAF2FF),
    bgBottom = Color(0xFFF5F8FF),
    orbPrimary = Color(0xFF8CC5FF),
    orbSecondary = Color(0xFF99E8EA),
    glassSurface = Color(0xB8FFFFFF),
    glassElevated = Color(0xDCFFFFFF),
    glassTint = Color(0xFFEAF3FF).copy(alpha = 0.45f),
    glassBorder = Color.White.copy(alpha = 0.72f),
    textPrimary = Color(0xFF101928),
    textSecondary = Color(0xFF5D6E88),
    accent = Color(0xFF0068FF),
    accentSoft = Color(0xFFD7E8FF),
    bubbleMe = Color(0xFF0075FF),
    bubbleMeText = Color.White,
    bubbleThem = Color(0xEBFFFFFF),
    bubbleThemText = Color(0xFF132033),
    unreadBadge = Color(0xFFE53935),
    onlineGreen = Color(0xFF1DB954),
    danger = Color(0xFFD93025),
)

private fun zaluxTypography(isWatch: Boolean): Typography {
    val scale = if (isWatch) 0.88f else 1.0f
    return Typography(
        headlineSmall = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.Bold,
            fontSize = (20f * scale).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.SemiBold,
            fontSize = (16f * scale).sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.Normal,
            fontSize = (15f * scale).sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.Normal,
            fontSize = (13.5f * scale).sp,
        ),
        labelMedium = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.Medium,
            fontSize = (12f * scale).sp,
        ),
        labelSmall = TextStyle(
            fontFamily = BeVietnamPro,
            fontWeight = FontWeight.Medium,
            fontSize = (11f * scale).sp,
        ),
    )
}

val zaluxAccentPresets: List<Pair<String, Color>> = listOf(
    "Xanh Zalo" to Color(0xFF1A8CFF),
    "Tím" to Color(0xFF8B5CF6),
    "Ngọc" to Color(0xFF10B981),
    "Hồng" to Color(0xFFF43F5E),
    "Cam" to Color(0xFFF97316),
    "Cyan" to Color(0xFF06B6D4),
)

@Composable
fun ZaluxTheme(
    themePref: ThemePref,
    isWatch: Boolean,
    accentColorIndex: Int = 0,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val baseColors = when (themePref) {
        ThemePref.Auto -> if (systemDark) darkZaluxColors(pureOled = isWatch) else lightZaluxColors()
        ThemePref.Dark -> darkZaluxColors(pureOled = false)
        ThemePref.PureOled -> darkZaluxColors(pureOled = true)
        ThemePref.Light -> lightZaluxColors()
    }
    val chosenAccent = zaluxAccentPresets.getOrNull(accentColorIndex)?.second
    val colors = if (chosenAccent != null && accentColorIndex != 0) {
        baseColors.copy(
            accent = chosenAccent,
            accentSoft = chosenAccent.copy(alpha = if (baseColors.isDark) 0.28f else 0.18f),
            bubbleMe = chosenAccent,
        )
    } else baseColors

    val m3Scheme = if (colors.isDark) {
        darkColorScheme(
            primary = colors.accent,
            background = colors.bgTop,
            surface = colors.glassSurface,
            onPrimary = Color.White,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
            error = colors.danger,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            background = colors.bgTop,
            surface = colors.glassSurface,
            onPrimary = Color.White,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
            error = colors.danger,
        )
    }

    CompositionLocalProvider(LocalZaluxColors provides colors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = zaluxTypography(isWatch),
            content = content,
        )
    }
}
