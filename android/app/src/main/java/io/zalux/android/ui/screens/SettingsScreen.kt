package io.zalux.android.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.MeProfile
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThemePref
import io.zalux.android.model.UiSettings
import io.zalux.android.model.VaultStatus
import io.zalux.android.model.WatchModePref
import io.zalux.android.notify.NotificationHelper
import io.zalux.android.notify.ZaluxSoundItem
import io.zalux.android.notify.ZaluxSounds
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.glass.FastSwitch
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors
import kotlin.math.abs

private enum class SettingsPage(val title: String) {
    Root("Cài đặt"),
    Notifications("Thông báo & Âm thanh"),
    Appearance("Giao diện"),
    Messaging("Tin nhắn"),
    Data("Dữ liệu"),
    Update("Cập nhật"),
}

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    me: MeProfile,
    settings: UiSettings,
    sync: SyncState,
    vaultStatus: VaultStatus,
    vaultBusy: Boolean,
    hasNotificationPermission: Boolean,
    dp: DisplayProfile,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onUpdateSettings: ((UiSettings) -> UiSettings) -> Unit,
    onSetDisplaySeen: (Boolean) -> Unit,
    onGrantStoragePermission: () -> Unit,
    onExportVault: () -> Unit,
    onSetVaultPassword: (String) -> Unit,
    onRestoreVault: (String?) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onPreviewRingtone: (String, Boolean) -> Unit,
    onSyncQuick: () -> Unit,
    onSyncFull: () -> Unit,
    onSyncCancel: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit = {},
    updateInfo: io.zalux.android.update.UpdateInfo? = null,
    updateChecking: Boolean = false,
    updateDownloading: Boolean = false,
    updateProgress: Int = 0,
    onShrinkRam: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current
    var activePage by remember { mutableStateOf(SettingsPage.Root) }
    var showSoundDialogIsCall by remember { mutableStateOf<Boolean?>(null) }
    var logoutDialogOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = activePage != SettingsPage.Root) {
        activePage = SettingsPage.Root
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
        if (activePage == SettingsPage.Root) {
            item(key = "me_card") {
                FastCard(shape = RoundedRectangle(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ZaluxAvatar(
                            name = me.name.ifBlank { "Zalo" },
                            avatarUrl = me.avatar,
                            size = if (dp.isWatch) 40.dp else 50.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = me.name.ifBlank { "Tài khoản Zalo" },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (me.phone.isNotBlank()) {
                                Text(
                                    text = me.phone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "menu_card") {
                FastCard(shape = RoundedRectangle(18.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        CategoryRow(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Thông báo & Âm thanh",
                            subtitle = if (dp.isWatch) null else "Âm báo, nhạc chuông",
                            onClick = { activePage = SettingsPage.Notifications },
                        )
                        SettingsHairline()
                        CategoryRow(
                            icon = Icons.Rounded.Palette,
                            title = "Giao diện",
                            subtitle = if (dp.isWatch) null else "Chủ đề, cỡ chữ",
                            onClick = { activePage = SettingsPage.Appearance },
                        )
                        SettingsHairline()
                        CategoryRow(
                            icon = Icons.Rounded.ChatBubble,
                            title = "Tin nhắn",
                            subtitle = if (dp.isWatch) null else "Enter gửi, đã xem",
                            onClick = { activePage = SettingsPage.Messaging },
                        )
                        SettingsHairline()
                        CategoryRow(
                            icon = Icons.Rounded.Storage,
                            title = "Dữ liệu",
                            subtitle = if (dp.isWatch) null else "Đồng bộ, sao lưu, RAM",
                            onClick = { activePage = SettingsPage.Data },
                        )
                        SettingsHairline()
                        CategoryRow(
                            icon = Icons.Rounded.Sync,
                            title = "Cập nhật",
                            subtitle = if (dp.isWatch) null else if (updateInfo != null) "Có bản mới ${updateInfo.tag}" else "Kiểm tra phiên bản mới",
                            onClick = { activePage = SettingsPage.Update },
                        )
                    }
                }
            }

            item(key = "classic_toggle") {
                FastCard(shape = RoundedRectangle(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Chế độ cũ (tối giản)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (settings.classicMode) "Đang bật — nhấn để dùng đầy đủ tính năng" else "Ẩn các tính năng mở rộng cho gọn nhẹ",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                            )
                        }
                        FastSwitch(
                            checked = settings.classicMode,
                            onCheckedChange = { on -> onUpdateSettings { it.copy(classicMode = on) } },
                        )
                    }
                }
            }

            item(key = "logout_card") {
                SettingsActionChip(
                    icon = Icons.Rounded.Logout,
                    label = "Đăng xuất",
                    danger = true,
                    fullWidth = true,
                    onClick = { logoutDialogOpen = true },
                )
            }
        } else {
            item(key = "sub_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activePage = SettingsPage.Root }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { activePage = SettingsPage.Root },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Quay lại",
                            tint = colors.textPrimary,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = activePage.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            when (activePage) {
                SettingsPage.Notifications -> {
                    item(key = "notif_body") {
                        FastCard(shape = RoundedRectangle(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    SettingsActionChip(
                                        icon = Icons.Rounded.NotificationsActive,
                                        label = "Cấp quyền thông báo",
                                        primary = true,
                                        onClick = onRequestNotificationPermission,
                                    )
                                }
                                SwitchRow(
                                    title = "Thông báo tin nhắn",
                                    checked = settings.notificationsEnabled,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Âm báo tin nhắn",
                                    checked = settings.messageSoundEnabled,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(messageSoundEnabled = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Nhạc chuông cuộc gọi",
                                    checked = settings.callRingtoneEnabled,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(callRingtoneEnabled = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Rung",
                                    checked = settings.vibrationEnabled,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(vibrationEnabled = v) } },
                                )
                                SettingsHairline()

                                val msgSoundName = remember(settings.messageRingtoneUri) {
                                    NotificationHelper.getRingtoneTitle(context, settings.messageRingtoneUri, isCall = false)
                                }
                                val callRingName = remember(settings.callRingtoneUri) {
                                    NotificationHelper.getRingtoneTitle(context, settings.callRingtoneUri, isCall = true)
                                }
                                RingtonePickerRow(
                                    label = "Âm báo tin nhắn",
                                    currentTitle = msgSoundName,
                                    onPick = { showSoundDialogIsCall = false },
                                    onPreview = { onPreviewRingtone(settings.messageRingtoneUri, false) },
                                )
                                RingtonePickerRow(
                                    label = "Nhạc chuông",
                                    currentTitle = callRingName,
                                    onPick = { showSoundDialogIsCall = true },
                                    onPreview = { onPreviewRingtone(settings.callRingtoneUri, true) },
                                )
                            }
                        }
                    }
                }

                SettingsPage.Appearance -> {
                    item(key = "appearance_body") {
                        FastCard(shape = RoundedRectangle(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SwitchRow(
                                    title = "Liquid Glass",
                                    checked = settings.liquidGlassEnabled,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(liquidGlassEnabled = v) } },
                                )
                                SettingsHairline()

                                ChipGroup(
                                    label = "Màu chủ đạo",
                                    options = io.zalux.android.ui.theme.zaluxAccentPresets.mapIndexed { idx, (name, _) -> idx to name },
                                    isSelected = { settings.accentColorIndex == it },
                                    onSelect = { idx -> onUpdateSettings { it.copy(accentColorIndex = idx) } },
                                )
                                ChipGroup(
                                    label = "Chủ đề",
                                    options = listOf(
                                        ThemePref.Auto to "Tự động",
                                        ThemePref.Dark to "Tối",
                                        ThemePref.Light to "Sáng",
                                        ThemePref.PureOled to "OLED",
                                    ),
                                    isSelected = { settings.themePref == it },
                                    onSelect = { pref -> onUpdateSettings { it.copy(themePref = pref) } },
                                )
                                ChipGroup(
                                    label = "Cỡ chữ tin nhắn",
                                    options = listOf(
                                        0.9f to "Nhỏ",
                                        1.0f to "Vừa",
                                        1.15f to "Lớn",
                                        1.3f to "Rất lớn",
                                    ),
                                    isSelected = { abs(settings.messageFontScale - it) < 0.03f },
                                    onSelect = { scale -> onUpdateSettings { it.copy(messageFontScale = scale) } },
                                )
                                ChipGroup(
                                    label = "Chế độ thiết bị",
                                    options = listOf(
                                        WatchModePref.Auto to "Tự động",
                                        WatchModePref.AlwaysWatch to "Đồng hồ",
                                        WatchModePref.AlwaysPhone to "Điện thoại",
                                    ),
                                    isSelected = { settings.watchModePref == it },
                                    onSelect = { pref -> onUpdateSettings { it.copy(watchModePref = pref) } },
                                )
                                ChipGroup(
                                    label = "Đệm màn hình tròn",
                                    options = listOf(
                                        RoundInsetPref.Auto to "Tự động",
                                        RoundInsetPref.On to "Bật",
                                        RoundInsetPref.Off to "Tắt",
                                    ),
                                    isSelected = { settings.roundInsetPref == it },
                                    onSelect = { pref -> onUpdateSettings { it.copy(roundInsetPref = pref) } },
                                )
                            }
                        }
                    }
                }

                SettingsPage.Messaging -> {
                    item(key = "messaging_body") {
                        FastCard(shape = RoundedRectangle(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SwitchRow(
                                    title = "Enter để gửi",
                                    checked = settings.sendOnEnter,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(sendOnEnter = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Hiển thị Đã xem",
                                    checked = settings.displaySeen ?: true,
                                    onCheckedChange = onSetDisplaySeen,
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Ẩn trạng thái đang nhập",
                                    checked = settings.hideTyping,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(hideTyping = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Hiện trò chuyện đã ẩn",
                                    checked = settings.showHiddenChats,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(showHiddenChats = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Nút chọn Emoji",
                                    checked = settings.showEmojiButton,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(showEmojiButton = v) } },
                                )
                                SettingsHairline()
                                SwitchRow(
                                    title = "Trả lời nhanh (Đồng hồ)",
                                    checked = settings.showQuickReplies,
                                    onCheckedChange = { v -> onUpdateSettings { it.copy(showQuickReplies = v) } },
                                )
                            }
                        }
                    }
                }

                SettingsPage.Data -> {
                    item(key = "data_body") {
                        FastCard(shape = RoundedRectangle(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (sync.running) {
                                    Text(
                                        sync.status.ifBlank { "Đang đồng bộ (${sync.messages} tin)..." },
                                        color = colors.accent,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    SettingsActionChip(
                                        icon = Icons.Rounded.Sync,
                                        label = "Huỷ đồng bộ",
                                        danger = true,
                                        onClick = onSyncCancel,
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Sync,
                                            label = "Đồng bộ mới",
                                            primary = true,
                                            onClick = onSyncQuick,
                                        )
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Sync,
                                            label = "Đồng bộ tất cả",
                                            onClick = onSyncFull,
                                        )
                                        SettingsActionChip(
                                            icon = Icons.Rounded.CleaningServices,
                                            label = "Dọn RAM",
                                            onClick = onShrinkRam,
                                        )
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Storage,
                                            label = "Xoá cache ảnh & tệp",
                                            onClick = {
                                                io.zalux.android.bridge.PhotoCache.clear()
                                                runCatching {
                                                    java.io.File(context.cacheDir, "zalux_downloads").deleteRecursively()
                                                }
                                                onShrinkRam()
                                            },
                                        )
                                    }
                                }
                                SettingsHairline()
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!vaultStatus.hasPermission) {
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Storage,
                                            label = "Cấp quyền bộ nhớ",
                                            primary = true,
                                            onClick = onGrantStoragePermission,
                                        )
                                    } else {
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Storage,
                                            label = if (vaultBusy) "Đang lưu..." else "Sao lưu dữ liệu",
                                            onClick = { if (!vaultBusy) onExportVault() },
                                        )
                                        if (vaultStatus.vaultExists) {
                                            SettingsActionChip(
                                                icon = Icons.Rounded.Storage,
                                                label = "Khôi phục dữ liệu",
                                                onClick = { if (!vaultBusy) onRestoreVault(null) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsPage.Update -> {
                    item(key = "update_body") {
                        val pkgInfo = remember(context) {
                            runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
                        }
                        val verName = pkgInfo?.versionName ?: "2.0.3"
                        FastCard(shape = RoundedRectangle(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Zalux Android v$verName",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                when {
                                    updateDownloading -> {
                                        Text(
                                            text = "Đang tải APK: $updateProgress%",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.accent,
                                        )
                                        androidx.compose.material3.LinearProgressIndicator(
                                            progress = { updateProgress / 100f },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    updateInfo != null -> {
                                        Text(
                                            text = "Có bản cập nhật mới: ${updateInfo.tag}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.accent,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (updateInfo.notes.isNotBlank()) {
                                            Text(
                                                text = updateInfo.notes.take(300),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary,
                                            )
                                        }
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Sync,
                                            label = "Cập nhật ngay",
                                            primary = true,
                                            fullWidth = true,
                                            onClick = onDownloadUpdate,
                                        )
                                    }
                                    updateChecking -> {
                                        Text(
                                            text = "Đang kiểm tra phiên bản mới...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = "Nhấn để kiểm tra bản phát hành mới nhất từ GitHub.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                        )
                                        SettingsActionChip(
                                            icon = Icons.Rounded.Sync,
                                            label = "Kiểm tra cập nhật",
                                            primary = true,
                                            fullWidth = true,
                                            onClick = onCheckUpdate,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsPage.Root -> Unit
            }
        }
    }

    if (logoutDialogOpen) {
        AlertDialog(
            onDismissRequest = { logoutDialogOpen = false },
            title = { Text("Đăng xuất?") },
            text = { Text("Bạn có chắc chắn muốn đăng xuất khỏi tài khoản này không?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        logoutDialogOpen = false
                        onLogout()
                    },
                ) {
                    Text("Đăng xuất", color = colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { logoutDialogOpen = false }) {
                    Text("Huỷ")
                }
            },
        )
    }

    showSoundDialogIsCall?.let { isCallPicker ->
        val items: List<ZaluxSoundItem> = if (isCallPicker) ZaluxSounds.callRingtones else ZaluxSounds.notiSounds
        val selected = if (isCallPicker) settings.callRingtoneUri else settings.messageRingtoneUri
        AlertDialog(
            onDismissRequest = { showSoundDialogIsCall = null },
            title = { Text(if (isCallPicker) "Chọn nhạc chuông" else "Chọn âm báo") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(items.size) { idx ->
                        val item = items[idx]
                        val isSelected = item.file == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings {
                                        if (isCallPicker) it.copy(callRingtoneUri = item.file)
                                        else it.copy(messageRingtoneUri = item.file)
                                    }
                                    onPreviewRingtone(item.file, isCallPicker)
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isSelected) colors.accent else colors.textPrimary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSoundDialogIsCall = null }) {
                    Text("Xong")
                }
            },
        )
    }
}

@Composable
private fun CategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textSecondary.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipGroup(
    label: String,
    options: List<Pair<T, String>>,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
) {
    val colors = LocalZaluxColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (value, text) ->
                val active = isSelected(value)
                FastCard(
                    shape = Capsule(),
                    surfaceColor = if (active) colors.accent else colors.glassElevated,
                    borderColor = if (active) colors.accent else colors.glassBorder,
                    onClick = { onSelect(value) },
                ) {
                    Text(
                        text = text,
                        color = if (active) Color.White else colors.textPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsHairline() {
    val colors = LocalZaluxColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(colors.glassBorder.copy(alpha = 0.45f)),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalZaluxColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        FastSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RingtonePickerRow(
    label: String,
    currentTitle: String,
    onPick: () -> Unit,
    onPreview: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    FastCard(shape = RoundedRectangle(14.dp), surfaceColor = colors.glassElevated) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = colors.textPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text(currentTitle, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FastCard(shape = Capsule(), onClick = onPreview) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = colors.textPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Thử", color = colors.textPrimary, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(6.dp))
            FastCard(shape = Capsule(), surfaceColor = colors.accent, borderColor = colors.accent, onClick = onPick) {
                Text("Chọn", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }
    }
}

@Composable
private fun SettingsActionChip(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    danger: Boolean = false,
    fullWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val fill = when {
        danger -> colors.danger
        primary -> colors.accent
        else -> colors.glassElevated
    }
    val fg = if (danger || primary) Color.White else colors.textPrimary
    FastCard(
        shape = Capsule(),
        surfaceColor = fill,
        borderColor = if (danger || primary) fill else colors.glassBorder,
        onClick = onClick,
        modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
    ) {
        Row(
            modifier = Modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
