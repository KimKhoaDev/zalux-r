package io.zalux.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.zalux.android.media.VoiceRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material.icons.rounded.Image
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.GroupInfoData
import io.zalux.android.model.MessageItem
import io.zalux.android.model.PinnedMessageItem
import io.zalux.android.model.PollData
import io.zalux.android.model.RichCardData
import io.zalux.android.model.ThreadItem
import io.zalux.android.model.UserProfileData
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.glass.FloatingGlassSurface
import io.zalux.android.ui.glass.LiquidButton
import io.zalux.android.ui.glass.LiquidGlassStage
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors
import io.zalux.android.viewmodel.ZaluxUiState
import io.zalux.android.viewmodel.ZaluxViewModel
import java.util.Calendar
import kotlin.math.abs

private data class ZaluxReaction(val code: String, val emoji: String, val label: String)

private val zaluxAllReactions = listOf(
    ZaluxReaction("/-heart", "❤️", "Tim"),
    ZaluxReaction("/-strong", "👍", "Like"),
    ZaluxReaction(":>", "😂", "Haha"),
    ZaluxReaction(":o", "😮", "Wow"),
    ZaluxReaction(":-((", "😢", "Buồn"),
    ZaluxReaction(":-h", "😡", "Phẫn nộ"),
    ZaluxReaction(":))", "🤣", "Cười lăn"),
    ZaluxReaction(";-d", "😁", "Cười tươi"),
    ZaluxReaction(";-)", "😉", "Nháy mắt"),
    ZaluxReaction(";-/", "😛", "Lè lưỡi"),
    ZaluxReaction("b-)", "😎", "Ngầu"),
    ZaluxReaction(";-s", "😳", "Ngại"),
    ZaluxReaction("x-)", "😍", "Mê mẩn"),
    ZaluxReaction(":-*", "😘", "Hôn"),
    ZaluxReaction(":')", "🥹", "Rưng rưng"),
    ZaluxReaction("/-loveu", "🤗", "Thương"),
    ZaluxReaction("/-weak", "👎", "Không thích"),
    ZaluxReaction("/-rose", "🌹", "Hoa hồng"),
    ZaluxReaction("/-fade", "🥀", "Hoa héo"),
    ZaluxReaction("/-beer", "🍺", "Bia"),
    ZaluxReaction("/-coffee", "☕", "Cà phê"),
    ZaluxReaction("/-bd", "🎂", "Sinh nhật"),
    ZaluxReaction("/-ok", "👌", "OK"),
    ZaluxReaction("/-thanks", "🙏", "Cảm ơn"),
    ZaluxReaction(":handclap", "👏", "Vỗ tay"),
    ZaluxReaction("/-v", "✌️", "Chiến thắng"),
    ZaluxReaction("/-punch", "💪", "Cố lên"),
    ZaluxReaction("/-share", "🤝", "Chia sẻ"),
    ZaluxReaction("/-bome", "💣", "Bom"),
    ZaluxReaction("/-break", "💔", "Tan vỡ"),
)

private val zaluxQuickReactions = zaluxAllReactions.take(6)

private val zaluxReactionMap: Map<String, String> = zaluxAllReactions
    .associate { it.code.trim() to it.emoji } + mapOf(
    "/-showlove" to "🥰",
    "/-cake" to "🎂",
    ":d" to "😁",
    ":D" to "😁",
    ":p" to "😛",
    ":P" to "😛",
    "B-)" to "😎",
    ":*" to "😘",
    ":$" to "😳",
    ":--|" to "😐",
    "--b" to "😔",
    "/-clap" to "👏",
    "/-dig" to "😮",
    ":-dig" to "😮",
    ";xx" to "😵",
    "8-)" to "🤓",
    "$-)" to "🤑",
    "/-no" to "🙅",
    "/-bad" to "😠",
    "/-li" to "🎁",
    "/-shit" to "💩",
    "_()_" to "🙏",
)

private fun reactionDisplayEmoji(raw: String): String {
    val key = raw.trim()
    return zaluxReactionMap[key] ?: key
}

