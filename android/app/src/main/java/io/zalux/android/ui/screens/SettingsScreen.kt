package io.zalux.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.MeProfile
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThemePref
import io.zalux.android.model.UiSettings
import io.zalux.android.model.WatchModePref
import io.zalux.android.ui.glass.AmbientGlassBackground
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.glass.LiquidButton
import io.zalux.android.ui.glass.LiquidToggle
import io.zalux.android.ui.glass.canUseLiveGlass
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    me: MeProfile,
    settings: UiSettings,
    sync: SyncState,
    dp: DisplayProfile,
    backdrop: Backdrop,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onUpdateSettings: ((UiSettings) -> UiSettings) -> Unit,
    onSetDisplaySeen: (Boolean) -> Unit,
    onSyncQuick: () -> Unit,
    onSyncFull: () -> Unit,
    onSyncCancel: () -> Unit,
    onShrinkRam: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val bgBackdrop = rememberLayerBackdrop()
    val liveGlass = canUseLiveGlass(settings.liquidGlassEnabled)

    Box(modifier = Modifier.fillMaxSize()) {
        if (liveGlass) {
            AmbientGlassBackground(modifier = Modifier.layerBackdrop(bgBackdrop))
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = dp.horizontalPad,
            end = dp.horizontalPad,
            top = topContentPadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "me_card", contentType = "account") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZaluxAvatar(
                        name = me.name.ifBlank { "Zalo" },
                        avatarUrl = me.avatar,
                        size = if (dp.isWatch) 44.dp else 56.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = me.name.ifBlank { "Tài khoản Zalo" },
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        if (me.phone.isNotBlank()) {
                            Text(
                                text = me.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        if (me.status.isNotBlank()) {
                            Text(
                                text = me.status,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        item(key = "appearance", contentType = "appearance") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Giao diện & Liquid Glass",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Hiệu ứng Liquid Glass (Kyant0)", color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Tắt để tối đa pin trên smartwatch", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        LiquidToggle(
                            selected = { settings.liquidGlassEnabled },
                            onSelect = { checked -> onUpdateSettings { it.copy(liquidGlassEnabled = checked) } },
                            backdrop = if (liveGlass) bgBackdrop else backdrop,
                            glassEnabled = settings.liquidGlassEnabled,
                            isDarkTheme = colors.isDark,
                        )
                    }

                    Text("Chủ đề màu", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            ThemePref.Auto to "Tự động",
                            ThemePref.Dark to "Tối",
                            ThemePref.Light to "Sáng",
                            ThemePref.PureOled to "OLED đen",
                        ).forEach { (pref, label) ->
                            val active = settings.themePref == pref
                            FastCard(
                                shape = Capsule(),
                                surfaceColor = if (active) colors.accent else colors.glassElevated,
                                borderColor = if (active) colors.accent else colors.glassBorder,
                                onClick = { onUpdateSettings { it.copy(themePref = pref) } },
                            ) {
                                Text(
                                    label,
                                    color = if (active) Color.White else colors.textPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Text("Bố cục thiết bị", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            WatchModePref.Auto to "Tự động",
                            WatchModePref.AlwaysWatch to "Smartwatch",
                            WatchModePref.AlwaysPhone to "Điện thoại",
                        ).forEach { (pref, label) ->
                            val active = settings.watchModePref == pref
                            FastCard(
                                shape = Capsule(),
                                surfaceColor = if (active) colors.accent else colors.glassElevated,
                                borderColor = if (active) colors.accent else colors.glassBorder,
                                onClick = { onUpdateSettings { it.copy(watchModePref = pref) } },
                            ) {
                                Text(
                                    label,
                                    color = if (active) Color.White else colors.textPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Text("Đệm màn hình tròn", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            RoundInsetPref.Auto to "Tự động",
                            RoundInsetPref.On to "Bật",
                            RoundInsetPref.Off to "Tắt",
                        ).forEach { (pref, label) ->
                            val active = settings.roundInsetPref == pref
                            FastCard(
                                shape = Capsule(),
                                surfaceColor = if (active) colors.accent else colors.glassElevated,
                                borderColor = if (active) colors.accent else colors.glassBorder,
                                onClick = { onUpdateSettings { it.copy(roundInsetPref = pref) } },
                            ) {
                                Text(
                                    label,
                                    color = if (active) Color.White else colors.textPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "privacy", contentType = "privacy") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Quyền riêng tư",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Hiển thị trạng thái Đã xem", color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Cho người khác biết khi bạn đã đọc tin nhắn", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        LiquidToggle(
                            selected = { settings.displaySeen ?: true },
                            onSelect = onSetDisplaySeen,
                            backdrop = if (liveGlass) bgBackdrop else backdrop,
                            glassEnabled = settings.liquidGlassEnabled,
                            isDarkTheme = colors.isDark,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Hiện cuộc trò chuyện đã ẩn", color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Hiển thị các hội thoại đã ẩn trong danh sách", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        LiquidToggle(
                            selected = { settings.showHiddenChats },
                            onSelect = { checked -> onUpdateSettings { it.copy(showHiddenChats = checked) } },
                            backdrop = if (liveGlass) bgBackdrop else backdrop,
                            glassEnabled = settings.liquidGlassEnabled,
                            isDarkTheme = colors.isDark,
                        )
                    }
                }
            }
        }

        item(key = "sync_tools", contentType = "sync_tools") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Dữ liệu & Đồng bộ",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (sync.running) {
                        Text(
                            sync.status.ifBlank { "Đang đồng bộ (${sync.messages} tin)..." },
                            color = colors.accent,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LiquidButton(
                            onClick = onSyncCancel,
                            backdrop = if (liveGlass) bgBackdrop else backdrop,
                            tint = colors.danger,
                            glassEnabled = settings.liquidGlassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Text("Huỷ đồng bộ", color = Color.White)
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiquidButton(
                                onClick = onSyncQuick,
                                backdrop = if (liveGlass) bgBackdrop else backdrop,
                                tint = colors.accent,
                                glassEnabled = settings.liquidGlassEnabled,
                                isDarkTheme = colors.isDark,
                            ) {
                                Icon(Icons.Rounded.Sync, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Đồng bộ mới", color = Color.White)
                            }
                            LiquidButton(
                                onClick = onSyncFull,
                                backdrop = if (liveGlass) bgBackdrop else backdrop,
                                glassEnabled = settings.liquidGlassEnabled,
                                isDarkTheme = colors.isDark,
                            ) {
                                Text("Đồng bộ tất cả", color = colors.textPrimary)
                            }
                            LiquidButton(
                                onClick = onShrinkRam,
                                backdrop = if (liveGlass) bgBackdrop else backdrop,
                                glassEnabled = settings.liquidGlassEnabled,
                                isDarkTheme = colors.isDark,
                            ) {
                                Icon(Icons.Rounded.CleaningServices, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Text("Dọn RAM", color = colors.textPrimary)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    LiquidButton(
                        onClick = onLogout,
                        backdrop = if (liveGlass) bgBackdrop else backdrop,
                        tint = colors.danger,
                        glassEnabled = settings.liquidGlassEnabled,
                        isDarkTheme = colors.isDark,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Logout, null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Text("Đăng xuất tài khoản", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        }
    }
}
