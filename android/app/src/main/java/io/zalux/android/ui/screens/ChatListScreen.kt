package io.zalux.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.SearchMessageResult
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThreadFilterTab
import io.zalux.android.model.ThreadItem
import io.zalux.android.model.VaultStatus
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun ChatListScreen(
    threads: List<ThreadItem>,
    filterQuery: String,
    filterTab: ThreadFilterTab,
    showHidden: Boolean,
    loading: Boolean,
    sync: SyncState,
    selectedThreadId: String?,
    searchResults: List<SearchMessageResult>,
    searchLoading: Boolean,
    vaultStatus: VaultStatus,
    migrationBannerDismissed: Boolean,
    dp: DisplayProfile,
    topContentPadding: androidx.compose.ui.unit.Dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onFilterChange: (String) -> Unit,
    onFilterTabChange: (ThreadFilterTab) -> Unit,
    onSelectThread: (String) -> Unit,
    onTogglePin: (ThreadItem) -> Unit,
    onToggleMute: (ThreadItem) -> Unit,
    onToggleHidden: (ThreadItem) -> Unit,
    onRefresh: () -> Unit,
    onStartSync: () -> Unit,
    onSearchMessages: (String) -> Unit,
    onGrantStorageMigrate: () -> Unit,
    onDismissMigrationBanner: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    var searchExpanded by remember { mutableStateOf(false) }
    var menuThread by remember { mutableStateOf<ThreadItem?>(null) }

    val filtered = remember(threads, filterQuery, filterTab, showHidden) {
        val q = filterQuery.trim().lowercase()
        threads.filter { t ->
            (showHidden || !t.hidden) &&
                when (filterTab) {
                    ThreadFilterTab.All -> true
                    ThreadFilterTab.Unread -> t.unread > 0
                    ThreadFilterTab.Groups -> t.group
                } &&
                (q.isEmpty() || t.name.lowercase().contains(q) || t.last.lowercase().contains(q))
        }
    }

    val threadNames = remember(threads) { threads.associate { it.id to it.name } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = dp.horizontalPad,
            end = dp.horizontalPad,
            top = topContentPadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 6.dp else 8.dp),
    ) {
        if (!dp.isWatch || searchExpanded) {
            item(key = "filter_header", contentType = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FastCard(
                            shape = Capsule(),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (filterQuery.isEmpty()) {
                                        Text(
                                            "Tìm trò chuyện & tin nhắn...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                    BasicTextField(
                                        value = filterQuery,
                                        onValueChange = {
                                            onFilterChange(it)
                                            onSearchMessages(it)
                                        },
                                        singleLine = true,
                                        cursorBrush = SolidColor(colors.accent),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (filterQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            onFilterChange("")
                                            onSearchMessages("")
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Rounded.Close, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        if (!dp.isWatch) {
                            FastCard(
                                shape = CircleShape,
                                onClick = onRefresh,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Refresh, "Làm mới", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val tabs = listOf(
                            ThreadFilterTab.All to "Tất cả",
                            ThreadFilterTab.Unread to "Chưa đọc",
                            ThreadFilterTab.Groups to "Nhóm",
                        )
                        tabs.forEach { (tab, label) ->
                            val active = filterTab == tab
                            FastCard(
                                shape = Capsule(),
                                surfaceColor = if (active) colors.accent else colors.glassSurface,
                                borderColor = if (active) colors.accent else colors.glassBorder,
                                onClick = { onFilterTabChange(tab) },
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) Color.White else colors.textSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "watch_tools", contentType = "watch_tools") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FastCard(
                        shape = Capsule(),
                        onClick = { searchExpanded = true },
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) {
                        Row(
                            Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tìm", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                        }
                    }
                    FastCard(
                        shape = Capsule(),
                        onClick = onRefresh,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Refresh, null, tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        if (!dp.isWatch && !migrationBannerDismissed && vaultStatus.hasUnmigratedLocalData && !vaultStatus.hasPermission) {
            item(key = "vault_migrate_banner", contentType = "vault_banner") {
                FastCard(
                    shape = RoundedRectangle(18.dp),
                    surfaceColor = colors.accentSoft.copy(alpha = 0.78f),
                    borderColor = colors.accent.copy(alpha = 0.45f),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lock, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Di chuyển dữ liệu ra ngoài Android/data",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissMigrationBanner, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            "Cấp quyền bộ nhớ để Zalux tự động đóng gói Vault mã hoá vào Documents/Zalux (giữ nguyên phiên & lịch sử chat khi gỡ cài lại).",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        FastCard(
                            shape = Capsule(),
                            surfaceColor = colors.accent,
                            borderColor = colors.accent,
                            onClick = onGrantStorageMigrate,
                        ) {
                            Text(
                                "Cấp quyền & Tự động di chuyển",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (sync.running) {
            item(key = "sync_bar", contentType = "sync_bar") {
                FastCard(shape = RoundedRectangle(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Sync, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = sync.status.ifBlank { "Đang đồng bộ (${sync.messages} tin)..." },
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (sync.percent.coerceIn(0, 100) / 100f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(Capsule()),
                            color = colors.accent,
                        )
                    }
                }
            }
        }

        if (loading && filtered.isEmpty()) {
            item(key = "loading", contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
            }
        } else if (filtered.isEmpty() && filterQuery.isBlank()) {
            item(key = "empty", contentType = "empty") {
                FastCard(shape = RoundedRectangle(20.dp)) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "Chưa có cuộc trò chuyện",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        FastCard(
                            shape = Capsule(),
                            surfaceColor = colors.accent,
                            borderColor = colors.accent,
                            onClick = onStartSync,
                        ) {
                            Text(
                                "Đồng bộ tin nhắn",
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        items(
            items = filtered,
            key = { "thread_${it.id}" },
            contentType = { "thread_row" },
        ) { thread ->
            ThreadRowItem(
                thread = thread,
                selected = thread.id == selectedThreadId,
                dp = dp,
                onClick = { onSelectThread(thread.id) },
                onLongClick = { menuThread = thread },
            )
        }

        if (filterQuery.trim().length >= 2) {
            item(key = "search_header", contentType = "search_header") {
                Text(
                    text = if (searchLoading) "Đang tìm tin nhắn..." else "Tin nhắn khớp (${searchResults.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
            items(
                items = searchResults,
                key = { "sr_${it.threadId}_${it.msgId}_${it.ts}" },
                contentType = { "search_row" },
            ) { res ->
                FastCard(
                    shape = RoundedRectangle(16.dp),
                    onClick = { onSelectThread(res.threadId) },
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = threadNames[res.threadId] ?: res.sender.ifBlank { res.threadId },
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatShortTime(res.ts),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = res.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    menuThread?.let { t ->
        Dialog(onDismissRequest = { menuThread = null }) {
            FastCard(
                shape = RoundedRectangle(24.dp),
                surfaceColor = colors.glassElevated,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        t.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FastCard(
                        shape = RoundedRectangle(14.dp),
                        onClick = {
                            onTogglePin(t)
                            menuThread = null
                        },
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PushPin, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (t.pinned) "Bỏ ghim hội thoại" else "Ghim hội thoại", color = colors.textPrimary)
                        }
                    }
                    FastCard(
                        shape = RoundedRectangle(14.dp),
                        onClick = {
                            onToggleMute(t)
                            menuThread = null
                        },
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.NotificationsOff, null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (t.muted) "Bật lại thông báo" else "Tắt thông báo", color = colors.textPrimary)
                        }
                    }
                    FastCard(
                        shape = RoundedRectangle(14.dp),
                        onClick = {
                            onToggleHidden(t)
                            menuThread = null
                        },
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (t.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(if (t.hidden) "Bỏ ẩn trò chuyện" else "Ẩn trò chuyện", color = colors.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadRowItem(
    thread: ThreadItem,
    selected: Boolean,
    dp: DisplayProfile,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val fill = if (selected) colors.accentSoft.copy(alpha = 0.72f) else colors.glassSurface
    val border = if (selected) colors.accent else colors.glassBorder

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(if (dp.isWatch) 18.dp else 20.dp))
            .background(fill)
            .border(0.6.dp, border, RoundedRectangle(if (dp.isWatch) 18.dp else 20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (dp.isWatch) 10.dp else 12.dp, vertical = if (dp.isWatch) 9.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZaluxAvatar(
                name = thread.name,
                avatarUrl = thread.avatar,
                size = dp.avatarSize,
                isCloud = thread.cloud,
            )
            Spacer(Modifier.width(if (dp.isWatch) 9.dp else 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (thread.pinned) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    if (thread.muted) {
                        Icon(
                            Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = thread.name,
                        style = if (dp.isWatch) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        fontWeight = if (thread.unread > 0) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatShortTime(thread.lastTs),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (thread.unread > 0) colors.accent else colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = thread.last.ifBlank { "Chưa có tin nhắn" },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (thread.unread > 0) colors.textPrimary else colors.textSecondary,
                        fontWeight = if (thread.unread > 0) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (thread.unread > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (thread.muted) colors.textSecondary else colors.unreadBadge)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (thread.unread > 99) "99+" else thread.unread.toString(),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else if (!dp.isWatch) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Tuỳ chọn",
                            tint = colors.textSecondary.copy(alpha = 0.7f),
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onLongClick),
                        )
                    }
                }
            }
        }
    }
}
