package io.zalux.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.MeProfile
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThemePref
import io.zalux.android.model.UiSettings
import io.zalux.android.model.WatchModePref
import io.zalux.android.ui.glass.LiquidGlassPillButton
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun SettingsScreen(
    me: MeProfile,
    sync: SyncState,
    settings: UiSettings,
    dp: DisplayProfile,
    backdrop: Backdrop,
    bottomPadding: Dp,
    onUpdateSettings: ((UiSettings) -> UiSettings) -> Unit,
    onStartSync: (Boolean) -> Unit,
    onCancelSync: () -> Unit,
    onClearCache: () -> Unit,
    onLogout: (Boolean) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val glassEnabled = settings.liquidGlassEnabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                bottom = bottomPadding + 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Account Glass Card
        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(22f.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ZaluxAvatar(
                    name = me.name.ifBlank { "Zalux" },
                    avatarUrl = me.avatar,
                    size = if (dp.isWatch) 40.dp else 52.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = me.name.ifBlank { "Tài khoản Zalo" },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    if (me.uid.isNotBlank()) {
                        Text(
                            text = "UID: ${me.uid}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                        )
                    }
                    if (me.phone.isNotBlank()) {
                        Text(
                            text = me.phone,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }

        // Sync Card
        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(22f.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Đồng bộ tin nhắn (Sync v2)",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                if (sync.status.isNotBlank() || sync.running) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${sync.status.ifBlank { "Đang đồng bộ..." }} (${sync.messages} tin)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
                if (sync.running) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { sync.percent.coerceIn(0, 100) / 100f },
                        color = colors.accent,
                        trackColor = colors.accentSoft,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (sync.running) {
                        LiquidGlassPillButton(
                            onClick = onCancelSync,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = colors.danger,
                        ) {
                            Text("Dừng đồng bộ", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        LiquidGlassPillButton(
                            onClick = { onStartSync(false) },
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                        ) {
                            Text("Đồng bộ nhanh", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        LiquidGlassPillButton(
                            onClick = { onStartSync(true) },
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = colors.accentSoft,
                        ) {
                            Text("Đồng bộ toàn bộ", color = colors.textPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Liquid Glass & Watch Optimizations Card
        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(22f.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Giao diện Liquid Glass & Đồng hồ",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )

                SettingToggleRow(
                    label = "Hiệu ứng Liquid Glass",
                    checked = settings.liquidGlassEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(liquidGlassEnabled = v) } },
                )
                SettingToggleRow(
                    label = "Hiện hội thoại đã ẩn",
                    checked = settings.showHiddenChats,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(showHiddenChats = v) } },
                )

                Text(
                    text = "Chủ đề màu",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChoiceChip("Tự động", settings.themePref == ThemePref.Auto) {
                        onUpdateSettings { it.copy(themePref = ThemePref.Auto) }
                    }
                    ChoiceChip("Tối Glass", settings.themePref == ThemePref.Dark) {
                        onUpdateSettings { it.copy(themePref = ThemePref.Dark) }
                    }
                    ChoiceChip("Sáng Glass", settings.themePref == ThemePref.Light) {
                        onUpdateSettings { it.copy(themePref = ThemePref.Light) }
                    }
                    ChoiceChip("OLED Đen", settings.themePref == ThemePref.PureOled) {
                        onUpdateSettings { it.copy(themePref = ThemePref.PureOled) }
                    }
                }

                Text(
                    text = "Bố cục thiết bị",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChoiceChip("Tự động", settings.watchModePref == WatchModePref.Auto) {
                        onUpdateSettings { it.copy(watchModePref = WatchModePref.Auto) }
                    }
                    ChoiceChip("Đồng hồ", settings.watchModePref == WatchModePref.AlwaysWatch) {
                        onUpdateSettings { it.copy(watchModePref = WatchModePref.AlwaysWatch) }
                    }
                    ChoiceChip("Điện thoại", settings.watchModePref == WatchModePref.AlwaysPhone) {
                        onUpdateSettings { it.copy(watchModePref = WatchModePref.AlwaysPhone) }
                    }
                }

                Text(
                    text = "Lề an toàn màn hình tròn",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChoiceChip("Tự động", settings.roundInsetPref == RoundInsetPref.Auto) {
                        onUpdateSettings { it.copy(roundInsetPref = RoundInsetPref.Auto) }
                    }
                    ChoiceChip("Bật", settings.roundInsetPref == RoundInsetPref.On) {
                        onUpdateSettings { it.copy(roundInsetPref = RoundInsetPref.On) }
                    }
                    ChoiceChip("Tắt", settings.roundInsetPref == RoundInsetPref.Off) {
                        onUpdateSettings { it.copy(roundInsetPref = RoundInsetPref.Off) }
                    }
                }

                LiquidGlassPillButton(
                    onClick = onClearCache,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    tint = colors.accentSoft,
                ) {
                    Text(
                        text = "Giải phóng RAM & Cache ảnh",
                        color = colors.textPrimary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        // Logout Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LiquidGlassPillButton(
                onClick = { onLogout(false) },
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                tint = colors.danger,
            ) {
                Text(
                    text = "Đăng xuất",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            LiquidGlassPillButton(
                onClick = { onLogout(true) },
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                tint = colors.danger.copy(alpha = 0.78f),
            ) {
                Text(
                    text = "Đăng xuất & Xoá dữ liệu",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalZaluxColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.accent,
            ),
        )
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val shape = Capsule()
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.accent else colors.accentSoft.copy(alpha = 0.4f))
            .border(
                width = 0.8.dp,
                color = if (selected) colors.accent else colors.glassBorder,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else colors.textPrimary,
        )
    }
}
