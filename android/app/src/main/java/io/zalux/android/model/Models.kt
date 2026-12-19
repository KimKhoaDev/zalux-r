package io.zalux.android.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

enum class AppScreen {
    Booting,
    VaultUnlock,
    Login,
    Main,
}

enum class MainTab {
    Chats,
    Contacts,
    Settings,
}

enum class ThreadFilterTab {
    All,
    Unread,
    Groups,
}

enum class WatchModePref {
    Auto,
    AlwaysWatch,
    AlwaysPhone,
}

enum class RoundInsetPref {
    Auto,
    On,
    Off,
}

enum class ThemePref {
    Auto,
    Dark,
    Light,
    PureOled,
}

@Immutable
data class VaultStatus(
    val hasPermission: Boolean = false,
    val vaultExists: Boolean = false,
    val vaultPath: String = "",
    val vaultSizeBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val passwordProtected: Boolean = false,
    val hasUnmigratedLocalData: Boolean = false,
)

@Immutable
data class ThreadItem(
    val id: String,
    val name: String,
    val last: String,
    val avatar: String,
    val group: Boolean,
    val oa: Boolean,
    val cloud: Boolean,
    val unread: Long,
    val lastTs: Long,
    val pinned: Boolean,
    val muted: Boolean,
    val hidden: Boolean,
    val archived: Boolean,
    val lastMine: Boolean,
    val lastSender: String,
)

@Immutable
data class ReactionBadge(
    val icon: String,
    val count: Int,
)

@Immutable
data class QuotePreview(
    val author: String,
    val msg: String,
)

@Immutable
data class PollOption(
    val id: Long,
    val title: String,
    val votes: Long,
    val voted: Boolean,
)

@Immutable
data class PollData(
    val pollId: Long,
    val question: String,
    val options: List<PollOption>,
)

@Immutable
data class RichRow(
    val key: String,
    val value: String,
)

@Immutable
data class RichButton(
    val label: String,
    val url: String,
)

@Immutable
data class RichCardData(
    val title: String,
    val subtitle: String,
    val banner: String,
    val rows: List<RichRow>,
    val buttons: List<RichButton>,
)

@Immutable
data class MessageItem(
    val msgId: String,
    val cliId: String,
    val fromMe: Boolean,
    val sender: String,
    val senderUid: String,
    val text: String,
    val ts: Long,
    val msgType: String,
    val kind: String = "text",
    val isSystem: Boolean = false,
    val recalled: Boolean = false,
    val photoUrl: String = "",
    val photoHdUrl: String = "",
    val stickerUrl: String = "",
    val voiceUrl: String = "",
    val voiceDurationMs: Long = 0L,
    val locationName: String = "",
    val locationUrl: String = "",
    val locationCoords: String = "",
    val linkUrl: String = "",
    val linkTitle: String = "",
    val linkDesc: String = "",
    val linkThumb: String = "",
    val callLabel: String = "",
    val callDuration: Long = 0L,
    val callIsVideo: Boolean = false,
    val contactName: String = "",
    val contactPhone: String = "",
    val contactAvatar: String = "",
    val contactUid: String = "",
    val rich: RichCardData? = null,
    val fileName: String = "",
    val fileSize: Long = 0L,
    val fileUrl: String = "",
    val quote: QuotePreview? = null,
    val reactions: List<ReactionBadge> = emptyList(),
    val poll: PollData? = null,
    val sending: Boolean = false,
) {
    val stableKey: String
        get() = when {
            msgId.isNotEmpty() -> "m:$msgId"
            cliId.isNotEmpty() -> "c:$cliId"
            else -> "t:$ts:${text.hashCode()}"
        }
}

@Immutable
data class FriendItem(
    val uid: String,
    val name: String,
    val avatar: String,
    val online: Boolean,
    val status: String,
)

@Immutable
data class FriendRequestItem(
    val uid: String,
    val name: String,
    val avatar: String,
    val msg: String,
    val ts: Long,
    val incoming: Boolean,
)

@Immutable
data class PinnedMessageItem(
    val topicId: String,
    val topicType: Long,
    val title: String,
    val senderName: String,
)

