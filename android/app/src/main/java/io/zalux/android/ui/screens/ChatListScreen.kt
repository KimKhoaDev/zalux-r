package io.zalux.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThreadItem
import io.zalux.android.ui.glass.LiquidGlassPillButton
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun ChatListScreen(
    threads: List<ThreadItem>,
    selectedThreadId: String?,
    filter: String,
    loading: Boolean,
    error: String?,
    sync: SyncState,
    showHidden: Boolean,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onSelectThread: (String) -> Unit,
    onStartSync: () -> Unit,
    onCancelSync: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val visibleThreads = remember(threads, filter, showHidden) {
        val q = filter.trim().lowercase()
        threads.filter { t ->
            (showHidden || !t.hidden) &&
                (q.isEmpty() || t.name.lowercase().contains(q) || t.last.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = dp.horizontalPad),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSearchField(
                value = filter,
                onValueChange = onFilterChange,
                placeholder = if (dp.isWatch) "Tìm..." else "Tìm hội thoại, tin nhắn...",
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                blurRadius = 10.dp,
                refractionHeight = 6.dp,
                refractionAmount = 14.dp,
            ) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(40.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Làm mới",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (sync.running) {
            Spacer(Modifier.height(8.dp))
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = RoundedRectangle(16f.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${sync.status.ifBlank { "Đang đồng bộ..." }} (${sync.messages} tin)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onCancelSync,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Huỷ đồng bộ",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (sync.percent.coerceIn(0, 100)) / 100f },
                        color = colors.accent,
                        trackColor = colors.accentSoft,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = RoundedRectangle(14f.dp),
                surfaceColor = colors.danger.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRefresh),
            ) {
                Text(
                    text = "Lỗi tải hội thoại: $error (chạm để thử lại)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.danger,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (visibleThreads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                LiquidGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = RoundedRectangle(22f.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(if (dp.isWatch) 14.dp else 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (loading) "Đang tải hội thoại..." else "Chưa có hội thoại nào",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Nếu bạn vừa đăng nhập, hãy đồng bộ lịch sử từ điện thoại hoặc làm mới danh sách.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassPillButton(
                                onClick = onRefresh,
                                backdrop = backdrop,
                                glassEnabled = glassEnabled,
                            ) {
                                Text("Làm mới", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                            if (!sync.running) {
                                LiquidGlassPillButton(
                                    onClick = onStartSync,
                                    backdrop = backdrop,
                                    glassEnabled = glassEnabled,
                                    tint = colors.accentSoft,
                                ) {
                                    Text("Đồng bộ", color = colors.textPrimary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding + 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 6.dp else 8.dp),
            ) {
                items(visibleThreads, key = { it.id }) { thread ->
                    ThreadRowCard(
                        thread = thread,
                        selected = thread.id == selectedThreadId,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onClick = { onSelectThread(thread.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreadRowCard(
    thread: ThreadItem,
    selected: Boolean,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val surfaceColor = if (selected) {
        colors.accent.copy(alpha = if (colors.isDark) 0.28f else 0.16f)
    } else {
        colors.glassSurface
    }

    LiquidGlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = RoundedRectangle(if (dp.isWatch) 18f.dp else 20f.dp),
        surfaceColor = surfaceColor,
        blurRadius = 10.dp,
        refractionHeight = 7.dp,
        refractionAmount = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (dp.isWatch) 10.dp else 12.dp,
                    vertical = if (dp.isWatch) 8.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZaluxAvatar(
                name = thread.name,
                avatarUrl = thread.avatar,
                size = dp.avatarSize,
                isCloud = thread.cloud,
            )
            Spacer(Modifier.width(if (dp.isWatch) 8.dp else 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (thread.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = thread.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (thread.muted) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    val ts = formatShortTime(thread.lastTs)
                    if (ts.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = ts,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = thread.last.ifBlank { if (thread.group) "Nhóm chat" else "Chạm để nhắn tin" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (thread.unread > 0) colors.textPrimary else colors.textSecondary,
                        fontWeight = if (thread.unread > 0) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (thread.unread > 0) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.unreadBadge)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (thread.unread > 99) "99+" else thread.unread.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
