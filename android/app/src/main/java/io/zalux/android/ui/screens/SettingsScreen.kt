package io.zalux.android.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
    onShrinkRam: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current

    var passwordDialogOpen by remember { mutableStateOf(false) }
    var restoreDialogOpen by remember { mutableStateOf(false) }

    val msgRingtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            onUpdateSettings { it.copy(messageRingtoneUri = uri?.toString().orEmpty()) }
        }
    }

    val callRingtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            onUpdateSettings { it.copy(callRingtoneUri = uri?.toString().orEmpty()) }
        }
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
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Encrypted External Vault Section (Outside Android/data)
        item(key = "vault_storage", contentType = "vault_storage") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Vault mã hoá ngoài Android/data",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Text(
                        text = if (!vaultStatus.hasPermission) {
                            "Chưa cấp quyền bộ nhớ ngoài. Cấp quyền để tự động lưu bản mã hoá AES-256-GCM tại Documents/Zalux/zalux_vault.enc (giữ nguyên dữ liệu khi gỡ cài lại)."
                        } else if (vaultStatus.vaultExists) {
                            val sizeLabel = formatBytes(vaultStatus.vaultSizeBytes).ifBlank { "Đã mã hoá" }
                            val modeLabel = if (vaultStatus.passwordProtected) "Bảo vệ bằng Mật khẩu/PIN" else "Khoá thiết bị tự động"
                            "Đã lưu an toàn: Documents/Zalux/zalux_vault.enc ($sizeLabel • $modeLabel)"
                        } else {
                            "Đã cấp quyền bộ nhớ. Nhấn Sao lưu ngay để tạo Vault tại Documents/Zalux/zalux_vault.enc."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vaultStatus.vaultExists) colors.onlineGreen else colors.textSecondary,
                    )

                    if (!vaultStatus.hasPermission) {
                        SettingsActionChip(
                            icon = Icons.Rounded.FolderOpen,
                            label = "Cấp quyền & Tự động di chuyển",
                            primary = true,
                            onClick = onGrantStoragePermission,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsActionChip(
                                icon = Icons.Rounded.Backup,
                                label = if (vaultBusy) "Đang xử lý..." else "Sao lưu Vault ngay",
                                primary = true,
                                onClick = { if (!vaultBusy) onExportVault() },
                            )
                            SettingsActionChip(
                                icon = Icons.Rounded.Key,
                                label = if (vaultStatus.passwordProtected) "Đổi mật khẩu Vault" else "Đặt mật khẩu Vault",
                                primary = false,
                                onClick = { if (!vaultBusy) passwordDialogOpen = true },
                            )
                            if (vaultStatus.vaultExists) {
                                SettingsActionChip(
                                    icon = Icons.Rounded.Restore,
                                    label = "Khôi phục Vault",
                                    primary = false,
                                    onClick = { if (!vaultBusy) restoreDialogOpen = true },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Notifications & Ringtones Section
        item(key = "notifications", contentType = "notifications") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.NotificationsActive, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Thông báo & Nhạc chuông",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        SettingsActionChip(
                            icon = Icons.Rounded.NotificationsActive,
                            label = "Cấp quyền hiển thị thông báo (Android 13+)",
                            primary = true,
                            onClick = onRequestNotificationPermission,
                        )
                    }

                    SwitchRow(
                        title = "Thông báo tin nhắn mới",
                        subtitle = "Hiển thị thông báo khi có tin nhắn từ hội thoại chưa tắt",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } },
                    )
                    SwitchRow(
                        title = "Ẩn nội dung xem trước",
                        subtitle = "Chỉ hiện tên người gửi trên thông báo",
                        checked = settings.notifyHidePreview,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notifyHidePreview = v) } },
                    )
                    SwitchRow(
                        title = "Âm báo tin nhắn",
                        subtitle = "Phát âm thanh khi nhận tin nhắn mới",
                        checked = settings.messageSoundEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(messageSoundEnabled = v) } },
                    )
                    SwitchRow(
                        title = "Nhạc chuông cuộc gọi đến",
                        subtitle = "Phát nhạc chuông lặp lại khi có cuộc gọi Zalo",
                        checked = settings.callRingtoneEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(callRingtoneEnabled = v) } },
                    )
                    SwitchRow(
                        title = "Rung khi có thông báo / cuộc gọi",
                        subtitle = "Rung thiết bị khi nhận tin hoặc cuộc gọi đến",
                        checked = settings.vibrationEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(vibrationEnabled = v) } },
                    )

                    var showSoundDialogIsCall by remember { mutableStateOf<Boolean?>(null) }

                    // Custom Zalux Sound & Ringtone Pickers
                    val msgSoundName = remember(settings.messageRingtoneUri) {
                        NotificationHelper.getRingtoneTitle(context, settings.messageRingtoneUri, isCall = false)
                    }
                    val callRingName = remember(settings.callRingtoneUri) {
                        NotificationHelper.getRingtoneTitle(context, settings.callRingtoneUri, isCall = true)
                    }

                    RingtonePickerRow(
                        label = "Âm báo tin nhắn Zalux",
                        currentTitle = msgSoundName,
                        onPick = { showSoundDialogIsCall = false },
                        onPreview = { onPreviewRingtone(settings.messageRingtoneUri, false) },
                    )

                    RingtonePickerRow(
                        label = "Nhạc chuông cuộc gọi Zalux",
                        currentTitle = callRingName,
                        onPick = { showSoundDialogIsCall = true },
                        onPreview = { onPreviewRingtone(settings.callRingtoneUri, true) },
                    )

                    showSoundDialogIsCall?.let { isCallPicker ->
                        val items: List<ZaluxSoundItem> = if (isCallPicker) ZaluxSounds.callRingtones else ZaluxSounds.notiSounds
                        val selected = if (isCallPicker) settings.callRingtoneUri else settings.messageRingtoneUri
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showSoundDialogIsCall = null },
                            title = {
                                Text(if (isCallPicker) "Chọn nhạc chuông Zalux" else "Chọn âm báo tin nhắn")
                            },
                            text = {
                                androidx.compose.foundation.lazy.LazyColumn(
                                    modifier = Modifier.heightIn(max = 340.dp),
                                ) {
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
                                            androidx.compose.material3.RadioButton(
                                                selected = isSelected,
                                                onClick = null,
                                            )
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
                                androidx.compose.material3.TextButton(onClick = { showSoundDialogIsCall = null }) {
                                    Text("Xong")
                                }
                            },
                        )
                    }
                }
            }
        }

        // Appearance & Liquid Glass Section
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

                    SwitchRow(
                        title = "Hiệu ứng Liquid Glass (Kyant0)",
                        subtitle = "Khúc xạ kính lỏng ở thanh điều hướng (tắt để tiết kiệm pin hơn)",
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(liquidGlassEnabled = checked) } },
                    )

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

                    Text("Cỡ chữ tin nhắn", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            0.9f to "Nhỏ (90%)",
                            1.0f to "Mặc định",
                            1.15f to "Lớn (115%)",
                            1.3f to "Rất lớn",
                        ).forEach { (scale, label) ->
                            val active = kotlin.math.abs(settings.messageFontScale - scale) < 0.03f
                            FastCard(
                                shape = Capsule(),
                                surfaceColor = if (active) colors.accent else colors.glassElevated,
                                borderColor = if (active) colors.accent else colors.glassBorder,
                                onClick = { onUpdateSettings { it.copy(messageFontScale = scale) } },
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

        // Privacy Section
        item(key = "privacy", contentType = "privacy") {
            FastCard(shape = RoundedRectangle(22.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Tin nhắn & Quyền riêng tư",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    SwitchRow(
                        title = "Enter để gửi tin nhắn",
                        subtitle = "Nhấn phím Gửi/Enter trên bàn phím để gửi ngay",
                        checked = settings.sendOnEnter,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(sendOnEnter = v) } },
                    )
                    SwitchRow(
                        title = "Hiển thị trạng thái Đã xem",
                        subtitle = "Cho người khác biết khi bạn đã đọc tin nhắn",
                        checked = settings.displaySeen ?: true,
                        onCheckedChange = onSetDisplaySeen,
                    )
                    SwitchRow(
                        title = "Ẩn trạng thái \"Đang nhập...\"",
                        subtitle = "Không gửi trạng thái đang soạn tin cho đối phương",
                        checked = settings.hideTyping,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(hideTyping = v) } },
                    )
                    SwitchRow(
                        title = "Hiện cuộc trò chuyện đã ẩn",
                        subtitle = "Hiển thị các hội thoại đã ẩn trong danh sách",
                        checked = settings.showHiddenChats,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(showHiddenChats = checked) } },
                    )
                }
            }
        }

        // Sync & Account Actions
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
                                primary = false,
                                onClick = onSyncFull,
                            )
                            SettingsActionChip(
                                icon = Icons.Rounded.CleaningServices,
                                label = "Dọn RAM",
                                primary = false,
                                onClick = onShrinkRam,
                            )
                            SettingsActionChip(
                                icon = Icons.Rounded.CloudUpload,
                                label = "Kiểm tra cập nhật",
                                primary = false,
                                onClick = onCheckUpdate,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    SettingsActionChip(
                        icon = Icons.Rounded.Logout,
                        label = "Đăng xuất tài khoản",
                        danger = true,
                        fullWidth = true,
                        onClick = onLogout,
                    )
                }
            }
        }
    }

    if (passwordDialogOpen) {
        VaultPasswordDialog(
            title = "Đặt mật khẩu / PIN cho Vault",
            hint = "Mật khẩu giúp khôi phục Vault ngay cả khi gỡ app cài bản APK ký bằng chữ ký khác hoặc đổi sang máy mới. Để trống để dùng khoá thiết bị.",
            confirmLabel = "Lưu mật khẩu & Sao lưu",
            onDismiss = { passwordDialogOpen = false },
            onConfirm = { pass ->
                passwordDialogOpen = false
                onSetVaultPassword(pass)
            },
        )
    }

    if (restoreDialogOpen) {
        VaultPasswordDialog(
            title = "Khôi phục từ Vault",
            hint = if (vaultStatus.passwordProtected) {
                "Nhập mật khẩu Vault đã đặt để giải mã và khôi phục."
            } else {
                "Vault dùng khoá thiết bị. Để trống nếu khôi phục trên cùng máy, hoặc nhập mật khẩu nếu đã đặt."
            },
            confirmLabel = "Khôi phục ngay",
            onDismiss = { restoreDialogOpen = false },
            onConfirm = { pass ->
                restoreDialogOpen = false
                onRestoreVault(pass.takeIf { it.isNotEmpty() })
            },
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalZaluxColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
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
    FastCard(shape = RoundedRectangle(16.dp), surfaceColor = colors.glassElevated) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = colors.textPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text(currentTitle, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FastCard(shape = Capsule(), onClick = onPreview) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Thử", color = colors.textPrimary, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(6.dp))
            FastCard(shape = Capsule(), surfaceColor = colors.accent, borderColor = colors.accent, onClick = onPick) {
                Text("Chọn", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun SettingsActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            modifier = if (fullWidth) Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)
            else Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VaultPasswordDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    var pass by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(12.dp))
                        .background(colors.bgBottom.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (pass.isEmpty()) Text("Nhập mật khẩu / mã PIN...", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                    BasicTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        cursorBrush = SolidColor(colors.accent),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FastCard(shape = Capsule(), onClick = onDismiss) {
                        Text("Huỷ", color = colors.textSecondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    FastCard(shape = Capsule(), surfaceColor = colors.accent, onClick = { onConfirm(pass) }) {
                        Text(confirmLabel, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}
