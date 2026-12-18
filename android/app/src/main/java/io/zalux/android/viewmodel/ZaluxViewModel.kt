package io.zalux.android.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.zalux.android.bridge.EventCallback
import io.zalux.android.bridge.PhotoCache
import io.zalux.android.bridge.ZaloBridge
import io.zalux.android.model.AppScreen
import io.zalux.android.model.CallOverlay
import io.zalux.android.model.FriendItem
import io.zalux.android.model.JsonParsers
import io.zalux.android.model.MainTab
import io.zalux.android.model.MeProfile
import io.zalux.android.model.MessageItem
import io.zalux.android.model.QrState
import io.zalux.android.model.QuotePreview
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThemePref
import io.zalux.android.model.ThreadItem
import io.zalux.android.model.UiSettings
import io.zalux.android.model.WatchModePref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class ZaluxUiState(
    val screen: AppScreen = AppScreen.Booting,
    val activeTab: MainTab = MainTab.Chats,
    val settings: UiSettings = UiSettings(),
    val me: MeProfile = MeProfile(),
    val qr: QrState = QrState(),
    val threads: List<ThreadItem> = emptyList(),
    val threadFilter: String = "",
    val threadsLoading: Boolean = false,
    val threadsError: String? = null,
    val selectedThreadId: String? = null,
    val messages: List<MessageItem> = emptyList(),
    val messagesLoading: Boolean = false,
    val composerText: String = "",
    val replyTo: MessageItem? = null,
    val actionMessage: MessageItem? = null,
    val lightboxUrl: String? = null,
    val typingThreadId: String? = null,
    val friends: List<FriendItem> = emptyList(),
    val friendsFilter: String = "",
    val friendsLoading: Boolean = false,
    val call: CallOverlay? = null,
    val sync: SyncState = SyncState(),
    val toast: String? = null,
    val bootError: String? = null,
)

class ZaluxViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("zalux_ui_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(ZaluxUiState(settings = loadSettings()))
    val state: StateFlow<ZaluxUiState> = _state.asStateFlow()

    private var periodicJob: Job? = null
    private var toastJob: Job? = null
    private var lastSyncThreadReloadMs: Long = 0L
    private var seenFirstSyncChunk: Boolean = false

    private val callback = object : EventCallback {
        override fun onEvent(event: String, payloadJson: String) {
            viewModelScope.launch {
                handleCoreEvent(event, payloadJson)
            }
        }
    }

    init {
        boot()
    }

    private fun loadSettings(): UiSettings {
        return UiSettings(
            themePref = runCatching {
                ThemePref.valueOf(prefs.getString("theme_pref", ThemePref.Auto.name)!!)
            }.getOrDefault(ThemePref.Auto),
            watchModePref = runCatching {
                WatchModePref.valueOf(prefs.getString("watch_pref", WatchModePref.Auto.name)!!)
            }.getOrDefault(WatchModePref.Auto),
            roundInsetPref = runCatching {
                RoundInsetPref.valueOf(prefs.getString("round_pref", RoundInsetPref.Auto.name)!!)
            }.getOrDefault(RoundInsetPref.Auto),
            liquidGlassEnabled = prefs.getBoolean("liquid_glass", true),
            showHiddenChats = prefs.getBoolean("show_hidden", false),
        )
    }

    private fun saveSettings(s: UiSettings) {
        prefs.edit()
            .putString("theme_pref", s.themePref.name)
            .putString("watch_pref", s.watchModePref.name)
            .putString("round_pref", s.roundInsetPref.name)
            .putBoolean("liquid_glass", s.liquidGlassEnabled)
            .putBoolean("show_hidden", s.showHiddenChats)
            .apply()
    }

    fun updateSettings(transform: (UiSettings) -> UiSettings) {
        _state.update { cur ->
            val next = transform(cur.settings)
            saveSettings(next)
            cur.copy(settings = next)
        }
    }

    private fun boot() {
        viewModelScope.launch {
            val dataDir = getApplication<Application>().filesDir.absolutePath
            val initObj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeInit(dataDir, callback))
            }
            if (!initObj.optBoolean("ok", false)) {
                _state.update {
                    it.copy(bootError = initObj.optString("error", "Không thể khởi tạo Zalux"))
                }
                return@launch
            }
            val restoreObj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeRestore())
            }
            val loggedIn = restoreObj.optBoolean("logged_in", false)
            val uid = restoreObj.optString("uid", "")
            if (loggedIn) {
                enterMainScreen(uid, autoSync = false)
            } else {
                _state.update { it.copy(screen = AppScreen.Login) }
                startQr()
            }
        }
    }

    private fun enterMainScreen(uid: String, autoSync: Boolean) {
        _state.update { cur ->
            cur.copy(
                screen = AppScreen.Main,
                me = cur.me.copy(uid = uid.ifBlank { cur.me.uid }),
                qr = QrState(),
                sync = if (autoSync) {
                    SyncState(
                        running = true,
                        status = "Đang đồng bộ tin nhắn từ điện thoại...",
                        messages = 0,
                        percent = 5,
                    )
                } else {
                    cur.sync
                },
            )
        }
        startPeriodicRefresh()
        viewModelScope.launch {
            loadLocalThreads()
            loadOwnProfile()
            refreshThreads()
        }
    }

    private fun startPeriodicRefresh() {
        periodicJob?.cancel()
        periodicJob = viewModelScope.launch {
            while (isActive) {
                delay(45_000L)
                if (_state.value.screen == AppScreen.Main) {
                    refreshThreads(silent = true)
                }
            }
        }
    }

    fun startQr() {
        _state.update {
            it.copy(
                qr = QrState(statusText = "Đang lấy mã QR...", loading = true),
            )
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeQrStart()) }
            if (res.optBoolean("ok", false)) {
                val b64 = res.optString("qr_image", "")
                _state.update {
                    it.copy(
                        qr = it.qr.copy(
                            qrBase64 = b64.ifEmpty { it.qr.qrBase64 },
                            statusText = "Quét mã QR bằng Zalo trên điện thoại",
                            loading = false,
                            error = null,
                        )
                    )
                }
            } else {
                val err = res.optString("error", "Không lấy được mã QR")
                _state.update {
                    it.copy(qr = it.qr.copy(loading = false, error = err, statusText = err))
                }
            }
        }
    }

    private suspend fun loadOwnProfile() {
        val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeOwnProfile()) }
        if (res.optBoolean("ok", false)) {
            _state.update {
                it.copy(
                    me = MeProfile(
                        uid = res.optString("uid", it.me.uid),
                        name = res.optString("name", it.me.name),
                        avatar = res.optString("avatar", it.me.avatar),
                        phone = res.optString("phone", it.me.phone),
                        status = res.optString("status", it.me.status),
                    )
                )
            }
        }
    }

    private suspend fun loadLocalThreads() {
        val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeThreadsLocal()) }
        val local = JsonParsers.parseThreads(res.optJSONArray("threads"))
        if (local.isNotEmpty()) {
            _state.update { it.copy(threads = local) }
        }
    }

    fun refreshThreads(silent: Boolean = false) {
        if (!silent) {
            _state.update { it.copy(threadsLoading = true, threadsError = null) }
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeThreadsRemote()) }
            val list = JsonParsers.parseThreads(res.optJSONArray("threads"))
            val ok = res.optBoolean("ok", false)
            val err = res.optString("error", "").takeIf { it.isNotEmpty() && !ok }
            _state.update { cur ->
                cur.copy(
                    threads = if (list.isNotEmpty() || ok) list else cur.threads,
                    threadsLoading = false,
                    threadsError = if (silent) cur.threadsError else err,
                )
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _state.update { it.copy(activeTab = tab) }
        if (tab == MainTab.Contacts && _state.value.friends.isEmpty() && !_state.value.friendsLoading) {
            loadFriends(force = false)
        }
    }

    fun setThreadFilter(q: String) {
        _state.update { it.copy(threadFilter = q) }
    }

    fun setFriendsFilter(q: String) {
        _state.update { it.copy(friendsFilter = q) }
    }

    fun openThread(threadId: String) {
        _state.update { cur ->
            cur.copy(
                activeTab = MainTab.Chats,
                selectedThreadId = threadId,
                actionMessage = null,
                replyTo = null,
                messagesLoading = true,
                threads = cur.threads.map { t ->
                    if (t.id == threadId) t.copy(unread = 0) else t
                },
            )
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { ZaloBridge.nativeMarkRead(threadId) }
            val localRes = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeHistoryLocal(threadId, 0L, 50))
            }
            val localMsgs = JsonParsers.parseMessages(localRes.optJSONArray("messages"))
            if (_state.value.selectedThreadId == threadId) {
                _state.update { it.copy(messages = localMsgs) }
            }

            val remoteRes = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeHistoryRemote(threadId, 0L, 50))
            }
            val remoteMsgs = JsonParsers.parseMessages(remoteRes.optJSONArray("messages"))
            if (_state.value.selectedThreadId == threadId) {
                _state.update { cur ->
                    cur.copy(
                        messages = if (remoteMsgs.isNotEmpty() || remoteRes.optBoolean("ok", false)) {
                            remoteMsgs
                        } else {
                            cur.messages
                        },
                        messagesLoading = false,
                    )
                }
            }
        }
    }

    fun closeThread() {
        _state.update {
            it.copy(
                selectedThreadId = null,
                actionMessage = null,
                replyTo = null,
                lightboxUrl = null,
            )
        }
    }

    fun loadOlderMessages() {
        val tid = _state.value.selectedThreadId ?: return
        val oldestTs = _state.value.messages.firstOrNull()?.ts ?: return
        if (oldestTs <= 0L) return

        _state.update { it.copy(messagesLoading = true) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeHistoryRemote(tid, oldestTs, 50))
            }
            val older = JsonParsers.parseMessages(res.optJSONArray("messages"))
            if (_state.value.selectedThreadId == tid) {
                _state.update { cur ->
                    val merged = (older + cur.messages)
                        .distinctBy { it.stableKey }
                        .sortedBy { it.ts }
                    cur.copy(messages = merged, messagesLoading = false)
                }
            }
        }
    }

    fun setComposerText(text: String) {
        _state.update { it.copy(composerText = text) }
    }

    fun setReplyTo(msg: MessageItem?) {
        _state.update { it.copy(replyTo = msg, actionMessage = null) }
    }

    fun setActionMessage(msg: MessageItem?) {
        _state.update { it.copy(actionMessage = msg) }
    }

    fun openLightbox(url: String?) {
        _state.update { it.copy(lightboxUrl = url) }
    }

    fun sendText(overrideText: String? = null) {
        val tid = _state.value.selectedThreadId ?: return
        val raw = overrideText ?: _state.value.composerText
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return

        val reply = _state.value.replyTo
        val quoteJson = if (reply != null) {
            JSONObject()
                .put("ownerId", reply.senderUid)
                .put("cliMsgId", reply.cliId)
                .put("globalMsgId", reply.msgId)
                .put("msg", reply.text)
                .put("ts", reply.ts)
                .put("fromD", reply.sender)
                .toString()
        } else {
            ""
        }

        if (overrideText == null) {
            _state.update { it.copy(composerText = "", replyTo = null) }
        } else {
            _state.update { it.copy(replyTo = null) }
        }

        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSendText(tid, trimmed, quoteJson))
            }
            if (res.optBoolean("ok", false)) {
                val updated = JsonParsers.parseMessages(res.optJSONArray("messages"))
                if (_state.value.selectedThreadId == tid && updated.isNotEmpty()) {
                    _state.update { it.copy(messages = updated) }
                }
                loadLocalThreads()
            } else {
                showToast("Gửi lỗi: ${res.optString("error", "Không gửi được")}")
            }
        }
    }

    fun sendAttachmentUri(context: Context, uri: Uri) {
        val tid = _state.value.selectedThreadId ?: return
        viewModelScope.launch {
            showToast("Đang gửi tệp...")
            val tempFile = withContext(Dispatchers.IO) { copyUriToTempFile(context, uri) }
            if (tempFile == null) {
                showToast("Không đọc được tệp đã chọn")
                return@launch
            }
            try {
                val res = withContext(Dispatchers.IO) {
                    parseObj(ZaloBridge.nativeSendFile(tid, tempFile.absolutePath))
                }
                if (res.optBoolean("ok", false)) {
                    val updated = JsonParsers.parseMessages(res.optJSONArray("messages"))
                    if (_state.value.selectedThreadId == tid && updated.isNotEmpty()) {
                        _state.update { it.copy(messages = updated) }
                    }
                    loadLocalThreads()
                    showToast("Đã gửi tệp")
                } else {
                    showToast("Gửi tệp lỗi: ${res.optString("error", "Thất bại")}")
                }
            } finally {
                tempFile.delete()
            }
        }
    }

    private fun copyUriToTempFile(context: Context, uri: Uri): File? {
        return runCatching {
            var name = "upload_${System.currentTimeMillis()}"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val candidate = cursor.getString(idx)
                    if (!candidate.isNullOrBlank()) name = candidate.replace('/', '_')
                }
            }
            val dir = File(context.cacheDir, "zalux_uploads").apply { mkdirs() }
            val out = File(dir, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            out
        }.getOrNull()
    }

    fun reactToMessage(msg: MessageItem, emoji: String) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSendReaction(tid, msg.msgId, msg.cliId, emoji))
            }
            if (res.optBoolean("ok", false)) {
                val updated = JsonParsers.parseMessages(res.optJSONArray("messages"))
                if (_state.value.selectedThreadId == tid && updated.isNotEmpty()) {
                    _state.update { it.copy(messages = updated) }
                }
            } else {
                showToast("Thả cảm xúc lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun recallMessage(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeRecallMessage(tid, msg.msgId, msg.cliId))
            }
            if (res.optBoolean("ok", false)) {
                val updated = JsonParsers.parseMessages(res.optJSONArray("messages"))
                if (_state.value.selectedThreadId == tid && updated.isNotEmpty()) {
                    _state.update { it.copy(messages = updated) }
                }
                loadLocalThreads()
            } else {
                showToast("Thu hồi lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun deleteMessageForMe(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeDeleteMessage(tid, msg.msgId, msg.cliId, msg.senderUid))
            }
            if (res.optBoolean("ok", false)) {
                val updated = JsonParsers.parseMessages(res.optJSONArray("messages"))
                if (_state.value.selectedThreadId == tid && updated.isNotEmpty()) {
                    _state.update { it.copy(messages = updated) }
                }
                loadLocalThreads()
            } else {
                showToast("Xoá lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun votePoll(pollId: Long, optionId: Long) {
        val tid = _state.value.selectedThreadId ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeVotePoll(pollId, optionId))
            }
            if (res.optBoolean("ok", false)) {
                showToast("Đã bình chọn")
                openThread(tid)
            } else {
                showToast("Bình chọn lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun togglePinThread(thread: ThreadItem) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSetPinConversation(thread.id, !thread.pinned))
            }
            if (res.optBoolean("ok", false)) {
                refreshThreads(silent = true)
            } else {
                showToast("Không đổi được ghim: ${res.optString("error", "")}")
            }
        }
    }

    fun loadFriends(force: Boolean) {
        _state.update { it.copy(friendsLoading = true) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeFriendsList(force))
            }
            val list = JsonParsers.parseFriends(res.optJSONArray("friends"))
            _state.update {
                it.copy(
                    friends = if (list.isNotEmpty() || res.optBoolean("ok", false)) list else it.friends,
                    friendsLoading = false,
                )
            }
            if (!res.optBoolean("ok", false)) {
                showToast("Danh bạ: ${res.optString("error", "Không tải được")}")
            }
        }
    }

    fun startSync(full: Boolean) {
        seenFirstSyncChunk = false
        _state.update {
            it.copy(sync = SyncState(running = true, status = "Đang bắt đầu đồng bộ...", messages = 0, percent = 5))
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeSyncStart(full)) }
            if (!res.optBoolean("ok", false)) {
                _state.update { it.copy(sync = SyncState()) }
                showToast("Đồng bộ lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun cancelSync() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { ZaloBridge.nativeSyncCancel() }
            _state.update { it.copy(sync = SyncState()) }
        }
    }

    fun logout(wipe: Boolean) {
        periodicJob?.cancel()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeLogout(wipe)) }
            if (!res.optBoolean("ok", false)) {
                showToast("Đăng xuất lỗi: ${res.optString("error", "")}")
            }
        }
    }

    fun clearMemoryCache() {
        PhotoCache.clear()
        viewModelScope.launch(Dispatchers.IO) { ZaloBridge.nativeShrinkMemory() }
        showToast("Đã giải phóng bộ nhớ đệm")
    }

    fun callInvite(peerUid: String, peerName: String, isGroup: Boolean) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeCallInvite(peerUid, peerName, isGroup))
            }
            if (!res.optBoolean("ok", false)) {
                showToast("Không gọi được: ${res.optString("error", "")}")
            }
        }
    }

    fun callAccept() {
        val c = _state.value.call ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeCallAccept(c.callId, c.isGroup))
            }
            if (!res.optBoolean("ok", false)) {
                showToast("Lỗi nghe máy: ${res.optString("error", "")}")
            }
        }
    }

    fun callDecline() {
        val c = _state.value.call ?: return
        _state.update { it.copy(call = null) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallDecline(c.callId, c.isGroup)
        }
    }

    fun callHangup() {
        val c = _state.value.call ?: return
        _state.update { it.copy(call = null) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallHangup(c.isGroup)
        }
    }

    fun callToggleMute() {
        val c = _state.value.call ?: return
        val next = !c.muted
        _state.update { it.copy(call = c.copy(muted = next)) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallMute(c.callId, next, c.isGroup)
        }
    }

    fun callToggleSpeaker() {
        val c = _state.value.call ?: return
        val next = !c.speakerOff
        _state.update { it.copy(call = c.copy(speakerOff = next)) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallSpeaker(next, c.isGroup)
        }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toast = msg) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(3_500L)
            _state.update { cur -> if (cur.toast == msg) cur.copy(toast = null) else cur }
        }
    }

    fun dismissToast() {
        _state.update { it.copy(toast = null) }
    }

    private suspend fun handleCoreEvent(event: String, payloadJson: String) {
        val p = parseObj(payloadJson)
        when (event) {
            "qr-status" -> {
                val st = p.optString("state", "")
                val img = p.optString("qr_image", "")
                _state.update { cur ->
                    val prev = cur.qr
                    val nextQr = when (st) {
                        "starting" -> prev.copy(statusText = "Đang khởi tạo mã QR...", loading = true)
                        "waiting" -> prev.copy(
                            qrBase64 = img.ifEmpty { prev.qrBase64 },
                            statusText = "Quét mã QR bằng Zalo trên điện thoại",
                            loading = false,
                            error = null,
                        )
                        "scanned" -> {
                            val name = p.optString("name", "")
                            prev.copy(
                                scannedName = name,
                                statusText = if (name.isBlank()) {
                                    "Đã quét! Xác nhận đăng nhập trên điện thoại"
                                } else {
                                    "Đã quét ($name)! Bấm xác nhận trên điện thoại"
                                },
                                loading = false,
                            )
                        }
                        "confirmed" -> prev.copy(statusText = "Đang hoàn tất đăng nhập...", loading = true)
                        "expired" -> prev.copy(
                            statusText = "Mã QR đã hết hạn",
                            error = "Mã QR đã hết hạn. Bấm Lấy mã mới.",
                            loading = false,
                        )
                        "error" -> {
                            val err = p.optString("message", "Lỗi đăng nhập QR")
                            prev.copy(statusText = err, error = err, loading = false)
                        }
                        else -> prev
                    }
                    cur.copy(qr = nextQr)
                }
            }

            "qr-done", "logged-in" -> {
                val uid = p.optString("uid", "")
                val autoSync = p.optBoolean("auto_sync", false)
                enterMainScreen(uid, autoSync)
                showToast("Đăng nhập thành công")
            }

            "session-expired", "logged-out", "data-wiped" -> {
                periodicJob?.cancel()
                PhotoCache.clear()
                _state.update { cur ->
                    cur.copy(
                        screen = AppScreen.Login,
                        threads = emptyList(),
                        messages = emptyList(),
                        friends = emptyList(),
                        selectedThreadId = null,
                        call = null,
                        sync = SyncState(),
                        me = MeProfile(),
                    )
                }
                startQr()
            }

            "sync-progress" -> {
                val running = p.optBoolean("running", false)
                val status = p.optString("status", "")
                val messages = p.optLong("messages", 0L)
                val percent = p.optInt("percent", 0)
                val done = p.optBoolean("done", false)
                val chunkDone = if (p.has("chunk_done")) p.optLong("chunk_done", -1L) else -1L
                _state.update {
                    it.copy(sync = SyncState(running = running, status = status, messages = messages, percent = percent))
                }

                val now = System.currentTimeMillis()
                val firstChunk = chunkDone == 0L && !seenFirstSyncChunk
                val periodic = running && messages > 0 && (now - lastSyncThreadReloadMs) > 15_000L
                val finished = done && !running
                if (firstChunk || periodic || finished) {
                    if (firstChunk) seenFirstSyncChunk = true
                    lastSyncThreadReloadMs = now
                    loadLocalThreads()
                    refreshThreads(silent = true)
                    val activeTid = _state.value.selectedThreadId
                    if (activeTid != null && (finished || _state.value.messages.isEmpty())) {
                        reloadActiveHistoryFromLocal(activeTid)
                    }
                }
            }

            "sync-postprocess-done", "friends-changed" -> {
                loadLocalThreads()
                refreshThreads(silent = true)
                _state.value.selectedThreadId?.let { reloadActiveHistoryFromLocal(it) }
            }

            "chat-event" -> {
                val type = p.optString("type", "")
                val tid = p.optString("thread_id", "")
                when (type) {
                    "ws_reconnected", "ws-reconnected" -> {
                        refreshThreads(silent = true)
                        _state.value.selectedThreadId?.let { openThread(it) }
                    }
                    "typing" -> {
                        if (tid.isNotEmpty() && _state.value.selectedThreadId == tid) {
                            _state.update { it.copy(typingThreadId = tid) }
                            viewModelScope.launch {
                                delay(3_500L)
                                _state.update { cur ->
                                    if (cur.typingThreadId == tid) cur.copy(typingThreadId = null) else cur
                                }
                            }
                        }
                    }
                    "message" -> {
                        val activeTid = _state.value.selectedThreadId
                        if (tid.isNotEmpty() && activeTid == tid) {
                            val formattedObj = p.optJSONObject("formatted") ?: p
                            val incoming = JsonParsers.parseMessage(formattedObj)
                            _state.update { cur ->
                                val exists = cur.messages.any {
                                    (incoming.msgId.isNotEmpty() && it.msgId == incoming.msgId) ||
                                        (incoming.cliId.isNotEmpty() && it.cliId == incoming.cliId)
                                }
                                if (exists) cur else cur.copy(messages = cur.messages + incoming, typingThreadId = null)
                            }
                            withContext(Dispatchers.IO) { ZaloBridge.nativeMarkRead(tid) }
                        }
                        loadLocalThreads()
                    }
                    "reaction", "recall", "delete", "retime", "clear_unread" -> {
                        if (tid.isNotEmpty() && _state.value.selectedThreadId == tid) {
                            reloadActiveHistoryFromLocal(tid)
                        }
                        loadLocalThreads()
                    }
                }
            }

            "call-state" -> applyCallState(p, isGroup = false)
            "group-call-state" -> applyCallState(p, isGroup = true)
        }
    }

    private suspend fun reloadActiveHistoryFromLocal(tid: String) {
        val localRes = withContext(Dispatchers.IO) {
            parseObj(ZaloBridge.nativeHistoryLocal(tid, 0L, 50))
        }
        val items = JsonParsers.parseMessages(localRes.optJSONArray("messages"))
        if (_state.value.selectedThreadId == tid && items.isNotEmpty()) {
            _state.update { it.copy(messages = items) }
        }
    }

    private fun applyCallState(v: JSONObject, isGroup: Boolean) {
        val st = v.optString("state", v.optString("status", ""))
        val low = st.lowercase()
        if (low in setOf("ended", "idle", "declined", "missed", "cancelled", "failed")) {
            _state.update { it.copy(call = null) }
            return
        }
        val callId = v.optString("callId", v.optString("call_id", ""))
        val peerId = v.optString("peerId", v.optString("peer_uid", v.optString("groupId", "")))
        val rawName = v.optString(
            "peerName",
            v.optString("peer_name", v.optString("groupName", v.optString("callerName", ""))),
        )
        val peerName = rawName.ifBlank { peerId.ifBlank { if (isGroup) "Cuộc gọi nhóm" else "Cuộc gọi" } }
        val incoming = low == "ringing" || v.optBoolean("incoming", false)
        val video = v.optBoolean("video", false)
        val prev = _state.value.call

        _state.update {
            it.copy(
                call = CallOverlay(
                    isGroup = isGroup,
                    incoming = incoming,
                    callId = callId,
                    peerId = peerId,
                    peerName = peerName,
                    status = st.ifBlank { "Đang kết nối..." },
                    video = video,
                    muted = prev?.muted ?: false,
                    speakerOff = prev?.speakerOff ?: false,
                )
            )
        }
    }

    private fun parseObj(raw: String): JSONObject {
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }
}
