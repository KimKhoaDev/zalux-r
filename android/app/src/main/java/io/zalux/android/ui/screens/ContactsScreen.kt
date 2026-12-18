package io.zalux.android.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.FriendItem
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun ContactsScreen(
    friends: List<FriendItem>,
    filter: String,
    loading: Boolean,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    bottomPadding: Dp,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onChat: (String) -> Unit,
    onCall: (String, String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val filtered = remember(friends, filter) {
        val q = filter.trim().lowercase()
        if (q.isEmpty()) friends
        else friends.filter { it.name.lowercase().contains(q) }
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
                placeholder = if (dp.isWatch) "Tìm bạn..." else "Tìm bạn bè...",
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
                IconButton(onClick = onRefresh, modifier = Modifier.size(40.dp)) {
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

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (loading) "Đang tải danh bạ..." else "Không có bạn bè phù hợp",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding + 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 6.dp else 8.dp),
            ) {
                items(filtered, key = { it.uid }) { f ->
                    LiquidGlassSurface(
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        shape = RoundedRectangle(18f.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChat(f.uid) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ZaluxAvatar(
                                name = f.name,
                                avatarUrl = f.avatar,
                                size = dp.avatarSize,
                                online = f.online,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = f.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (f.online) {
                                    Text(
                                        text = "Đang hoạt động",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onlineGreen,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onChat(f.uid) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Chat,
                                    contentDescription = "Nhắn tin",
                                    tint = colors.accent,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            IconButton(
                                onClick = { onCall(f.uid, f.name) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Gọi",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