@Composable
fun ChatScreen(
    thread: ThreadItem,
    state: ZaluxUiState,
    vm: ZaluxViewModel,
    dp: DisplayProfile,
    showBackButton: Boolean,
    onBack: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current
    val glassEnabled = state.settings.liquidGlassEnabled
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    // Local composer text (draft-persisted per thread) & inline voice recorder state
    var composerText by remember(thread.id) { mutableStateOf(vm.getDraft(thread.id)) }
    var showEmojiBar by remember(thread.id) { mutableStateOf(false) }
    var pinnedExpanded by remember(thread.id) { mutableStateOf(false) }

    val voiceRecorder = remember { VoiceRecorder() }
    var isRecordingVoice by remember(thread.id) { mutableStateOf(false) }
    var recordSecs by remember { mutableLongStateOf(0L) }
    var recordLevel by remember { mutableIntStateOf(0) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (voiceRecorder.start(context)) {
                isRecordingVoice = true
                recordSecs = 0L
            } else {
                vm.showToast("Không khởi tạo được micro ghi âm")
            }
        } else {
            vm.showToast("Cần quyền micro để ghi âm")
        }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            val t0 = System.currentTimeMillis()
            while (isActive && isRecordingVoice) {
                recordSecs = (System.currentTimeMillis() - t0) / 1000L
                recordLevel = (voiceRecorder.maxAmplitude() / 2200).coerceIn(0, 8)
                delay(150L)
            }
        } else {
            recordSecs = 0L
            recordLevel = 0
        }
    }

    DisposableEffect(thread.id) {
        onDispose {
            if (isRecordingVoice) {
                voiceRecorder.cancel()
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(state.scrollToBottomNonce) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendMediaUri(uri, isPhoto = false)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        uris.forEach { uri -> vm.sendMediaUri(uri, isPhoto = true) }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottomInset = maxOf(navBottom, imeBottom)

    val topHeaderHeight = if (dp.isWatch) 48.dp else 56.dp
    val headerTopPad = statusTop + dp.roundTopPad + 8.dp
    val composerBottomPad = bottomInset + dp.roundBottomPad + 8.dp
    val listTopPad = headerTopPad + topHeaderHeight + (if (state.pinnedMessages.isNotEmpty()) 44.dp else 10.dp)
    val listBottomPad = composerBottomPad + (if (state.replyTo != null) 114.dp else 66.dp)

    LiquidGlassStage(
        glassEnabled = glassEnabled,
        scrollableContent = {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = dp.horizontalPad,
                    end = dp.horizontalPad,
                    top = listTopPad,
                    bottom = listBottomPad,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (state.messages.size >= 40) {
                    item(key = "load_older", contentType = "load_older") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FastCard(
                                shape = Capsule(),
                                onClick = { if (!state.loadingOlder) vm.loadOlderMessages() },
                            ) {
                                Text(
                                    text = if (state.loadingOlder) "Đang tải tin cũ..." else "Tải tin nhắn cũ hơn",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }

                if (state.messagesLoading && state.messages.isEmpty()) {
                    item(key = "loading_msgs", contentType = "loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            ZaluxLoadingLogo(size = if (dp.isWatch) 44.dp else 60.dp)
                        }
                    }
                }

                itemsIndexed(
                    items = state.messages,
                    key = { _, msg -> msg.stableKey },
                    contentType = { _, msg -> msg.kind },
                ) { idx, msg ->
                    val prev = state.messages.getOrNull(idx - 1)
                    val next = state.messages.getOrNull(idx + 1)
                    val showDayDivider = prev == null || !isSameDay(prev.ts, msg.ts)
                    val groupedPrev =
                        !showDayDivider && prev != null && canGroupMessages(prev, msg)
                    val groupedNext =
                        next != null && isSameDay(msg.ts, next.ts) && canGroupMessages(msg, next)

                    if (showDayDivider && msg.ts > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FastCard(shape = Capsule()) {
                                val dayLabel = remember(msg.ts) { formatDayDivider(msg.ts) }
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    MessageItemView(
                        msg = msg,
                        isGroup = thread.group,
                        showSenderHeader = !msg.fromMe && !msg.isSystem && !msg.recalled && !groupedPrev,
                        groupedWithNext = groupedNext,
                        isVoicePlaying = state.playingVoiceKey == msg.stableKey,
                        fontScale = state.settings.messageFontScale,
                        dp = dp,
                        onLongClick = { vm.openMessageActions(msg) },
                        onOpenPhoto = { url -> vm.openLightbox(url) },
                        onVotePoll = { pollId, optId -> vm.votePoll(pollId, optId) },
                        onPollAddOption = { pollId, txt -> vm.pollAddOption(pollId, txt) },
                        onPollLock = { pollId -> vm.pollLock(pollId) },
                        onToggleVoice = { vm.toggleVoicePlayback(msg) },
                        onOpenUrl = { url ->
                            runCatching { uriHandler.openUri(url) }
                        },
                        onOpenFile = { url, name -> vm.downloadAndOpenFile(url, name) },
                        onOpenProfile = { uid -> vm.openUserProfile(uid) },
                    )
                }
            }
        },
        floatingOverlay = { backdrop ->
            // 1. Floating Header Bar
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = headerTopPad,
                        start = dp.horizontalPad,
                        end = dp.horizontalPad,
                    )
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FloatingGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = Capsule(),
                    blurRadius = 12.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 16.dp,
                    modifier = Modifier.fillMaxWidth().height(topHeaderHeight),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = if (dp.isWatch) 2.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.size(if (dp.isWatch) 30.dp else 38.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    "Quay lại",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(if (dp.isWatch) 18.dp else 22.dp),
                                )
                            }
                        } else {
                            Spacer(Modifier.width(if (dp.isWatch) 4.dp else 8.dp))
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(Capsule())
                                .clickable {
                                    if (thread.group) vm.openGroupInfo(thread.id)
                                    else if (!thread.cloud) vm.openUserProfile(thread.id)
                                }
                                .padding(
                                    vertical = if (dp.isWatch) 2.dp else 4.dp,
                                    horizontal = if (dp.isWatch) 2.dp else 4.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ZaluxAvatar(
                                name = thread.name,
                                avatarUrl = thread.avatar,
                                size = if (dp.isWatch) 26.dp else 36.dp,
                                isCloud = thread.cloud,
                            )
                            Spacer(Modifier.width(if (dp.isWatch) 5.dp else 8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = thread.name,
                                    style = if (dp.isWatch) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.typingThreadId == thread.id) {
                                    Text(
                                        text = "Đang nhập...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accent,
                                    )
                                }
                            }
                        }

                        if (!thread.cloud && !thread.oa) {
                            IconButton(
                                onClick = { vm.callInvite(thread.id, thread.name, thread.group, video = false) },
                                modifier = Modifier.size(if (dp.isWatch) 42.dp else 40.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Call,
                                    "Gọi thoại",
                                    tint = colors.accent,
                                    modifier = Modifier.size(if (dp.isWatch) 25.dp else 23.dp),
                                )
                            }
                            if (!dp.isWatch || !thread.group) {
                                IconButton(
                                    onClick = { vm.callInvite(thread.id, thread.name, thread.group, video = true) },
                                    modifier = Modifier.size(if (dp.isWatch) 42.dp else 40.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Videocam,
                                        "Gọi video",
                                        tint = colors.accent,
                                        modifier = Modifier.size(if (dp.isWatch) 26.dp else 25.dp),
                                    )
                                }
                            }
                        }
                        if (!dp.isWatch) {
                            IconButton(
                                onClick = { vm.openSearch(true) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.Search, "Tìm trong chat", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                            }
                            if (thread.group) {
                                IconButton(
                                    onClick = { vm.setCreatePollOpen(true) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Poll, "Tạo bình chọn", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }

                // Pinned Message Banner
                if (state.pinnedMessages.isNotEmpty()) {
                    val topPin = state.pinnedMessages.first()
                    FloatingGlassSurface(
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        shape = RoundedRectangle(16.dp),
                        blurRadius = 10.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { pinnedExpanded = !pinnedExpanded },
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PushPin, null, tint = colors.accent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${topPin.senderName.ifBlank { "Ghim" }}: ${topPin.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.pinnedMessages.size > 1) {
                                    Text(
                                        text = "+${state.pinnedMessages.size - 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accent,
                                    )
                                }
                            }
                            if (pinnedExpanded) {
                                Spacer(Modifier.height(6.dp))
                                state.pinnedMessages.forEach { pin ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${pin.senderName}: ${pin.title}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (pin.topicId.isNotBlank()) {
                                            IconButton(
                                                onClick = { vm.unpinMessage(pin.topicId, pin.topicType) },
                                                modifier = Modifier.size(26.dp),
                                            ) {
                                                Icon(Icons.Rounded.Close, "Bỏ ghim", tint = colors.danger, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Floating Glass Composer Dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = dp.horizontalPad,
                        end = dp.horizontalPad,
                        bottom = composerBottomPad,
                    )
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.replyTo?.let { reply ->
                    FloatingGlassSurface(
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        shape = RoundedRectangle(16.dp),
                        blurRadius = 10.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(3.dp).height(26.dp).background(colors.accent, Capsule()))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Trả lời ${reply.sender.ifBlank { if (reply.fromMe) "Bạn" else "Zalo" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = reply.text.ifBlank { "[Đính kèm]" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { vm.setReplyTo(null) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (showEmojiBar && !isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .clip(RoundedRectangle(14.dp))
                            .background(colors.glassElevated)
                            .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        zaluxAllReactions.forEach { r ->
                            Text(
                                text = r.emoji,
                                fontSize = 20.sp,
                                modifier = Modifier
                                    .clickable {
                                        val next = composerText + r.emoji
                                        composerText = next
                                        vm.setDraft(thread.id, next)
                                    }
                                    .padding(horizontal = 2.dp),
                            )
                        }
                    }
                }

                if (dp.isWatch && !state.settings.classicMode && state.settings.showQuickReplies && !isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("OK", "Đang bận", "Đã xem").forEach { preset ->
                            FastCard(
                                shape = Capsule(),
                                onClick = { vm.sendText(preset) },
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                FloatingGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = Capsule(),
                    blurRadius = 12.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 18.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isRecordingVoice) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    voiceRecorder.cancel()
                                    isRecordingVoice = false
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, "Huỷ ghi âm", tint = colors.danger, modifier = Modifier.size(20.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(colors.danger),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatDurationSec(recordSecs),
                                color = colors.textPrimary,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(10.dp))
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (barIdx in 0 until 8) {
                                    val lit = barIdx <= recordLevel
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(if (lit) 16.dp else 7.dp)
                                            .clip(Capsule())
                                            .background(if (lit) colors.accent else colors.textSecondary.copy(alpha = 0.35f)),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(if (dp.isWatch) 34.dp else 40.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable {
                                        val recorded = voiceRecorder.stopAndGetFile()
                                        isRecordingVoice = false
                                        if (recorded != null) {
                                            vm.sendVoiceFile(recorded)
                                        } else {
                                            vm.showToast("Ghi âm quá ngắn")
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    "Gửi ghi âm",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                modifier = Modifier.size(if (dp.isWatch) 32.dp else 38.dp),
                            ) {
                                Icon(Icons.Rounded.Image, "Gửi ảnh", tint = colors.accent, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { filePicker.launch("*/*") },
                                modifier = Modifier.size(if (dp.isWatch) 32.dp else 38.dp),
                            ) {
                                Icon(Icons.Rounded.AttachFile, "Đính kèm", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                            ) {
                                if (composerText.isEmpty()) {
                                    Text(
                                        text = if (dp.isWatch) "Nhắn tin..." else "Nhập tin nhắn...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                    )
                                }
                                BasicTextField(
                                    value = composerText,
                                    onValueChange = {
                                        composerText = it
                                        vm.setDraft(thread.id, it)
                                        vm.notifyTyping(thread.id, it.isNotBlank())
                                    },
                                    maxLines = 4,
                                    keyboardOptions = KeyboardOptions(
                                        imeAction = if (state.settings.sendOnEnter) ImeAction.Send else ImeAction.Default,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onSend = {
                                            if (composerText.isNotBlank()) {
                                                val txt = composerText
                                                composerText = ""
                                                vm.setDraft(thread.id, "")
                                                showEmojiBar = false
                                                vm.sendText(txt)
                                            }
                                        },
                                    ),
                                    cursorBrush = SolidColor(colors.accent),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            if (!dp.isWatch && !state.settings.classicMode && state.settings.showEmojiButton) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable { showEmojiBar = !showEmojiBar },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(if (showEmojiBar) "⌨️" else "😊", fontSize = 18.sp)
                                }
                            }
                            if (composerText.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .size(if (dp.isWatch) 34.dp else 40.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent)
                                        .clickable {
                                            val txt = composerText
                                            composerText = ""
                                            vm.setDraft(thread.id, "")
                                            showEmojiBar = false
                                            vm.sendText(txt)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Send,
                                        "Gửi",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(if (dp.isWatch) 34.dp else 40.dp)
                                        .clip(CircleShape)
                                        .background(colors.glassElevated)
                                        .clickable {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO,
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            } else if (voiceRecorder.start(context)) {
                                                isRecordingVoice = true
                                                recordSecs = 0L
                                            } else {
                                                vm.showToast("Không khởi tạo được micro ghi âm")
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Mic,
                                        "Ghi âm",
                                        tint = colors.accent,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Modals & Dialogs
            state.actionMessage?.let { msg ->
                MessageActionSheet(
                    msg = msg,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onDismiss = { vm.openMessageActions(null) },
                    onReact = { emoji -> vm.sendReaction(msg, emoji) },
                    onReply = { vm.setReplyTo(msg) },
                    onPin = { vm.pinMessage(msg) },
                    onForward = { vm.openForwardDialog(msg) },
                    onSaveToCloud = { vm.saveMessageToCloud(msg) },
                    onCopy = {
                        if (msg.text.isNotBlank()) {
                            clipboard.setText(AnnotatedString(msg.text))
                            vm.showToast("Đã sao chép")
                        }
                        vm.openMessageActions(null)
                    },
                    onRecall = { vm.recallMessage(msg) },
                    onDelete = { vm.deleteMessage(msg) },
                )
            }

            state.forwardMessage?.let { msg ->
                ForwardMessageDialog(
                    threads = state.threads,
                    onDismiss = { vm.openForwardDialog(null) },
                    onConfirm = { targets -> vm.forwardMessageTo(msg, targets) },
                )
            }

            if (state.searchOpen) {
                InChatSearchDialog(
                    threadId = thread.id,
                    state = state,
                    onQueryChange = { vm.updateSearchQuery(it, thread.id) },
                    onDismiss = { vm.openSearch(false) },
                )
            }

            if (state.createPollOpen) {
                CreatePollDialog(
                    onDismiss = { vm.setCreatePollOpen(false) },
                    onCreate = { q, opts, multi, anon -> vm.createPoll(q, opts, multi, anon) },
                )
            }

            state.groupInfoDialog?.let { g ->
                GroupInfoDialog(
                    group = g,
                    onDismiss = { vm.dismissGroupInfo() },
                    onMemberClick = { uid -> vm.openUserProfile(uid) },
                )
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

            state.lightboxUrl?.let { url ->
                PhotoLightboxOverlay(
                    url = url,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    onSave = { vm.saveLightboxPhoto(url) },
                    onClose = { vm.openLightbox(null) },
                )
            }
        },
    )
}

@Composable
private fun MessageItemView(
    msg: MessageItem,
    isGroup: Boolean,
    showSenderHeader: Boolean,
    groupedWithNext: Boolean,
    isVoicePlaying: Boolean,
    fontScale: Float,
    dp: DisplayProfile,
    onLongClick: () -> Unit,
    onOpenPhoto: (String) -> Unit,
    onVotePoll: (Long, Long) -> Unit,
    onPollAddOption: (Long, String) -> Unit = { _, _ -> },
    onPollLock: (Long) -> Unit = {},
    onToggleVoice: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenFile: (String, String) -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current

    if (msg.isSystem) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            FastCard(shape = Capsule()) {
                Text(
                    text = msg.text.ifBlank { "[Thông báo]" },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        return
    }

    if (msg.recalled) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp, bottom = if (groupedWithNext) 2.dp else 7.dp),
            contentAlignment = if (msg.fromMe) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            FastCard(shape = Capsule()) {
                Text(
                    text = "Tin nhắn đã được thu hồi",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        return
    }

    // Borderless sticker rendering
    if (msg.kind == "sticker" && msg.stickerUrl.isNotBlank()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (showSenderHeader) 6.dp else 2.dp, bottom = if (groupedWithNext) 2.dp else 7.dp)
                .combinedClickable(onClick = {}, onLongClick = onLongClick),
            horizontalAlignment = if (msg.fromMe) Alignment.End else Alignment.Start,
        ) {
            if (isGroup && showSenderHeader && msg.sender.isNotBlank()) {
                Text(
                    text = msg.sender,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            PhotoImage(
                url = msg.stickerUrl,
                contentDescription = "Sticker",
                maxDimPx = 220,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(if (dp.isWatch) 86.dp else 124.dp)
                    .clip(RoundedRectangle(14.dp)),
            )
            if (msg.reactions.isNotEmpty()) {
                ReactionRow(msg)
            }
        }
        return
    }

    val maxBubbleWidth = if (dp.isWatch) (dp.widthDp * 0.86f).dp else 306.dp
    val bubbleShape: Shape = if (msg.fromMe) {
        RoundedCornerShape(
            topStart = 18.dp,
            topEnd = if (showSenderHeader) 18.dp else 6.dp,
            bottomStart = 18.dp,
            bottomEnd = if (groupedWithNext) 6.dp else 18.dp,
        )
    } else {
        RoundedCornerShape(
            topStart = if (showSenderHeader) 18.dp else 6.dp,
            topEnd = 18.dp,
            bottomStart = if (groupedWithNext) 6.dp else 18.dp,
            bottomEnd = 18.dp,
        )
    }
    val bubbleBg = if (msg.fromMe) colors.bubbleMe else colors.bubbleThem
    val textColor = if (msg.fromMe) colors.bubbleMeText else colors.bubbleThemText
    val subColor = if (msg.fromMe) Color.White.copy(alpha = 0.78f) else colors.textSecondary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (showSenderHeader) 6.dp else 1.5.dp,
                bottom = if (groupedWithNext) 1.5.dp else 6.dp,
            ),
        contentAlignment = if (msg.fromMe) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Column(
            horizontalAlignment = if (msg.fromMe) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = maxBubbleWidth),
        ) {
            if (isGroup && showSenderHeader && msg.sender.isNotBlank()) {
                Text(
                    text = msg.sender,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                )
            }

            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(bubbleBg)
                    .then(
                        if (!msg.fromMe) Modifier.border(0.6.dp, colors.glassBorder, bubbleShape)
                        else Modifier
                    )
                    .combinedClickable(onClick = {}, onLongClick = onLongClick),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Quote preview
                    msg.quote?.let { q ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedRectangle(10.dp))
                                .background(Color.Black.copy(alpha = if (msg.fromMe) 0.16f else 0.08f))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Column {
                                Text(q.author, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = textColor)
                                Text(q.msg, style = MaterialTheme.typography.bodySmall, color = subColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Kind-specific payload
                    when (msg.kind) {
                        "photo", "video" -> if (msg.photoUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 110.dp, max = if (dp.isWatch) 140.dp else 240.dp)
                                    .clip(RoundedRectangle(12.dp))
                                    .clickable {
                                        onOpenPhoto(msg.photoHdUrl.ifBlank { msg.photoUrl })
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                PhotoImage(
                                    url = msg.photoUrl,
                                    contentDescription = "Media",
                                    maxDimPx = dp.maxPhotoDecodePx,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (msg.kind == "video") {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.56f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
                                    }
                                }
                            }
                        }

                        "voice" -> Row(
                            modifier = Modifier
                                .clip(Capsule())
                                .background(Color.Black.copy(alpha = 0.14f))
                                .clickable(onClick = onToggleVoice)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isVoicePlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isVoicePlaying) "Đang phát thoại..." else "Tin nhắn thoại ${formatDurationSec(msg.voiceDurationMs)}".trim(),
                                color = textColor,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        "location" -> Row(
                            modifier = Modifier
                                .clip(RoundedRectangle(12.dp))
                                .background(Color.Black.copy(alpha = 0.12f))
                                .clickable {
                                    if (msg.locationUrl.isNotBlank()) onOpenUrl(msg.locationUrl)
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.LocationOn, null, tint = Color(0xFFFF5252), modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(msg.locationName, color = textColor, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                if (msg.locationCoords.isNotBlank()) {
                                    Text(msg.locationCoords, color = subColor, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        "call" -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (msg.callIsVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(msg.callLabel.ifBlank { "Cuộc gọi" }, color = textColor, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                if (msg.callDuration > 0) {
                                    Text(formatDurationSec(msg.callDuration), color = subColor, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        "contact" -> Row(
                            modifier = Modifier
                                .clip(RoundedRectangle(12.dp))
                                .background(Color.Black.copy(alpha = 0.12f))
                                .clickable {
                                    if (msg.contactUid.isNotBlank()) onOpenProfile(msg.contactUid)
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ZaluxAvatar(msg.contactName.ifBlank { "Z" }, msg.contactAvatar, 36.dp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(msg.contactName, color = textColor, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                if (msg.contactPhone.isNotBlank()) {
                                    Text(msg.contactPhone, color = subColor, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        "link" -> Column(
                            modifier = Modifier
                                .clip(RoundedRectangle(12.dp))
                                .background(Color.Black.copy(alpha = 0.12f))
                                .clickable {
                                    if (msg.linkUrl.isNotBlank()) onOpenUrl(msg.linkUrl)
                                }
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (msg.linkThumb.isNotBlank()) {
                                PhotoImage(
                                    url = msg.linkThumb,
                                    contentDescription = null,
                                    maxDimPx = 420,
                                    modifier = Modifier.fillMaxWidth().height(110.dp).clip(RoundedRectangle(8.dp)),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Link, null, tint = textColor, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(msg.linkTitle.ifBlank { msg.linkUrl }, color = textColor, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                            if (msg.linkDesc.isNotBlank()) {
                                Text(msg.linkDesc, color = subColor, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        "file" -> {
                            val isAudioClip = msg.fileName.endsWith(".m4a", true) ||
                                msg.fileName.endsWith(".aac", true) ||
                                msg.fileName.endsWith(".ogg", true) ||
                                msg.fileName.endsWith(".mp3", true) ||
                                msg.fileName.endsWith(".wav", true)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedRectangle(12.dp))
                                    .background(Color.Black.copy(alpha = 0.12f))
                                    .clickable {
                                        val url = msg.fileUrl.ifBlank { msg.linkUrl }
                                        onOpenFile(url, msg.fileName.ifBlank { "tep_dinh_kem" })
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (isAudioClip) Icons.Rounded.Audiotrack else Icons.Rounded.InsertDriveFile,
                                    null,
                                    tint = textColor,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f, fill = false)) {
                                    Text(msg.fileName.ifBlank { "Tệp đính kèm" }, color = textColor, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    val sz = formatBytes(msg.fileSize)
                                    if (sz.isNotEmpty()) {
                                        Text(sz, color = subColor, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = "Tải & mở",
                                    tint = textColor.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Rich OA / ZInstant Card
                    msg.rich?.let { rich ->
                        RichCardContent(rich, textColor, subColor, onOpenUrl)
                    }

                    // Poll Card
                    msg.poll?.let { poll ->
                        PollCardContent(
                            poll = poll,
                            textColor = textColor,
                            subColor = subColor,
                            onVote = onVotePoll,
                            onAddOption = { txt -> onPollAddOption(poll.pollId, txt) },
                            onLock = { onPollLock(poll.pollId) },
                        )
                    }

                    // Sleek optimistic media-sending indicator (no % text)
                    if (msg.sending && msg.photoUrl.isBlank() && msg.fileUrl.isBlank() &&
                        msg.kind in setOf("photo", "file", "voice")
                    ) {
                        val icon = when (msg.kind) {
                            "photo" -> Icons.Rounded.Image
                            "voice" -> Icons.Rounded.Mic
                            else -> Icons.Rounded.InsertDriveFile
                        }
                        val label = when (msg.kind) {
                            "photo" -> "Đang gửi ảnh"
                            "voice" -> "Đang gửi ghi âm"
                            else -> "Đang gửi tệp"
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedRectangle(12.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, null, tint = textColor, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(label, color = textColor, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Text body with auto-detected & highlighted links (hide placeholder labels like [Hình ảnh]/[Ảnh]/[Tệp])
                    if (msg.text.isNotBlank() && msg.kind != "call" && !isMediaPlaceholderText(msg)) {
                        val linkColor = if (msg.fromMe) Color(0xFFB3E5FC) else colors.accent
                        val annotated = remember(msg.text, linkColor) {
                            buildLinkifiedText(msg.text, linkColor)
                        }
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (14.5f * fontScale).sp,
                            ),
                            color = textColor,
                        )
                    }

                    // Time + sleek sending dot (no hourglass emoji, no %)
                    if (msg.ts > 0L) {
                        val clock = remember(msg.ts) { formatClockOnly(msg.ts) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            if (msg.sending) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(subColor),
                                )
                            }
                            Text(
                                text = clock,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = subColor,
                            )
                        }
                    }
                }
            }

            if (msg.reactions.isNotEmpty()) {
                ReactionRow(msg)
            }
        }
    }
}

@Composable
private fun ReactionRow(msg: MessageItem) {
    val colors = LocalZaluxColors.current
    val items = remember(msg.reactions) { msg.reactions.take(5) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
    ) {
        items.forEach { r ->
            val icon = reactionDisplayEmoji(r.icon)
            Box(
                modifier = Modifier
                    .clip(Capsule())
                    .background(colors.glassElevated)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (r.count > 1) "$icon ${r.count}" else icon,
                    fontSize = 12.sp,
                    color = colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun PollCardContent(
    poll: PollData,
    textColor: Color,
    subColor: Color,
    onVote: (Long, Long) -> Unit,
    onAddOption: (String) -> Unit = {},
    onLock: () -> Unit = {},
) {
    val totalVotes = poll.options.sumOf { it.votes }.coerceAtLeast(1L)
    var adding by remember(poll.pollId) { mutableStateOf(false) }
    var newOpt by remember(poll.pollId) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "📊 ${poll.question}",
            color = textColor,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
        )
        poll.options.forEach { opt ->
            val pct = (opt.votes.toFloat() / totalVotes.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedRectangle(10.dp))
                    .background(Color.Black.copy(alpha = if (opt.voted) 0.24f else 0.12f))
                    .clickable { onVote(poll.pollId, opt.id) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = (if (opt.voted) "✓ " else "") + opt.title,
                        color = textColor,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${opt.votes} (${(pct * 100).toInt()}%)", color = subColor, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (adding) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicTextField(
                    value = newOpt,
                    onValueChange = { newOpt = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = textColor),
                    cursorBrush = SolidColor(textColor),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedRectangle(8.dp))
                        .background(Color.Black.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    text = "Thêm",
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(Capsule())
                        .background(Color.Black.copy(alpha = 0.24f))
                        .clickable {
                            if (newOpt.isNotBlank()) onAddOption(newOpt)
                            newOpt = ""
                            adding = false
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "+ Phương án",
                    color = subColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(Capsule())
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable { adding = true }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Text(
                    text = "Khoá",
                    color = subColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(Capsule())
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable(onClick = onLock)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun RichCardContent(
    rich: RichCardData,
    textColor: Color,
    subColor: Color,
    onOpenUrl: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (rich.banner.isNotBlank()) {
            PhotoImage(
                url = rich.banner,
                contentDescription = null,
                maxDimPx = 560,
                modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedRectangle(10.dp)),
            )
        }
        if (rich.title.isNotBlank()) {
            Text(rich.title, color = textColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }
        if (rich.subtitle.isNotBlank()) {
            Text(rich.subtitle, color = subColor, style = MaterialTheme.typography.bodySmall)
        }
        if (rich.rows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedRectangle(10.dp))
                    .background(Color.Black.copy(alpha = 0.10f))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                rich.rows.forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r.key, color = subColor, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.width(8.dp))
                        Text(r.value, color = textColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        rich.buttons.take(3).forEach { btn ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(Capsule())
                    .background(Color.Black.copy(alpha = 0.16f))
                    .clickable { if (btn.url.isNotBlank()) onOpenUrl(btn.url) }
                    .padding(vertical = 7.dp, horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(btn.label, color = textColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageActionSheet(
    msg: MessageItem,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onPin: () -> Unit,
    onForward: () -> Unit,
    onSaveToCloud: () -> Unit = {},
    onCopy: () -> Unit,
    onRecall: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    var showAllEmojis by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        FloatingGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(24.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val displayList = if (showAllEmojis) zaluxAllReactions else zaluxQuickReactions
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    displayList.forEach { r ->
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.glassSurface)
                                .clickable { onReact(r.code) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(r.emoji, fontSize = 19.sp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.16f))
                            .clickable { showAllEmojis = !showAllEmojis },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (showAllEmojis) "−" else "+",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.accent,
                        )
                    }
                }

                ActionOptionRow(Icons.AutoMirrored.Rounded.Reply, "Trả lời", colors.textPrimary, onReply)
                ActionOptionRow(Icons.Rounded.PushPin, "Ghim tin nhắn", colors.accent, onPin)
                ActionOptionRow(Icons.AutoMirrored.Rounded.Forward, "Chuyển tiếp", colors.textPrimary, onForward)
                ActionOptionRow(Icons.Rounded.CloudUpload, "Lưu vào Cloud", colors.accent, onSaveToCloud)
                if (msg.text.isNotBlank()) {
                    ActionOptionRow(Icons.Rounded.ContentCopy, "Sao chép nội dung", colors.textPrimary, onCopy)
                }
                if (msg.fromMe && !msg.recalled) {
                    ActionOptionRow(Icons.Rounded.Undo, "Thu hồi tin nhắn", colors.danger, onRecall)
                }
                ActionOptionRow(Icons.Rounded.DeleteOutline, "Xoá ở phía tôi", colors.danger, onDelete)
            }
        }
    }
}

@Composable
private fun ActionOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    FastCard(shape = RoundedRectangle(14.dp), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = tint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ForwardMessageDialog(
    threads: List<ThreadItem>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val selected = remember { mutableStateListOf<String>() }
    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Chuyển tiếp tới", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(threads.take(40), key = { it.id }) { t ->
                        val isSel = t.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedRectangle(12.dp))
                                .clickable {
                                    if (isSel) selected.remove(t.id) else selected.add(t.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = isSel, onCheckedChange = {
                                if (isSel) selected.remove(t.id) else selected.add(t.id)
                            })
                            Spacer(Modifier.width(6.dp))
                            ZaluxAvatar(t.name, t.avatar, 32.dp, isCloud = t.cloud)
                            Spacer(Modifier.width(8.dp))
                            Text(t.name, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FastCard(shape = Capsule(), onClick = onDismiss) {
                        Text("Huỷ", color = colors.textSecondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    FastCard(
                        shape = Capsule(),
                        surfaceColor = colors.accent,
                        onClick = { onConfirm(selected.toList()) },
                    ) {
                        Text("Gửi (${selected.size})", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun InChatSearchDialog(
    threadId: String,
    state: ZaluxUiState,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = colors.accent)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (state.searchQuery.isEmpty()) {
                            Text("Tìm tin nhắn trong hội thoại...", color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            cursorBrush = SolidColor(colors.accent),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, null, tint = colors.textSecondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val scoped = state.searchResults.filter { it.threadId == threadId || threadId.isBlank() }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(scoped, key = { "${it.msgId}_${it.ts}" }) { r ->
                        FastCard(shape = RoundedRectangle(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(r.sender.ifBlank { "Tin nhắn" }, color = colors.accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                    Text(formatShortTime(r.ts), color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(r.text, color = colors.textPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePollDialog(
    onDismiss: () -> Unit,
    onCreate: (String, List<String>, Boolean, Boolean) -> Unit,
) {
    val colors = LocalZaluxColors.current
    var question by remember { mutableStateOf("") }
    var opt1 by remember { mutableStateOf("") }
    var opt2 by remember { mutableStateOf("") }
    var opt3 by remember { mutableStateOf("") }
    var multi by remember { mutableStateOf(true) }
    var anon by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tạo bình chọn nhóm", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                DialogInputField(question, { question = it }, "Câu hỏi bình chọn...")
                DialogInputField(opt1, { opt1 = it }, "Lựa chọn 1...")
                DialogInputField(opt2, { opt2 = it }, "Lựa chọn 2...")
                DialogInputField(opt3, { opt3 = it }, "Lựa chọn 3 (tuỳ chọn)...")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = multi, onCheckedChange = { multi = it })
                    Text("Chọn nhiều phương án", color = colors.textPrimary, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = anon, onCheckedChange = { anon = it })
                    Text("Bình chọn ẩn danh", color = colors.textPrimary, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FastCard(shape = Capsule(), onClick = onDismiss) {
                        Text("Huỷ", color = colors.textSecondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    FastCard(
                        shape = Capsule(),
                        surfaceColor = colors.accent,
                        onClick = { onCreate(question, listOf(opt1, opt2, opt3), multi, anon) },
                    ) {
                        Text("Tạo", color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogInputField(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    val colors = LocalZaluxColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(12.dp))
            .background(colors.bgBottom.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GroupInfoDialog(
    group: GroupInfoData,
    onDismiss: () -> Unit,
    onMemberClick: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZaluxAvatar(group.name, group.avatar, 50.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(group.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                        Text("${group.total} thành viên", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, null, tint = colors.textSecondary) }
                }
                if (group.desc.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(group.desc, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(group.members, key = { it.uid }) { m ->
                        FastCard(shape = RoundedRectangle(14.dp), onClick = { onMemberClick(m.uid) }) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                ZaluxAvatar(m.name, m.avatar, 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(m.name, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (m.admin) {
                                    Text("Trưởng/Phó", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UserProfileDialog(
    prof: UserProfileData,
    onDismiss: () -> Unit,
    onChat: () -> Unit,
    onCall: () -> Unit,
    onAddFriend: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    Dialog(onDismissRequest = onDismiss) {
        FastCard(shape = RoundedRectangle(24.dp), surfaceColor = colors.glassElevated) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ZaluxAvatar(prof.name, prof.avatar, 68.dp, online = prof.online)
                Text(prof.name, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                if (prof.status.isNotBlank()) {
                    Text(prof.status, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                if (prof.phone.isNotBlank()) {
                    Text("SĐT: ${prof.phone}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                if (prof.sdob.isNotBlank()) {
                    Text("Ngày sinh: ${prof.sdob}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FastCard(shape = Capsule(), surfaceColor = colors.accent, onClick = onChat) {
                        Text("Nhắn tin", color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), fontWeight = FontWeight.SemiBold)
                    }
                    FastCard(shape = Capsule(), onClick = onCall) {
                        Text("Gọi", color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                    if (!prof.isFriend) {
                        FastCard(shape = Capsule(), onClick = onAddFriend) {
                            Text("Kết bạn", color = colors.accent, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoLightboxOverlay(
    url: String,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    var scale by remember { mutableStateOf(1f) }
    var rotation by remember { mutableStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (scale <= 1.05f) onClose() },
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = newScale
                        if (newScale > 1.01f) {
                            val maxX = size.width * (newScale - 1f) / 2f
                            val maxY = size.height * (newScale - 1f) / 2f
                            offset = Offset(
                                x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                            )
                        } else {
                            offset = Offset.Zero
                        }
                    }
                },
        ) {
            PhotoImage(
                url = url,
                contentDescription = "Ảnh phóng to",
                maxDimPx = 1440,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = rotation
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LiquidButton(
                    onClick = { rotation = (rotation + 90f) % 360f },
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    isDarkTheme = true,
                ) {
                    Text("↻", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                LiquidButton(
                    onClick = onSave,
                    backdrop = backdrop,
                    tint = Color(0xFF007AFF),
                    glassEnabled = glassEnabled,
                    isDarkTheme = true,
                ) {
                    Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text("Lưu ảnh", color = Color.White)
                }
                LiquidButton(
                    onClick = onClose,
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    isDarkTheme = true,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun canGroupMessages(prev: MessageItem, cur: MessageItem): Boolean {
    if (prev.isSystem || cur.isSystem || prev.recalled || cur.recalled) return false
    if (prev.fromMe != cur.fromMe) return false
    val sameSender = (prev.senderUid.isNotEmpty() && prev.senderUid == cur.senderUid) ||
        (prev.sender.isNotEmpty() && prev.sender == cur.sender)
    if (!sameSender) return false
    return abs(cur.ts - prev.ts) <= 180_000L
}

private val chatCal1 = ThreadLocal.withInitial { Calendar.getInstance() }
private val chatCal2 = ThreadLocal.withInitial { Calendar.getInstance() }

private fun isSameDay(ts1: Long, ts2: Long): Boolean {
    if (ts1 <= 0L || ts2 <= 0L) return true
    val c1 = chatCal1.get()!!.apply { timeInMillis = ts1 }
    val c2 = chatCal2.get()!!.apply { timeInMillis = ts2 }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}

private val URL_REGEX = Regex("""(?i)\b((?:https?://|www\.)[^\s<>"{}|\\^`\[\]]+)""")

private fun isMediaPlaceholderText(msg: MessageItem): Boolean {
    val hasMedia = when (msg.kind) {
        "photo", "video" -> msg.photoUrl.isNotBlank()
        "file" -> msg.fileName.isNotBlank() || msg.fileSize > 0L
        "sticker", "voice", "gif" -> true
        else -> false
    }
    if (!hasMedia) return false
    val t = msg.text.trim().lowercase()
    if (t in setOf(
            "[hình ảnh]", "[ảnh]", "{ảnh}", "[photo]", "[image]",
            "[tệp]", "[file]", "[tệp đính kèm]",
            "[video]", "[sticker]", "[gif]", "[nhãn dán]",
            "[tin nhắn thoại]", "[ghi âm]", "[voice]", "[đính kèm]",
        )
    ) return true
    if (msg.kind == "file") {
        val fn = msg.fileName.trim().lowercase()
        if (t == fn || t == "[tệp] $fn" || t == "[file] $fn" || t.startsWith("[tệp]") || t.startsWith("[file]")) {
            return true
        }
    }
    return false
}

private fun buildLinkifiedText(text: String, linkColor: Color): AnnotatedString {
    val matches = URL_REGEX.findAll(text).toList()
    if (matches.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val linkStyle = TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                textDecoration = TextDecoration.Underline,
                fontWeight = FontWeight.Medium,
            ),
        )
        for (m in matches) {
            val raw = m.value.trimEnd('.', ',', ';', ':', ')', ']', '!')
            if (raw.isEmpty()) continue
            val url = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
            addLink(
                url = LinkAnnotation.Url(url = url, styles = linkStyle),
                start = m.range.first,
                end = m.range.first + raw.length,
            )
        }
    }
}
