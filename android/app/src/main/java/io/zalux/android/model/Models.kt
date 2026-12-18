package io.zalux.android.model

import org.json.JSONArray
import org.json.JSONObject

enum class AppScreen {
    Booting,
    Login,
    Main,
}

enum class MainTab {
    Chats,
    Contacts,
    Settings,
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

data class ReactionBadge(
    val icon: String,
    val count: Int,
)

data class QuotePreview(
    val author: String,
    val msg: String,
)

data class PollOption(
    val id: Long,
    val title: String,
    val votes: Long,
    val voted: Boolean,
)

data class PollData(
    val pollId: Long,
    val question: String,
    val options: List<PollOption>,
)

data class MessageItem(
    val msgId: String,
    val cliId: String,
    val fromMe: Boolean,
    val sender: String,
    val senderUid: String,
    val text: String,
    val ts: Long,
    val msgType: String,
    val recalled: Boolean,
    val photoUrl: String,
    val photoHdUrl: String,
    val fileName: String,
    val fileSize: Long,
    val quote: QuotePreview?,
    val reactions: List<ReactionBadge>,
    val poll: PollData?,
) {
    val stableKey: String
        get() = when {
            msgId.isNotEmpty() -> "m:$msgId"
            cliId.isNotEmpty() -> "c:$cliId"
            else -> "t:$ts:${text.hashCode()}"
        }
}

data class FriendItem(
    val uid: String,
    val name: String,
    val avatar: String,
    val online: Boolean,
    val status: String,
)

data class CallOverlay(
    val isGroup: Boolean,
    val incoming: Boolean,
    val callId: String,
    val peerId: String,
    val peerName: String,
    val status: String,
    val video: Boolean,
    val muted: Boolean,
    val speakerOff: Boolean,
)

data class QrState(
    val statusText: String = "Đang lấy mã QR...",
    val scannedName: String = "",
    val qrBase64: String = "",
    val error: String? = null,
    val loading: Boolean = true,
)

data class SyncState(
    val running: Boolean = false,
    val status: String = "",
    val messages: Long = 0,
    val percent: Int = 0,
)

data class MeProfile(
    val uid: String = "",
    val name: String = "",
    val avatar: String = "",
    val phone: String = "",
    val status: String = "",
)

data class UiSettings(
    val themePref: ThemePref = ThemePref.Auto,
    val watchModePref: WatchModePref = WatchModePref.Auto,
    val roundInsetPref: RoundInsetPref = RoundInsetPref.Auto,
    val liquidGlassEnabled: Boolean = true,
    val showHiddenChats: Boolean = false,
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

        return MessageItem(
            msgId = o.optString("msg_id", ""),
            cliId = o.optString("cli_id", ""),
            fromMe = o.optBoolean("from_me", false),
            sender = o.optString("sender", ""),
            senderUid = o.optString("sender_uid", ""),
            text = o.optString("text", ""),
            ts = o.optLong("ts", 0L),
            msgType = o.optString("msg_type", ""),
            recalled = o.optBoolean("recalled", false),
            photoUrl = o.optString("photo_url", ""),
            photoHdUrl = o.optString("photo_hd_url", ""),
            fileName = o.optString("file_name", ""),
            fileSize = o.optLong("file_size", 0L),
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
}