@Immutable
data class SearchMessageResult(
    val threadId: String,
    val fromMe: Boolean,
    val sender: String,
    val text: String,
    val ts: Long,
    val msgId: String,
    val cliId: String,
)

@Immutable
data class TodoItem(
    val id: String,
    val content: String,
    val done: Boolean,
    val dueMs: Long = 0L,
    val threadId: String = "",
)

@Immutable
data class GroupMemberItem(
    val uid: String,
    val name: String,
    val avatar: String,
    val admin: Boolean,
)

@Immutable
data class GroupInfoData(
    val id: String,
    val name: String,
    val avatar: String,
    val total: Int,
    val desc: String,
    val members: List<GroupMemberItem>,
)

@Immutable
data class UserProfileData(
    val uid: String,
    val name: String,
    val zaloName: String,
    val avatar: String,
    val cover: String,
    val status: String,
    val sdob: String,
    val phone: String,
    val isFriend: Boolean,
    val online: Boolean,
)

@Immutable
data class CallOverlay(
    val isGroup: Boolean,
    val incoming: Boolean,
    val callId: String,
    val peerId: String,
    val peerName: String,
    val peerAvatar: String = "",
    val status: String,
    val video: Boolean,
    val camOn: Boolean = false,
    val peerCamOn: Boolean = false,
    val peerMuted: Boolean = false,
    val frontCamera: Boolean = true,
    val muted: Boolean = false,
    val speakerOff: Boolean = false,
    val connectedAtMs: Long = 0L,
)

@Immutable
data class QrState(
    val statusText: String = "Đang lấy mã QR...",
    val scannedName: String = "",
    val qrBase64: String = "",
    val error: String? = null,
    val loading: Boolean = true,
)

@Immutable
data class SyncState(
    val running: Boolean = false,
    val status: String = "",
    val messages: Long = 0,
    val percent: Int = 0,
)

@Immutable
data class MeProfile(
    val uid: String = "",
    val name: String = "",
    val avatar: String = "",
    val phone: String = "",
    val status: String = "",
)

@Immutable
data class UiSettings(
    val themePref: ThemePref = ThemePref.Auto,
    val accentColorIndex: Int = 0,
    val watchModePref: WatchModePref = WatchModePref.Auto,
    val roundInsetPref: RoundInsetPref = RoundInsetPref.Auto,
    val liquidGlassEnabled: Boolean = true,
    val messageFontScale: Float = 1.0f,
    val sendOnEnter: Boolean = true,
    val classicMode: Boolean = false,
    val showEmojiButton: Boolean = true,
    val showQuickReplies: Boolean = true,
    val showLinkHighlight: Boolean = true,
    val showHiddenChats: Boolean = false,
    val displaySeen: Boolean? = null,
    val hideTyping: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val notifyHidePreview: Boolean = false,
    val messageSoundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val callRingtoneEnabled: Boolean = true,
    val messageRingtoneUri: String = "noti-pop.mp3",
    val callRingtoneUri: String = "ringtone-classic.mp3",
)

