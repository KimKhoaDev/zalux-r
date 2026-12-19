package io.zalux.android.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import io.zalux.android.bridge.ZaloBridge
import io.zalux.android.model.AppScreen
import io.zalux.android.model.MainTab
import io.zalux.android.storage.VaultStorage
import io.zalux.android.ui.glass.FloatingGlassSurface
import io.zalux.android.ui.glass.LiquidBottomTab
import io.zalux.android.ui.glass.LiquidBottomTabs
import io.zalux.android.ui.glass.LiquidGlassStage
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors
import io.zalux.android.viewmodel.ZaluxUiState
import io.zalux.android.viewmodel.ZaluxViewModel

@Composable
fun ZaluxRootScreen(
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current
    val glassEnabled = state.settings.liquidGlassEnabled
    val activeThread = state.threads.find { it.id == state.selectedThreadId }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        vm.refreshPermissionAndVaultStatus()
    }

    val manageStorageSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        vm.refreshPermissionAndVaultStatus()
    }

    val legacyWriteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        vm.refreshPermissionAndVaultStatus()
    }

    val requestStoragePermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = VaultStorage.openManageStorageIntent(context)
            if (intent != null) {
                manageStorageSettingsLauncher.launch(intent)
            }
        } else {
            legacyWriteLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    var askedNotifOnce by remember { mutableStateOf(false) }
    LaunchedEffect(state.screen) {
        if (state.screen == AppScreen.Main &&
            !askedNotifOnce &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !state.hasNotificationPermission
        ) {
            askedNotifOnce = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (state.screen != AppScreen.Main) {
        LiquidGlassStage(
            glassEnabled = glassEnabled,
            scrollableContent = {},
            floatingOverlay = { backdrop ->
                when (state.screen) {
                    AppScreen.Booting -> BootingScreen(dp, backdrop, glassEnabled, state.bootError)
                    AppScreen.VaultUnlock -> VaultUnlockScreen(
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        busy = state.vaultBusy,
                        error = state.vaultUnlockError,
                        onUnlock = { vm.unlockVault(it) },
                        onSkip = { vm.skipVaultUnlock() },
                    )
                    AppScreen.Login -> LoginScreen(
                        qr = state.qr,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onRefreshQr = { vm.startQr() },
                        onSaveQr = { b64 -> vm.saveQrPhoto(b64) },
                        onEnterDemo = { vm.enterDemoMode() },
                    )
                    AppScreen.Main -> Unit
                }
                ToastBanner(state.toast, dp, backdrop, glassEnabled) { vm.dismissToast() }
            },
        )
        return
    }

    // Two-pane tablet layout vs single-pane phone/watch
    if (!dp.isTwoPane && activeThread != null) {
        BackHandler {
            vm.closeThread()
        }
        Box(Modifier.fillMaxSize()) {
            ChatScreen(
                thread = activeThread,
                state = state,
                vm = vm,
                dp = dp,
                showBackButton = true,
                onBack = { vm.closeThread() },
            )
            state.call?.let { call ->
                LiquidGlassStage(
                    glassEnabled = glassEnabled,
                    scrollableContent = {},
                    floatingOverlay = { backdrop ->
                        CallOverlayScreen(
                            call = call,
                            dp = dp,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            onAccept = { vm.callAccept() },
                            onDecline = { vm.callDecline() },
                            onHangup = { vm.callHangup() },
                            onToggleMute = { vm.callToggleMute() },
                            onToggleSpeaker = { vm.callToggleSpeaker() },
                            onToggleCamera = { vm.callToggleCamera() },
                            onSwitchCamera = { vm.callSwitchCamera() },
                            showScreenShare = !state.settings.classicMode,
                            onDeclineWithReply = if (state.settings.classicMode) null else { reply ->
                                vm.callDeclineWithReply(call.peerId, reply)
                            },
                        )
                    },
                )
            }
            if (state.toast != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(Capsule())
                            .background(colors.glassElevated)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Text(state.toast, color = colors.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        return
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockHeight = if (dp.isWatch) 38.dp else 58.dp
    val headerTopPad = statusTop + dp.roundTopPad + 8.dp
    val contentTopPad = headerTopPad + (if (dp.isWatch) 48.dp else 56.dp)
    val contentBottomPad = navBottom + dp.roundBottomPad + dockHeight + (if (dp.isWatch) 6.dp else 20.dp)

    val totalUnread = remember(state.threads) {
        state.threads.count { it.unread > 0 && !it.hidden && !it.muted }
    }

    if (dp.isTwoPane) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(340.dp).fillMaxHeight()) {
                HomeTabsStage(
                    state = state,
                    vm = vm,
                    dp = dp,
                    headerTopPad = headerTopPad,
                    contentTopPad = contentTopPad,
                    contentBottomPad = contentBottomPad,
                    navBottom = navBottom,
                    dockHeight = dockHeight,
                    totalUnread = totalUnread,
                    onRequestStoragePermission = requestStoragePermission,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (activeThread != null) {
                    ChatScreen(
                        thread = activeThread,
                        state = state,
                        vm = vm,
                        dp = dp,
                        showBackButton = false,
                        onBack = {},
                    )
                } else {
                    LiquidGlassStage(
                        glassEnabled = glassEnabled,
                        scrollableContent = {},
                        floatingOverlay = { backdrop ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                FloatingGlassSurface(
                                    backdrop = backdrop,
                                    glassEnabled = glassEnabled,
                                ) {
                                    Text(
                                        "Chọn một cuộc trò chuyện để bắt đầu",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    } else {
        HomeTabsStage(
            state = state,
            vm = vm,
            dp = dp,
            headerTopPad = headerTopPad,
            contentTopPad = contentTopPad,
            contentBottomPad = contentBottomPad,
            navBottom = navBottom,
            dockHeight = dockHeight,
            totalUnread = totalUnread,
            onRequestStoragePermission = requestStoragePermission,
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }

    if (state.call != null) {
        LiquidGlassStage(
            glassEnabled = glassEnabled,
            scrollableContent = {},
            floatingOverlay = { backdrop ->
                CallOverlayScreen(
                    call = state.call,
                    dp = dp,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onAccept = { vm.callAccept() },
                    onDecline = { vm.callDecline() },
                    onHangup = { vm.callHangup() },
                    onToggleMute = { vm.callToggleMute() },
                    onToggleSpeaker = { vm.callToggleSpeaker() },
                    onToggleCamera = { vm.callToggleCamera() },
                    onSwitchCamera = { vm.callSwitchCamera() },
                )
            },
        )
    }
}

@Composable
private fun HomeTabsStage(
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
    headerTopPad: androidx.compose.ui.unit.Dp,
    contentTopPad: androidx.compose.ui.unit.Dp,
    contentBottomPad: androidx.compose.ui.unit.Dp,
    navBottom: androidx.compose.ui.unit.Dp,
    dockHeight: androidx.compose.ui.unit.Dp,
    totalUnread: Int,
    onRequestStoragePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val glassEnabled = state.settings.liquidGlassEnabled
    val selectedTabIndex = MainTab.entries.indexOf(state.activeTab).coerceAtLeast(0)

    LiquidGlassStage(
        glassEnabled = glassEnabled,
        scrollableContent = {
            when (state.activeTab) {
                MainTab.Chats -> ChatListScreen(
                    threads = state.threads,
                    filterQuery = state.threadFilter,
                    filterTab = state.threadFilterTab,
                    showHidden = state.settings.showHiddenChats,
                    loading = state.threadsLoading,
                    sync = state.sync,
                    selectedThreadId = state.selectedThreadId,
                    searchResults = state.searchResults,
                    searchLoading = state.searchLoading,
                    vaultStatus = state.vaultStatus,
                    migrationBannerDismissed = state.vaultMigrationBannerDismissed,
                    dp = dp,
                    topContentPadding = contentTopPad,
                    bottomContentPadding = contentBottomPad,
                    onFilterChange = { vm.setThreadFilter(it) },
                    onFilterTabChange = { vm.setThreadFilterTab(it) },
                    onSelectThread = { vm.openThread(it) },
                    onTogglePin = { vm.togglePinThread(it) },
                    onToggleMute = { vm.toggleMuteThread(it) },
                    onToggleHidden = { vm.toggleHiddenThread(it) },
                    onRefresh = { vm.refreshThreads() },
                    onStartSync = { vm.startSync(full = false) },
                    onSearchMessages = { vm.updateSearchQuery(it, "") },
                    onGrantStorageMigrate = onRequestStoragePermission,
                    onDismissMigrationBanner = { vm.dismissMigrationBanner() },
                )
                MainTab.Contacts -> ContactsScreen(
                    friends = state.friends,
                    friendRequests = state.friendRequests,
                    phoneLookupResult = state.phoneLookupResult,
                    phoneLookupError = state.phoneLookupError,
                    filterQuery = state.friendsFilter,
                    loading = state.friendsLoading,
                    dp = dp,
                    topContentPadding = contentTopPad,
                    bottomContentPadding = contentBottomPad,
                    onFilterChange = { vm.setFriendsFilter(it) },
                    onOpenChat = { uid -> vm.openThread(uid) },
                    onCall = { f -> vm.callInvite(f.uid, f.name, isGroup = false) },
                    onOpenProfile = { uid -> vm.openUserProfile(uid) },
                    onRefresh = {
                        vm.loadFriends(force = true)
                        vm.loadFriendRequests()
                    },
                    onLookupPhone = { vm.lookupPhone(it) },
                    onClearPhoneLookup = { vm.clearPhoneLookup() },
                    onSendFriendRequest = { uid -> vm.sendFriendRequest(uid) },
                    onAcceptRequest = { fid -> vm.acceptFriendRequest(fid) },
                    onRejectRequest = { fid -> vm.rejectFriendRequest(fid) },
                )
                MainTab.Settings -> SettingsScreen(
                    me = state.me,
                    settings = state.settings,
                    sync = state.sync,
                    vaultStatus = state.vaultStatus,
                    vaultBusy = state.vaultBusy,
                    hasNotificationPermission = state.hasNotificationPermission,
                    dp = dp,
                    topContentPadding = contentTopPad,
                    bottomContentPadding = contentBottomPad,
                    onUpdateSettings = { vm.updateSettings(it) },
                    onSetDisplaySeen = { vm.setDisplaySeen(it) },
                    onGrantStoragePermission = onRequestStoragePermission,
                    onExportVault = { vm.exportVaultNow(null) },
                    onSetVaultPassword = { vm.setVaultPasswordAndBackup(it) },
                    onRestoreVault = { vm.unlockVault(it) },
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onPreviewRingtone = { uri, isCall -> vm.previewSound(uri, isCall) },
                    onSyncQuick = { vm.startSync(full = false) },
                    onSyncFull = { vm.startSync(full = true) },
                    onSyncCancel = { vm.cancelSync() },
                    onCheckUpdate = { vm.checkForUpdates(manual = true) },
                    onDownloadUpdate = { vm.downloadAndInstallUpdate() },
                    updateInfo = state.updateInfo,
                    updateChecking = state.updateChecking,
                    updateDownloading = state.updateDownloading,
                    updateProgress = state.updateProgress,
                    onShrinkRam = {
                        ZaloBridge.nativeShrinkMemory()
                        vm.showToast("Đã giải phóng bộ nhớ đệm")
                    },
                    onLogout = { vm.logout(wipe = true) },
                )
            }
        },
        floatingOverlay = { backdrop ->
            // Progressive Blur / Fade Top Overlay with integrated Search on Chats tab
            val headerTitle = when (state.activeTab) {
                MainTab.Chats -> "Tin nhắn"
                MainTab.Contacts -> "Danh bạ"
                MainTab.Settings -> "Cài đặt"
            }
            val topFadeBrush = remember(colors.bgTop) {
                Brush.verticalGradient(
                    colors = listOf(
                        colors.bgTop.copy(alpha = 0.94f),
                        colors.bgTop.copy(alpha = 0.72f),
                        Color.Transparent,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(topFadeBrush)
                    .statusBarsPadding()
                    .padding(
                        top = dp.roundTopPad + 8.dp,
                        bottom = 14.dp,
                        start = dp.horizontalPad,
                        end = dp.horizontalPad,
                    ),
            ) {
                if (state.activeTab == MainTab.Chats) {
                    FloatingGlassSurface(
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        shape = Capsule(),
                        blurRadius = 10.dp,
                        refractionHeight = 8.dp,
                        refractionAmount = 10.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = if (dp.isWatch) 6.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Tìm kiếm",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (state.threadFilter.isEmpty()) {
                                    Text(
                                        text = if (dp.isWatch) "Tìm kiếm..." else "Tìm kiếm trò chuyện, tin nhắn...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = state.threadFilter,
                                    onValueChange = {
                                        vm.setThreadFilter(it)
                                        vm.updateSearchQuery(it, "")
                                    },
                                    singleLine = true,
                                    cursorBrush = SolidColor(colors.accent),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (state.threadFilter.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        vm.setThreadFilter("")
                                        vm.updateSearchQuery("", "")
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Xoá",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                            } else if (totalUnread > 0 && !dp.isWatch) {
                                Box(
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .background(colors.unreadBadge)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "$totalUnread mới",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            ZaluxAvatar(
                                name = state.me.name.ifBlank { "Z" },
                                avatarUrl = state.me.avatar,
                                size = if (dp.isWatch) 26.dp else 30.dp,
                                onClick = { vm.setActiveTab(MainTab.Settings) },
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = if (dp.isWatch) 4.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = headerTitle,
                            style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        ZaluxAvatar(
                            name = state.me.name.ifBlank { "Z" },
                            avatarUrl = state.me.avatar,
                            size = if (dp.isWatch) 26.dp else 30.dp,
                            onClick = { vm.setActiveTab(MainTab.Settings) },
                        )
                    }
                }
            }

            // Bottom navigation tabs: flush/docked on smartwatch, floating LiquidBottomTabs on phone/tablet
            val tabs = remember {
                listOf(
                    Triple(MainTab.Chats, Icons.Rounded.ChatBubble, "Tin nhắn"),
                    Triple(MainTab.Contacts, Icons.Rounded.Contacts, "Danh bạ"),
                    Triple(MainTab.Settings, Icons.Rounded.Settings, "Cài đặt"),
                )
            }
            if (dp.isWatch) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(if (colors.isDark) Color(0xF20D1322) else Color(0xF5FFFFFF))
                        .padding(bottom = navBottom + dp.roundBottomPad),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.glassBorder.copy(alpha = 0.6f)),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(dockHeight),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabs.forEach { (tab, icon, label) ->
                            val active = state.activeTab == tab
                            val fg = if (active) colors.accent else colors.textPrimary.copy(alpha = 0.62f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { vm.setActiveTab(tab) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .then(
                                            if (active) Modifier.background(colors.accent.copy(alpha = 0.18f))
                                            else Modifier
                                        )
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            tint = fg,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        if (tab == MainTab.Chats && totalUnread > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.unreadBadge),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            bottom = navBottom + dp.roundBottomPad + 10.dp,
                        )
                        .widthIn(max = 360.dp),
                ) {
                    LiquidBottomTabs(
                        selectedTabIndex = { selectedTabIndex },
                        onTabSelected = { idx ->
                            MainTab.entries.getOrNull(idx)?.let { vm.setActiveTab(it) }
                        },
                        backdrop = backdrop,
                        tabsCount = 3,
                        height = dockHeight,
                        glassEnabled = glassEnabled,
                        isDarkTheme = colors.isDark,
                    ) {
                        tabs.forEach { (tab, icon, label) ->
                            val active = state.activeTab == tab
                            val fg = if (active) colors.accent else colors.textPrimary.copy(alpha = 0.76f)
                            LiquidBottomTab(onClick = { vm.setActiveTab(tab) }) {
                                Box {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = fg,
                                        modifier = Modifier.size(21.dp),
                                    )
                                    if (tab == MainTab.Chats && totalUnread > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(colors.unreadBadge),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = label,
                                    color = fg,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            state.userProfileDialog?.let { prof ->
                UserProfileDialog(
                    prof = prof,
                    onDismiss = { vm.dismissUserProfile() },
                    onChat = {
                        vm.dismissUserProfile()
                        vm.openThread(prof.uid)
                    },
                    onCall = {
                        vm.dismissUserProfile()
                        vm.callInvite(prof.uid, prof.name, isGroup = false)
                    },
                    onAddFriend = { vm.sendFriendRequest(prof.uid) },
                )
            }

            state.updateInfo?.let { upd ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { vm.dismissUpdateDialog() },
                    title = { Text("Có bản cập nhật mới (${upd.tag})") },
                    text = {
                        androidx.compose.foundation.layout.Column {
                            if (upd.notes.isNotBlank()) {
                                Text(
                                    text = upd.notes.take(360),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            if (state.updateDownloading) {
                                Text(
                                    text = "Đang tải APK: ${state.updateProgress}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                )
                                Spacer(Modifier.height(6.dp))
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { state.updateProgress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            enabled = !state.updateDownloading,
                            onClick = { vm.downloadAndInstallUpdate() },
                        ) {
                            Text(if (state.updateDownloading) "Đang tải..." else "Cập nhật ngay")
                        }
                    },
                    dismissButton = {
                        if (!state.updateDownloading) {
                            androidx.compose.material3.TextButton(onClick = { vm.dismissUpdateDialog() }) {
                                Text("Để sau")
                            }
                        }
                    },
                )
            }

            ToastBanner(state.toast, dp, backdrop, glassEnabled) { vm.dismissToast() }
        },
    )
}

@Composable
private fun ToastBanner(
    toast: String?,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    if (toast == null) return
    val colors = LocalZaluxColors.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                bottom = navBottom + dp.roundBottomPad + (if (dp.isWatch) 64.dp else 86.dp),
                start = 20.dp,
                end = 20.dp,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .clip(Capsule())
                .background(if (colors.isDark) Color(0xEB1B263B) else Color(0xEB111827))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Text(
                text = toast,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
