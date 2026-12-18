package io.zalux.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import io.zalux.android.model.AppScreen
import io.zalux.android.model.MainTab
import io.zalux.android.ui.glass.LiquidGlassBottomTabs
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors
import io.zalux.android.viewmodel.ZaluxUiState
import io.zalux.android.viewmodel.ZaluxViewModel

@Composable
fun ZaluxRootScreen(
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
    backdrop: Backdrop,
) {
    val colors = LocalZaluxColors.current
    val glassEnabled = state.settings.liquidGlassEnabled

    Box(modifier = Modifier.fillMaxSize()) {
        when (state.screen) {
            AppScreen.Booting -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.bootError != null) {
                            Text(
                                text = state.bootError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(20.dp),
                            )
                        } else {
                            CircularProgressIndicator(color = colors.accent)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Đang khởi động Zalux...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }

            AppScreen.Login -> {
                LoginScreen(
                    qr = state.qr,
                    dp = dp,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onRefreshQr = { vm.startQr() },
                )
            }

            AppScreen.Main -> {
                val activeCall = state.call
                if (activeCall != null) {
                    CallOverlayScreen(
                        call = activeCall,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onAccept = { vm.callAccept() },
                        onDecline = { vm.callDecline() },
                        onHangup = { vm.callHangup() },
                        onToggleMute = { vm.callToggleMute() },
                        onToggleSpeaker = { vm.callToggleSpeaker() },
                    )
                } else {
                    MainAdaptiveLayout(state = state, vm = vm, dp = dp, backdrop = backdrop)
                }
            }
        }

        // Floating Toast Banner
        val toast = state.toast
        if (!toast.isNullOrBlank()) {
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                surfaceColor = colors.glassElevated,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = dp.roundTopPad + 8.dp, start = 20.dp, end = 20.dp)
                    .clickable { vm.dismissToast() },
            ) {
                Text(
                    text = toast,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun MainAdaptiveLayout(
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
    backdrop: Backdrop,
) {
    val colors = LocalZaluxColors.current
    val glassEnabled = state.settings.liquidGlassEnabled
    val selectedThread = remember(state.selectedThreadId, state.threads) {
        state.threads.find { it.id == state.selectedThreadId }
    }

    if (!dp.isTwoPane && state.selectedThreadId != null && state.activeTab == MainTab.Chats) {
        BackHandler { vm.closeThread() }
        ChatScreen(
            thread = selectedThread,
            threadId = state.selectedThreadId,
            messages = state.messages,
            loading = state.messagesLoading,
            composerText = state.composerText,
            replyTo = state.replyTo,
            actionMessage = state.actionMessage,
            lightboxUrl = state.lightboxUrl,
            typing = state.typingThreadId == state.selectedThreadId,
            showBack = true,
            dp = dp,
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            onBack = { vm.closeThread() },
            onRefresh = { vm.openThread(state.selectedThreadId) },
            onLoadOlder = { vm.loadOlderMessages() },
            onCall = {
                vm.callInvite(
                    state.selectedThreadId,
                    selectedThread?.name ?: state.selectedThreadId,
                    selectedThread?.group == true,
                )
            },
            onComposerChange = { vm.setComposerText(it) },
            onSend = { vm.sendText(it) },
            onPickAttachment = { ctx, uri -> vm.sendAttachmentUri(ctx, uri) },
            onSelectActionMsg = { vm.setActionMessage(it) },
            onSetReplyTo = { vm.setReplyTo(it) },
            onReact = { msg, em -> vm.reactToMessage(msg, em) },
            onRecall = { vm.recallMessage(it) },
            onDeleteForMe = { vm.deleteMessageForMe(it) },
            onVotePoll = { pid, oid -> vm.votePoll(pid, oid) },
            onOpenLightbox = { vm.openLightbox(it) },
        )
        return
    }

    if (dp.isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .width((dp.widthDp * 0.36f).dp.coerceIn(260.dp, 360.dp))
                    .fillMaxHeight(),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        ActiveTabContent(
                            state = state,
                            vm = vm,
                            dp = dp,
                            backdrop = backdrop,
                            bottomPadding = 76.dp,
                        )
                    }
                }
                FloatingTabDock(
                    selectedTab = state.activeTab,
                    dp = dp,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onSelectTab = { vm.selectTab(it) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val tid = state.selectedThreadId
                if (tid != null) {
                    ChatScreen(
                        thread = selectedThread,
                        threadId = tid,
                        messages = state.messages,
                        loading = state.messagesLoading,
                        composerText = state.composerText,
                        replyTo = state.replyTo,
                        actionMessage = state.actionMessage,
                        lightboxUrl = state.lightboxUrl,
                        typing = state.typingThreadId == tid,
                        showBack = false,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onBack = { vm.closeThread() },
                        onRefresh = { vm.openThread(tid) },
                        onLoadOlder = { vm.loadOlderMessages() },
                        onCall = {
                            vm.callInvite(tid, selectedThread?.name ?: tid, selectedThread?.group == true)
                        },
                        onComposerChange = { vm.setComposerText(it) },
                        onSend = { vm.sendText(it) },
                        onPickAttachment = { ctx, uri -> vm.sendAttachmentUri(ctx, uri) },
                        onSelectActionMsg = { vm.setActionMessage(it) },
                        onSetReplyTo = { vm.setReplyTo(it) },
                        onReact = { msg, em -> vm.reactToMessage(msg, em) },
                        onRecall = { vm.recallMessage(it) },
                        onDeleteForMe = { vm.deleteMessageForMe(it) },
                        onVotePoll = { pid, oid -> vm.votePoll(pid, oid) },
                        onOpenLightbox = { vm.openLightbox(it) },
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Chọn một hội thoại để bắt đầu",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
    } else {
        // Phone Portrait & Smartwatch Single Pane
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = dp.roundTopPad),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (dp.isWatch) {
                    FloatingTabDock(
                        selectedTab = state.activeTab,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onSelectTab = { vm.selectTab(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dp.horizontalPad, vertical = 4.dp),
                    )
                } else {
                    Text(
                        text = when (state.activeTab) {
                            MainTab.Chats -> "Zalux"
                            MainTab.Contacts -> "Danh bạ"
                            MainTab.Settings -> "Cài đặt"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            horizontal = dp.horizontalPad,
                            vertical = 8.dp,
                        ),
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    ActiveTabContent(
                        state = state,
                        vm = vm,
                        dp = dp,
                        backdrop = backdrop,
                        bottomPadding = if (dp.isWatch) dp.roundBottomPad + 8.dp else 78.dp,
                    )
                }
            }

            if (!dp.isWatch) {
                FloatingTabDock(
                    selectedTab = state.activeTab,
                    dp = dp,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onSelectTab = { vm.selectTab(it) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ActiveTabContent(
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
    backdrop: Backdrop,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    when (state.activeTab) {
        MainTab.Chats -> ChatListScreen(
            threads = state.threads,
            selectedThreadId = state.selectedThreadId,
            filter = state.threadFilter,
            loading = state.threadsLoading,
            error = state.threadsError,
            sync = state.sync,
            showHidden = state.settings.showHiddenChats,
            dp = dp,
            backdrop = backdrop,
            glassEnabled = state.settings.liquidGlassEnabled,
            bottomPadding = bottomPadding,
            onFilterChange = { vm.setThreadFilter(it) },
            onRefresh = { vm.refreshThreads() },
            onSelectThread = { vm.openThread(it) },
            onStartSync = { vm.startSync(false) },
            onCancelSync = { vm.cancelSync() },
        )

        MainTab.Contacts -> ContactsScreen(
            friends = state.friends,
            filter = state.friendsFilter,
            loading = state.friendsLoading,
            dp = dp,
            backdrop = backdrop,
            glassEnabled = state.settings.liquidGlassEnabled,
            bottomPadding = bottomPadding,
            onFilterChange = { vm.setFriendsFilter(it) },
            onRefresh = { vm.loadFriends(force = true) },
            onChat = { vm.openThread(it) },
            onCall = { uid, name -> vm.callInvite(uid, name, false) },
        )

        MainTab.Settings -> SettingsScreen(
            me = state.me,
            sync = state.sync,
            settings = state.settings,
            dp = dp,
            backdrop = backdrop,
            bottomPadding = bottomPadding,
            onUpdateSettings = { vm.updateSettings(it) },
            onStartSync = { vm.startSync(it) },
            onCancelSync = { vm.cancelSync() },
            onClearCache = { vm.clearMemoryCache() },
            onLogout = { vm.logout(it) },
        )
    }
}

@Composable
private fun FloatingTabDock(
    selectedTab: MainTab,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        Triple(MainTab.Chats, Icons.Rounded.ChatBubble, if (dp.isWatch) "Chat" else "Tin nhắn"),
        Triple(MainTab.Contacts, Icons.Rounded.Contacts, if (dp.isWatch) "Bạn" else "Danh bạ"),
        Triple(MainTab.Settings, Icons.Rounded.Settings, "Cài đặt"),
    )
    LiquidGlassBottomTabs(
        selectedIndex = selectedTab.ordinal,
        tabsCount = tabs.size,
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        modifier = modifier.height(if (dp.isWatch) 44.dp else 58.dp),
    ) {
        tabs.forEach { (tab, icon, label) ->
            TabDockItem(
                icon = icon,
                label = label,
                selected = selectedTab == tab,
                compact = dp.isWatch,
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun TabDockItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalZaluxColors.current
    val tint = if (selected) colors.accent else colors.textSecondary
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(if (compact) 16.dp else 20.dp),
        )
        if (!compact) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}