object JsonParsers {
    fun parseThreads(arr: JSONArray?): List<ThreadItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<ThreadItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            if (id.isEmpty()) continue
            out.add(
                ThreadItem(
                    id = id,
                    name = o.optString("name", id),
                    last = o.optString("last", ""),
                    avatar = o.optString("avatar", ""),
                    group = o.optBoolean("group", false),
                    oa = o.optBoolean("oa", false),
                    cloud = o.optBoolean("cloud", false),
                    unread = o.optLong("unread", 0L),
                    lastTs = o.optLong("last_ts", 0L),
                    pinned = o.optBoolean("pinned", false),
                    muted = o.optBoolean("muted", false),
                    hidden = o.optBoolean("hidden", false),
                    archived = o.optBoolean("archived", false),
                    lastMine = o.optBoolean("last_mine", false),
                    lastSender = o.optString("last_sender", ""),
                )
            )
        }
        return out
    }

    fun parseMessages(arr: JSONArray?): List<MessageItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<MessageItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(parseMessage(o))
        }
        return out
    }

    fun parseMessage(o: JSONObject): MessageItem {
        val quoteObj = o.optJSONObject("quote")
        val quote = if (quoteObj != null) {
            QuotePreview(
                author = quoteObj.optString("author", ""),
                msg = quoteObj.optString("msg", ""),
            )
        } else {
            null
        }

        val reactArr = o.optJSONArray("reactions")
        val reactions = if (reactArr != null) {
            buildList {
                for (j in 0 until reactArr.length()) {
                    val r = reactArr.optJSONObject(j) ?: continue
                    val icon = r.optString("icon", "")
                    val count = r.optInt("count", 1)
                    if (icon.isNotEmpty()) add(ReactionBadge(icon, count))
                }
            }
        } else {
            emptyList()
        }

        val pollObj = o.optJSONObject("poll")
        val poll = if (pollObj != null) {
            val pollId = pollObj.optLong("poll_id", 0L)
            val question = pollObj.optString("question", "")
            val optsArr = pollObj.optJSONArray("options")
            val opts = if (optsArr != null) {
                buildList {
                    for (j in 0 until optsArr.length()) {
                        val opt = optsArr.optJSONObject(j) ?: continue
                        add(
                            PollOption(
                                id = opt.optLong("id", 0L),
                                title = opt.optString("title", ""),
                                votes = opt.optLong("votes", 0L),
                                voted = opt.optBoolean("voted", false),
                            )
                        )
                    }
                }
            } else {
                emptyList()
            }
            if (pollId > 0L) PollData(pollId, question, opts) else null
        } else {
            null
        }

        val richObj = o.optJSONObject("rich")
        val rich = if (richObj != null) {
            val rows = buildList {
                val arr = richObj.optJSONArray("rows")
                if (arr != null) {
                    for (j in 0 until arr.length()) {
                        val row = arr.optJSONObject(j) ?: continue
                        add(RichRow(row.optString("k", ""), row.optString("v", "")))
                    }
                }
            }
            val buttons = buildList {
                val arr = richObj.optJSONArray("buttons")
                if (arr != null) {
                    for (j in 0 until arr.length()) {
                        val btn = arr.optJSONObject(j) ?: continue
                        add(RichButton(btn.optString("label", ""), btn.optString("url", "")))
                    }
                }
            }
            RichCardData(
                title = richObj.optString("title", ""),
                subtitle = richObj.optString("subtitle", ""),
                banner = richObj.optString("banner", ""),
                rows = rows,
                buttons = buttons,
            )
        } else {
            null
        }

        return MessageItem(
            msgId = o.optString("msg_id", ""),
            cliId = o.optString("cli_id", ""),
            fromMe = o.optBoolean("from_me", false),
            sender = o.optString("sender", ""),
            senderUid = o.optString("sender_uid", ""),
            text = o.optString("text", ""),
            ts = o.optLong("ts", 0L),
            msgType = o.optString("msg_type", ""),
            kind = o.optString("kind", "text").ifBlank { "text" },
            isSystem = o.optBoolean("is_system", false),
            recalled = o.optBoolean("recalled", false),
            photoUrl = o.optString("photo_url", ""),
            photoHdUrl = o.optString("photo_hd_url", ""),
            stickerUrl = o.optString("sticker_url", ""),
            voiceUrl = o.optString("voice_url", ""),
            voiceDurationMs = o.optLong("voice_duration_ms", 0L),
            locationName = o.optString("location_name", ""),
            locationUrl = o.optString("location_url", ""),
            locationCoords = o.optString("location_coords", ""),
            linkUrl = o.optString("link_url", ""),
            linkTitle = o.optString("link_title", ""),
            linkDesc = o.optString("link_desc", ""),
            linkThumb = o.optString("link_thumb", ""),
            callLabel = o.optString("call_label", ""),
            callDuration = o.optLong("call_duration", 0L),
            callIsVideo = o.optBoolean("call_is_video", false),
            contactName = o.optString("contact_name", ""),
            contactPhone = o.optString("contact_phone", ""),
            contactAvatar = o.optString("contact_avatar", ""),
            contactUid = o.optString("contact_uid", ""),
            rich = rich,
            fileName = o.optString("file_name", ""),
            fileSize = o.optLong("file_size", 0L),
            fileUrl = o.optString("file_url", ""),
            quote = quote,
            reactions = reactions,
            poll = poll,
        )
    }

    fun parseFriends(arr: JSONArray?): List<FriendItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<FriendItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uid = o.optString("uid", "").trim()
            if (uid.isEmpty()) continue
            out.add(
                FriendItem(
                    uid = uid,
                    name = o.optString("name", uid),
                    avatar = o.optString("avatar", ""),
                    online = o.optBoolean("online", false),
                    status = o.optString("status", ""),
                )
            )
        }
        return out
    }

    fun parseFriendRequests(arr: JSONArray?): List<FriendRequestItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<FriendRequestItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uid = o.optString("uid", "").trim()
            if (uid.isEmpty()) continue
            out.add(
                FriendRequestItem(
                    uid = uid,
                    name = o.optString("name", uid),
                    avatar = o.optString("avatar", ""),
                    msg = o.optString("msg", ""),
                    ts = o.optLong("ts", 0L),
                    incoming = o.optBoolean("incoming", false),
                )
            )
        }
        return out
    }

    fun parsePinned(arr: JSONArray?): List<PinnedMessageItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<PinnedMessageItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val topicId = o.optString("topicId", o.optString("id", "")).trim()
            val paramsObj = o.optString("params", "").let { raw ->
                runCatching { JSONObject(raw) }.getOrNull()
            } ?: o.optJSONObject("params")
            val title = paramsObj?.optString("title", "")
                ?.ifBlank { o.optString("title", "[Tin nhắn đã ghim]") }
                ?: o.optString("title", "[Tin nhắn đã ghim]")
            val senderName = paramsObj?.optString("senderName", "")
                ?: o.optString("senderName", "")
            val topicType = o.optLong("type", 2L)
            if (topicId.isNotEmpty() || title.isNotEmpty()) {
                out.add(PinnedMessageItem(topicId, topicType, title, senderName))
            }
        }
        return out
    }

    fun parseSearchResults(arr: JSONArray?): List<SearchMessageResult> {
        if (arr == null) return emptyList()
        val out = ArrayList<SearchMessageResult>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                SearchMessageResult(
                    threadId = o.optString("thread_id", ""),
                    fromMe = o.optBoolean("from_me", false),
                    sender = o.optString("sender", ""),
                    text = o.optString("text", ""),
                    ts = o.optLong("ts", 0L),
                    msgId = o.optString("msg_id", ""),
                    cliId = o.optString("cli_id", ""),
                )
            )
        }
        return out
    }

    fun parseGroupInfo(o: JSONObject?): GroupInfoData? {
        if (o == null) return null
        val id = o.optString("id", o.optString("groupId", "")).trim()
        if (id.isEmpty()) return null
        val membersArr = o.optJSONArray("members")
        val members = if (membersArr != null) {
            buildList {
                for (i in 0 until membersArr.length()) {
                    val m = membersArr.optJSONObject(i) ?: continue
                    val uid = m.optString("uid", "").trim()
                    if (uid.isEmpty()) continue
                    add(
                        GroupMemberItem(
                            uid = uid,
                            name = m.optString("name", uid),
                            avatar = m.optString("avatar", ""),
                            admin = m.optBoolean("admin", false),
                        )
                    )
                }
            }
        } else {
            emptyList()
        }
        return GroupInfoData(
            id = id,
            name = o.optString("name", id),
            avatar = o.optString("avatar", ""),
            total = o.optInt("total", members.size),
            desc = o.optString("desc", ""),
            members = members,
        )
    }

    fun parseUserProfile(o: JSONObject?): UserProfileData? {
        if (o == null) return null
        val uid = o.optString("uid", "").trim()
        if (uid.isEmpty()) return null
        return UserProfileData(
            uid = uid,
            name = o.optString("name", uid),
            zaloName = o.optString("zalo_name", ""),
            avatar = o.optString("full_avatar", "").ifBlank { o.optString("avatar", "") },
            cover = o.optString("cover", ""),
            status = o.optString("status", ""),
            sdob = o.optString("sdob", ""),
            phone = o.optString("phone", ""),
            isFriend = o.optBoolean("is_friend", false),
            online = o.optBoolean("online", false),
        )
    }
}
