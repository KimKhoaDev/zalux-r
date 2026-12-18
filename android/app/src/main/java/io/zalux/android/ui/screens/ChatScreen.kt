package io.zalux.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.MessageItem
import io.zalux.android.model.ThreadItem
import io.zalux.android.ui.glass.LiquidGlassPillButton
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun ChatScreen(
    thread: ThreadItem?,
    threadId: String,
    messages: List<MessageItem>,
    loading: Boolean,
    composerText: String,
    replyTo: MessageItem?,
    actionMessage: MessageItem?,
    lightboxUrl: String?,
    typing: Boolean,
    showBack: Boolean,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit,
    onCall: () -> Unit,
    onComposerChange: (String) -> Unit,
    onSend: (String?) -> Unit,
    onPickAttachment: (android.content.Context, android.net.Uri) -> Unit,
    onSelectActionMsg: (MessageItem?) -> Unit,
    onSetReplyTo: (MessageItem?) -> Unit,
    onReact: (MessageItem, String) -> Unit,
    onRecall: (MessageItem) -> Unit,
    onDeleteForMe: (MessageItem) -> Unit,
    onVotePoll: (Long, Long) -> Unit,
    onOpenLightbox: (String?) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            onPickAttachment(context, uri)
        }
    }

    LaunchedEffect(threadId, messages.size) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    top = dp.roundTopPad,
                    bottom = dp.roundBottomPad,
                ),
        ) {
            // Top Liquid Glass Header
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                surfaceColor = colors.glassElevated,
                blurRadius = 14.dp,
                refractionHeight = 10.dp,
                refractionAmount = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dp.horizontalPad, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showBack) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Quay lại",
                                tint = colors.textPrimary,
                            )
                        }
                    }
                    ZaluxAvatar(
                        name = thread?.name ?: threadId,
                        avatarUrl = thread?.avatar ?: "",
                        size = if (dp.isWatch) 30.dp else 36.dp,
                        isCloud = thread?.cloud == true,
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = thread?.name?.ifBlank { threadId } ?: threadId,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (typing) {
                            Text(
                                text = "Đang nhập...",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                            )
                        } else if (thread?.group == true) {
                            Text(
                                text = "Nhóm chat",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                    if (thread?.cloud != true) {
                        IconButton(onClick = onCall, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Gọi thoại",
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Làm mới",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }

            // Messages List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = dp.horizontalPad,
                    vertical = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (messages.isNotEmpty()) {
                    item(key = "load_older") {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextButton(onClick = onLoadOlder) {
                                Text(
                                    text = "Tải tin cũ hơn",
                                    color = colors.accent,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                } else if (!loading) {
                    item(key = "empty_chat") {
                        Box(
                            modifier = Modifier
                                .fillParentMaxHeight(0.75f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Chưa có tin nhắn nào",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textSecondary,
                                )
                                Spacer(Modifier.height(6.dp))
                                TextButton(onClick = onRefresh) {
                                    Text("Đồng bộ lịch sử", color = colors.accent)
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.stableKey }) { msg ->
                    MessageBubbleRow(
                        msg = msg,
                        isGroup = thread?.group == true,
                        dp = dp,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        onLongOrTap = { onSelectActionMsg(msg) },
                        onVotePoll = onVotePoll,
                        onPhotoClick = { url -> onOpenLightbox(url) },
                    )
                }
            }

            // Selected message action bar
            if (actionMessage != null) {
                LiquidGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = RoundedRectangle(18f.dp),
                    surfaceColor = colors.glassElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dp.horizontalPad, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("❤️", "👍", "😂", "😮", "😢", "😡").forEach { em ->
                                Text(
                                    text = em,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .clickable { onReact(actionMessage, em) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ActionChip("Trả lời") { onSetReplyTo(actionMessage) }
                            if (actionMessage.text.isNotBlank()) {
                                ActionChip("Sao chép") {
                                    clipboard.setText(AnnotatedString(actionMessage.text))
                                    onSelectActionMsg(null)
                                }
                            }
                            if (actionMessage.fromMe && !actionMessage.recalled) {
                                ActionChip("Thu hồi", color = colors.danger) {
                                    onRecall(actionMessage)
                                }
                            }
                            ActionChip("Xoá phía tôi", color = colors.danger) {
                                onDeleteForMe(actionMessage)
                            }
                            ActionChip("Đóng") { onSelectActionMsg(null) }
                        }
                    }
                }
            }

            // Reply preview banner
            if (replyTo != null) {
                LiquidGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = RoundedRectangle(14f.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dp.horizontalPad, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trả lời ${replyTo.sender.ifBlank { "tin nhắn" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                            )
                            Text(
                                text = replyTo.text,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onSetReplyTo(null) }, modifier = Modifier.size(24.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Huỷ trả lời",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Watch quick replies
            if (dp.isWatch) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = dp.horizontalPad, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("Ok", "Đang bận", "Gọi lại sau", "👍", "❤️").forEach { chip ->
                        LiquidGlassSurface(
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            shape = Capsule(),
                            modifier = Modifier.clickable { onSend(chip) },
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            // Floating Liquid Glass Composer
            LiquidGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                surfaceColor = colors.glassElevated,
                blurRadius = 14.dp,
                refractionHeight = 10.dp,
                refractionAmount = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dp.horizontalPad, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!dp.isWatch) {
                        IconButton(
                            onClick = { fileLauncher.launch("*/*") },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Đính kèm",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp, max = 110.dp)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (composerText.isEmpty()) {
                            Text(
                                text = "Nhắn tin...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textSecondary,
                            )
                        }
                        BasicTextField(
                            value = composerText,
                            onValueChange = onComposerChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    LiquidGlassPillButton(
                        onClick = { onSend(null) },
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        enabled = composerText.isNotBlank(),
                        modifier = Modifier.heightIn(min = 38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Gửi",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Fullscreen Photo Lightbox
        if (!lightboxUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { onOpenLightbox(null) }
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                AsyncZaloPhoto(
                    url = lightboxUrl,
                    maxDecodePx = 1440,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)),
                )
                IconButton(
                    onClick = { onOpenLightbox(null) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng ảnh",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    color: Color = LocalZaluxColors.current.textPrimary,
    onClick: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    Box(
        modifier = Modifier
            .clip(Capsule())
            .background(colors.accentSoft.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleRow(
    msg: MessageItem,
    isGroup: Boolean,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onLongOrTap: () -> Unit,
    onVotePoll: (Long, Long) -> Unit,
    onPhotoClick: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val maxBubbleW = if (dp.isWatch) {
        (dp.widthDp * 0.84f).dp
    } else if (dp.isTwoPane) {
        (dp.widthDp * 0.44f).dp.coerceIn(220.dp, 460.dp)
    } else {
        (dp.widthDp * 0.78f).dp
    }

    val bubbleColor = if (msg.fromMe) colors.bubbleMe else colors.bubbleThem
    val textColor = if (msg.fromMe) colors.bubbleMeText else colors.bubbleThemText

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.fromMe) Arrangement.End else Arrangement.Start,
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled && !msg.fromMe,
            shape = RoundedRectangle(18f.dp),
            surfaceColor = bubbleColor,
            blurRadius = 10.dp,
            refractionHeight = 6.dp,
            refractionAmount = 14.dp,
            modifier = Modifier
                .widthIn(max = maxBubbleW)
                .combinedClickable(
                    onClick = onLongOrTap,
                    onLongClick = onLongOrTap,
                ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!msg.fromMe && isGroup && msg.sender.isNotBlank()) {
                    Text(
                        text = msg.sender,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                }

                if (msg.quote != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = if (msg.fromMe) 0.18f else 0.10f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Column {
                            if (msg.quote.author.isNotBlank()) {
                                Text(
                                    text = msg.quote.author,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.fromMe) Color.White.copy(alpha = 0.85f) else colors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = msg.quote.msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (msg.photoUrl.isNotBlank() && !msg.recalled) {
                    AsyncZaloPhoto(
                        url = msg.photoUrl,
                        maxDecodePx = dp.maxPhotoDecodePx,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 90.dp, max = if (dp.isWatch) 140.dp else 260.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        onClick = { onPhotoClick(msg.photoHdUrl.ifBlank { msg.photoUrl }) },
                    )
                    Spacer(Modifier.height(6.dp))
                }

                if (msg.fileName.isNotBlank() && !msg.recalled) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = msg.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                fontWeight = FontWeight.Medium,
                            )
                            val sz = formatFileSize(msg.fileSize)
                            if (sz.isNotEmpty()) {
                                Text(
                                    text = sz,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                if (msg.text.isNotBlank() && (msg.photoUrl.isBlank() || msg.text != "[Ảnh]")) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = if (msg.recalled) FontStyle.Italic else FontStyle.Normal,
                        color = if (msg.recalled) textColor.copy(alpha = 0.65f) else textColor,
                    )
                }

                if (msg.poll != null && !msg.recalled) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = msg.poll.question,
                        style = MaterialTheme.typography.titleMedium,
                        color = textColor,
                    )
                    Spacer(Modifier.height(4.dp))
                    msg.poll.options.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (opt.voted) colors.accentSoft.copy(alpha = 0.6f)
                                    else Color.Black.copy(alpha = 0.12f)
                                )
                                .clickable { onVotePoll(msg.poll.pollId, opt.id) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (opt.voted) "✓ ${opt.title}" else opt.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${opt.votes}",
                                style = MaterialTheme.typography.labelMedium,
                                color = textColor.copy(alpha = 0.8f),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (msg.reactions.isNotEmpty()) {
                        Text(
                            text = msg.reactions.joinToString(" ") {
                                if (it.count > 1) "${it.icon}${it.count}" else it.icon
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor,
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    val ts = formatShortTime(msg.ts)
                    if (ts.isNotEmpty()) {
                        Text(
                            text = ts,
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.68f),
                        )
                    }
                }
            }
        }
    }
}
