package io.zalux.android.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.FriendItem
import io.zalux.android.model.FriendRequestItem
import io.zalux.android.model.UserProfileData
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun ContactsScreen(
    friends: List<FriendItem>,
    friendRequests: List<FriendRequestItem>,
    phoneLookupResult: UserProfileData?,
    phoneLookupError: String?,
    filterQuery: String,
    loading: Boolean,
    dp: DisplayProfile,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onFilterChange: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onCall: (FriendItem) -> Unit,
    onOpenProfile: (String) -> Unit,
    onRefresh: () -> Unit,
    onLookupPhone: (String) -> Unit,
    onClearPhoneLookup: () -> Unit,
    onSendFriendRequest: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onRejectRequest: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    var addPhoneOpen by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }

    val filtered = remember(friends, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) friends
        else friends.filter { it.name.lowercase().contains(q) || it.uid.contains(q) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = dp.horizontalPad,
            end = dp.horizontalPad,
            top = topContentPadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "contacts_top", contentType = "header") {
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
                            Icon(Icons.Rounded.Search, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (filterQuery.isEmpty()) {
                                    Text(
                                        "Tìm bạn bè...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                    )
                                }
                                BasicTextField(
                                    value = filterQuery,
                                    onValueChange = onFilterChange,
                                    singleLine = true,
                                    cursorBrush = SolidColor(colors.accent),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (filterQuery.isNotEmpty()) {
                                IconButton(onClick = { onFilterChange("") }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    FastCard(
                        shape = CircleShape,
                        surfaceColor = if (addPhoneOpen) colors.accent else colors.glassSurface,
                        onClick = {
                            addPhoneOpen = !addPhoneOpen
                            if (!addPhoneOpen) onClearPhoneLookup()
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PersonAdd,
                                "Thêm bạn",
                                tint = if (addPhoneOpen) Color.White else colors.textPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    FastCard(
                        shape = CircleShape,
                        onClick = onRefresh,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Refresh, "Làm mới", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                        }
                    }
                }

                if (addPhoneOpen) {
                    FastCard(shape = RoundedRectangle(18.dp)) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "Tìm & kết bạn theo số điện thoại",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(colors.bgBottom.copy(alpha = 0.45f), Capsule())
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    if (phoneInput.isEmpty()) {
                                        Text("Nhập số điện thoại...", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                                    }
                                    BasicTextField(
                                        value = phoneInput,
                                        onValueChange = { phoneInput = it },
                                        singleLine = true,
                                        cursorBrush = SolidColor(colors.accent),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                FastCard(
                                    shape = Capsule(),
                                    surfaceColor = colors.accent,
                                    borderColor = colors.accent,
                                    onClick = { onLookupPhone(phoneInput) },
                                ) {
                                    Text(
                                        "Tìm",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                    )
                                }
                            }
                            if (phoneLookupError != null) {
                                Text(phoneLookupError, color = colors.danger, style = MaterialTheme.typography.bodySmall)
                            }
                            phoneLookupResult?.let { prof ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ZaluxAvatar(prof.name, prof.avatar, 38.dp, online = prof.online)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(prof.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                                        if (prof.phone.isNotBlank()) {
                                            Text(prof.phone, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    FastCard(
                                        shape = Capsule(),
                                        surfaceColor = colors.accent,
                                        onClick = { onSendFriendRequest(prof.uid) },
                                    ) {
                                        Text(
                                            "Kết bạn",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val incomingReqs = friendRequests.filter { it.incoming }
        if (incomingReqs.isNotEmpty()) {
            item(key = "req_header", contentType = "section_header") {
                Text(
                    "Lời mời kết bạn (${incomingReqs.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            items(
                items = incomingReqs,
                key = { "freq_${it.uid}" },
                contentType = { "friend_request" },
            ) { req ->
                FastCard(shape = RoundedRectangle(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ZaluxAvatar(req.name, req.avatar, dp.avatarSize)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(req.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (req.msg.isNotBlank()) {
                                Text(req.msg, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        IconButton(onClick = { onRejectRequest(req.uid) }) {
                            Icon(Icons.Rounded.Close, "Từ chối", tint = colors.danger)
                        }
                        IconButton(onClick = { onAcceptRequest(req.uid) }) {
                            Icon(Icons.Rounded.Check, "Đồng ý", tint = colors.onlineGreen)
                        }
                    }
                }
            }
        }

        item(key = "friends_count", contentType = "section_header") {
            Text(
                "Bạn bè (${filtered.size})",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        if (loading && friends.isEmpty()) {
            item(key = "friends_loading", contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    ZaluxLoadingLogo(size = if (dp.isWatch) 44.dp else 60.dp)
                }
            }
        }

        items(
            items = filtered,
            key = { "fr_${it.uid}" },
            contentType = { "friend_row" },
        ) { f ->
            FastCard(
                shape = RoundedRectangle(if (dp.isWatch) 18.dp else 20.dp),
                onClick = { onOpenChat(f.uid) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZaluxAvatar(
                        name = f.name,
                        avatarUrl = f.avatar,
                        size = dp.avatarSize,
                        online = f.online,
                        onClick = { onOpenProfile(f.uid) },
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = f.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (f.status.isNotBlank() || f.online) {
                            Text(
                                text = f.status.ifBlank { "Đang hoạt động" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (f.online) colors.onlineGreen else colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!dp.isWatch) {
                        IconButton(onClick = { onCall(f) }) {
                            Icon(Icons.Rounded.Call, "Gọi", tint = colors.accent)
                        }
                    }
                }
            }
        }
    }
}
