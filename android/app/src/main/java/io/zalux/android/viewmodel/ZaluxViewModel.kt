package io.zalux.android.viewmodel

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.zalux.android.bridge.EventCallback
import io.zalux.android.bridge.PhotoCache
import io.zalux.android.bridge.VoicePlayer
import io.zalux.android.bridge.ZaloBridge
import io.zalux.android.model.AppScreen
import io.zalux.android.model.CallOverlay
import io.zalux.android.model.FriendItem
import io.zalux.android.model.FriendRequestItem
import io.zalux.android.model.GroupInfoData
import io.zalux.android.model.JsonParsers
import io.zalux.android.model.MainTab
import io.zalux.android.model.MeProfile
import io.zalux.android.model.MessageItem
import io.zalux.android.model.PinnedMessageItem
import io.zalux.android.model.QrState
import io.zalux.android.model.RoundInsetPref
import io.zalux.android.model.SearchMessageResult
import io.zalux.android.model.SyncState
import io.zalux.android.model.ThemePref
import io.zalux.android.model.ThreadFilterTab
import io.zalux.android.model.ThreadItem
import io.zalux.android.model.UiSettings
import io.zalux.android.model.UserProfileData
import io.zalux.android.model.VaultStatus
import io.zalux.android.model.WatchModePref
import io.zalux.android.media.CallMediaEngine
import io.zalux.android.notify.NotificationHelper
import io.zalux.android.storage.VaultStorage
import io.zalux.android.update.UpdateChecker
import io.zalux.android.update.UpdateInfo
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class ZaluxUiState(
    val screen: AppScreen = AppScreen.Booting,
    val demoMode: Boolean = false,
    val activeTab: MainTab = MainTab.Chats,
    val threadFilterTab: ThreadFilterTab = ThreadFilterTab.All,
    val settings: UiSettings = UiSettings(),
    val vaultStatus: VaultStatus = VaultStatus(),
    val vaultBusy: Boolean = false,
    val vaultUnlockError: String? = null,
    val vaultMigrationBannerDismissed: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val me: MeProfile = MeProfile(),
    val qr: QrState = QrState(),
    val threads: List<ThreadItem> = emptyList(),
    val threadFilter: String = "",
    val threadsLoading: Boolean = false,
    val threadsError: String? = null,
    val selectedThreadId: String? = null,
    val messages: List<MessageItem> = emptyList(),
    val messagesLoading: Boolean = false,
    val loadingOlder: Boolean = false,
    val scrollToBottomNonce: Int = 0,
    val pinnedMessages: List<PinnedMessageItem> = emptyList(),
    val replyTo: MessageItem? = null,
    val actionMessage: MessageItem? = null,
    val forwardMessage: MessageItem? = null,
    val lightboxUrl: String? = null,
    val typingThreadId: String? = null,
    val playingVoiceKey: String? = null,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<SearchMessageResult> = emptyList(),
    val searchLoading: Boolean = false,
    val groupInfoDialog: GroupInfoData? = null,
    val userProfileDialog: UserProfileData? = null,
    val createPollOpen: Boolean = false,
    val todoDialogOpen: Boolean = false,
    val todos: List<io.zalux.android.model.TodoItem> = emptyList(),
    val todosLoading: Boolean = false,
    val contactCardOpen: Boolean = false,
    val createGroupOpen: Boolean = false,
    val groupInviteLink: String = "",
    val muteDialogThread: ThreadItem? = null,
    val friends: List<FriendItem> = emptyList(),
    val friendRequests: List<FriendRequestItem> = emptyList(),
    val phoneLookupResult: UserProfileData? = null,
    val phoneLookupError: String? = null,
    val friendsFilter: String = "",
    val friendsLoading: Boolean = false,
    val call: CallOverlay? = null,
    val sync: SyncState = SyncState(),
    val updateInfo: UpdateInfo? = null,
    val updateChecking: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateProgress: Int = 0,
    val toast: String? = null,
    val bootError: String? = null,
)

class ZaluxViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("zalux_ui_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        ZaluxUiState(
            settings = loadSettings(application),
            me = loadCachedMe(),
            hasNotificationPermission = NotificationHelper.hasNotificationPermission(application),
        )
    )
    val state: StateFlow<ZaluxUiState> = _state.asStateFlow()

    private var periodicJob: Job? = null
    private var toastJob: Job? = null
    private var localThreadsDebounceJob: Job? = null
    private var searchJob: Job? = null
    private var lastSyncThreadReloadMs: Long = 0L
    private var seenFirstSyncChunk: Boolean = false
    private val chatDrafts = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun getDraft(threadId: String): String = chatDrafts[threadId] ?: ""

    fun setDraft(threadId: String, text: String) {
        if (text.isEmpty()) chatDrafts.remove(threadId) else chatDrafts[threadId] = text
    }

    @Volatile
    private var appInForeground: Boolean = true

    @Volatile
    private var sessionVaultPassword: String? = null

    private val callback = object : EventCallback {
        override fun onEvent(event: String, payloadJson: String) {
            viewModelScope.launch(Dispatchers.Default) {
                handleCoreEvent(event, payloadJson)
            }
        }
    }

    init {
        PhotoCache.init(application)
        NotificationHelper.ensureChannels(application)
        sessionVaultPassword = prefs.getString("vault_pass_cache", null)
        boot()
    }

    override fun onCleared() {
        VoicePlayer.stop()
        CallMediaEngine.stopAll(getApplication())
        NotificationHelper.stopCallRinging(getApplication())
        super.onCleared()
    }

    private fun loadSettings(app: Application): UiSettings {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val defaultGlass = !isLowRam && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        return UiSettings(
            themePref = runCatching {
                ThemePref.valueOf(prefs.getString("theme_pref", ThemePref.Auto.name)!!)
            }.getOrDefault(ThemePref.Auto),
            accentColorIndex = prefs.getInt("accent_color_idx", 0),
            watchModePref = runCatching {
                WatchModePref.valueOf(prefs.getString("watch_pref", WatchModePref.Auto.name)!!)
            }.getOrDefault(WatchModePref.Auto),
            roundInsetPref = runCatching {
                RoundInsetPref.valueOf(prefs.getString("round_pref", RoundInsetPref.Auto.name)!!)
            }.getOrDefault(RoundInsetPref.Auto),
            liquidGlassEnabled = if (prefs.contains("liquid_glass")) {
                prefs.getBoolean("liquid_glass", defaultGlass)
            } else {
                defaultGlass
            },
            showHiddenChats = prefs.getBoolean("show_hidden", false),
            messageFontScale = prefs.getFloat("msg_font_scale", 1.0f),
            sendOnEnter = prefs.getBoolean("send_on_enter", true),
            classicMode = prefs.getBoolean("classic_mode", false),
            showEmojiButton = prefs.getBoolean("show_emoji_btn", true),
            showQuickReplies = prefs.getBoolean("show_quick_replies", true),
            showLinkHighlight = prefs.getBoolean("show_link_highlight", true),
            notificationsEnabled = prefs.getBoolean("notif_enabled", true),
            notifyHidePreview = prefs.getBoolean("notify_hide_preview", false),
            messageSoundEnabled = prefs.getBoolean("msg_sound_enabled", true),
            vibrationEnabled = prefs.getBoolean("vibration_enabled", true),
            callRingtoneEnabled = prefs.getBoolean("call_ringtone_enabled", true),
            hideTyping = prefs.getBoolean("hide_typing", false),
            messageRingtoneUri = prefs.getString("msg_ringtone_uri", "noti-pop.mp3") ?: "noti-pop.mp3",
            callRingtoneUri = prefs.getString("call_ringtone_uri", "ringtone-classic.mp3") ?: "ringtone-classic.mp3",
        )
    }

    private fun saveSettings(s: UiSettings) {
        prefs.edit()
            .putString("theme_pref", s.themePref.name)
            .putInt("accent_color_idx", s.accentColorIndex)
            .putString("watch_pref", s.watchModePref.name)
            .putString("round_pref", s.roundInsetPref.name)
            .putBoolean("liquid_glass", s.liquidGlassEnabled)
            .putBoolean("show_hidden", s.showHiddenChats)
            .putFloat("msg_font_scale", s.messageFontScale)
            .putBoolean("send_on_enter", s.sendOnEnter)
            .putBoolean("classic_mode", s.classicMode)
            .putBoolean("show_emoji_btn", s.showEmojiButton)
            .putBoolean("show_quick_replies", s.showQuickReplies)
            .putBoolean("show_link_highlight", s.showLinkHighlight)
            .putBoolean("notif_enabled", s.notificationsEnabled)
            .putBoolean("notify_hide_preview", s.notifyHidePreview)
            .putBoolean("msg_sound_enabled", s.messageSoundEnabled)
            .putBoolean("vibration_enabled", s.vibrationEnabled)
            .putBoolean("call_ringtone_enabled", s.callRingtoneEnabled)
            .putBoolean("hide_typing", s.hideTyping)
            .putString("msg_ringtone_uri", s.messageRingtoneUri)
            .putString("call_ringtone_uri", s.callRingtoneUri)
            .apply()
    }

    fun updateSettings(transform: (UiSettings) -> UiSettings) {
        _state.update { cur ->
            val next = transform(cur.settings)
            saveSettings(next)
            cur.copy(settings = next)
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        val app = getApplication<Application>()
        if (inForeground) {
            refreshPermissionAndVaultStatus()
        } else if (_state.value.screen == AppScreen.Main) {
            viewModelScope.launch(Dispatchers.IO) {
                PhotoCache.trimToHalf()
                runCatching { ZaloBridge.nativeShrinkMemory() }
                if (VaultStorage.needsAutoMigration(app)) {
                    VaultStorage.exportVault(app, sessionVaultPassword, checkpointFirst = true)
                    refreshVaultStatus()
                }
            }
        }
    }

    fun refreshPermissionAndVaultStatus() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { VaultStorage.getStatus(app) }
            val hasNotif = NotificationHelper.hasNotificationPermission(app)
            _state.update {
                it.copy(
                    vaultStatus = status,
                    hasNotificationPermission = hasNotif,
                )
            }
            if (_state.value.screen == AppScreen.VaultUnlock && status.hasPermission) {
                val mode = withContext(Dispatchers.IO) { VaultStorage.peekVaultMode() }
                if (mode == VaultStorage.MODE_DEVICE_KEY.toInt()) {
                    unlockVault(null)
                }
            }
        }
    }

    fun dismissMigrationBanner() {
        _state.update { it.copy(vaultMigrationBannerDismissed = true) }
    }

    fun refreshVaultStatus() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { VaultStorage.getStatus(app) }
            _state.update { it.copy(vaultStatus = status) }
        }
    }

    private fun loadCachedMe(): MeProfile {
        return MeProfile(
            uid = prefs.getString("me_uid", "") ?: "",
            name = prefs.getString("me_name", "") ?: "",
            avatar = prefs.getString("me_avatar", "") ?: "",
            phone = prefs.getString("me_phone", "") ?: "",
            status = prefs.getString("me_status", "") ?: "",
        )
    }

    private fun saveCachedMe(me: MeProfile) {
        prefs.edit()
            .putString("me_uid", me.uid)
            .putString("me_name", me.name)
            .putString("me_avatar", me.avatar)
            .putString("me_phone", me.phone)
            .putString("me_status", me.status)
            .apply()
    }

    private fun boot() {
        val cachedAvatar = _state.value.me.avatar
        if (cachedAvatar.isNotBlank()) {
            viewModelScope.launch { PhotoCache.load(cachedAvatar, 128) }
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val needsRestore = withContext(Dispatchers.IO) {
                !VaultStorage.hasLocalData(app) &&
                    VaultStorage.hasStoragePermission(app) &&
                    VaultStorage.hasExternalVault()
            }
            if (needsRestore) {
                val mode = withContext(Dispatchers.IO) { VaultStorage.peekVaultMode() }
                if (mode == VaultStorage.MODE_USER_PASSWORD.toInt()) {
                    _state.update { it.copy(screen = AppScreen.VaultUnlock, vaultUnlockError = null) }
                    return@launch
                } else if (mode == VaultStorage.MODE_DEVICE_KEY.toInt()) {
                    val res = VaultStorage.importVault(app, null)
                    if (res.isSuccess) {
                        showToast("Đã tự động khôi phục dữ liệu từ Vault!")
                    } else {
                        _state.update {
                            it.copy(
                                screen = AppScreen.VaultUnlock,
                                vaultUnlockError = "Không tự giải mã được với khoá thiết bị. Nhập mật khẩu Vault (nếu có) hoặc bỏ qua.",
                            )
                        }
                        return@launch
                    }
                }
            }

            finishNativeInitAndRestore()
        }
    }

    fun unlockVault(password: String?) {
        val app = getApplication<Application>()
        _state.update { it.copy(vaultBusy = true, vaultUnlockError = null) }
        viewModelScope.launch {
            val res = VaultStorage.importVault(app, password?.trim())
            if (res.isSuccess) {
                if (!password.isNullOrBlank()) {
                    sessionVaultPassword = password.trim()
                    prefs.edit().putString("vault_pass_cache", sessionVaultPassword).apply()
                }
                _state.update { it.copy(vaultBusy = false, screen = AppScreen.Booting) }
                showToast("Đã giải mã & khôi phục dữ liệu Vault!")
                finishNativeInitAndRestore()
            } else {
                _state.update {
                    it.copy(
                        vaultBusy = false,
                        vaultUnlockError = res.exceptionOrNull()?.message ?: "Sai mật khẩu hoặc không giải mã được Vault",
                    )
                }
            }
        }
    }

    fun skipVaultUnlock() {
        viewModelScope.launch {
            _state.update { it.copy(screen = AppScreen.Booting, vaultUnlockError = null) }
            finishNativeInitAndRestore()
        }
    }

    private suspend fun finishNativeInitAndRestore() {
        val app = getApplication<Application>()
        val dataDir = app.filesDir.absolutePath
        val (initObj, restoreObj) = withContext(Dispatchers.IO) {
            val init = parseObj(ZaloBridge.nativeInit(dataDir, callback))
            if (!init.optBoolean("ok", false)) return@withContext init to null
            init to parseObj(ZaloBridge.nativeRestore())
        }
        if (!initObj.optBoolean("ok", false) || restoreObj == null) {
            _state.update {
                it.copy(bootError = initObj.optString("error", "Không thể khởi tạo Zalux"))
            }
            return
        }
        val loggedIn = restoreObj.optBoolean("logged_in", false)
        val uid = restoreObj.optString("uid", "")
        if (loggedIn) {
            enterMainScreen(uid, autoSync = false)
            launchAutoMigration()
        } else {
            _state.update { it.copy(screen = AppScreen.Login) }
            startQr()
        }
    }

    private fun launchAutoMigration() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            delay(12_000L)
            val needed = withContext(Dispatchers.IO) { VaultStorage.needsAutoMigration(app) }
            if (needed) {
                VaultStorage.exportVault(app, sessionVaultPassword, checkpointFirst = true)
                refreshVaultStatus()
            }
        }
    }

    fun exportVaultNow(newPassword: String?) {
        val app = getApplication<Application>()
        val clean = newPassword?.trim()?.takeIf { it.isNotEmpty() }
        if (clean != null) {
            sessionVaultPassword = clean
            prefs.edit().putString("vault_pass_cache", clean).apply()
        }
        _state.update { it.copy(vaultBusy = true) }
        viewModelScope.launch {
            val res = VaultStorage.exportVault(app, sessionVaultPassword, checkpointFirst = true)
            _state.update { it.copy(vaultBusy = false) }
            refreshVaultStatus()
            if (res.isSuccess) {
                showToast("Đã sao lưu Vault mã hoá vào Documents/Zalux!")
            } else {
                showToast("Lỗi sao lưu Vault: ${res.exceptionOrNull()?.message ?: ""}")
            }
        }
    }

    fun setVaultPasswordAndBackup(password: String) {
        val clean = password.trim()
        sessionVaultPassword = clean.takeIf { it.isNotEmpty() }
        if (sessionVaultPassword != null) {
            prefs.edit().putString("vault_pass_cache", sessionVaultPassword).apply()
        } else {
            prefs.edit().remove("vault_pass_cache").apply()
        }
        exportVaultNow(clean)
    }

    fun previewSound(uri: String, isCall: Boolean) {
        NotificationHelper.previewRingtone(getApplication(), uri, isCall)
    }

    fun getRingtoneLabel(uri: String, isCall: Boolean): String {
        return NotificationHelper.getRingtoneTitle(getApplication(), uri, isCall)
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
        viewModelScope.launch { loadLocalThreads() }
        loadOwnProfile()
        refreshThreads(silent = _state.value.threads.isNotEmpty())
        viewModelScope.launch { loadDisplaySeen() }
        viewModelScope.launch {
            delay(3_500L)
            refreshVaultStatus()
            checkForUpdates(manual = false)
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
                    it.copy(
                        qr = it.qr.copy(
                            statusText = err,
                            error = err,
                            loading = false,
                        )
                    )
                }
            }
        }
    }

    fun saveQrPhoto(base64: String) {
        viewModelScope.launch {
            val res = PhotoCache.saveQrToGallery(getApplication(), base64)
            showToast(res.getOrElse { "Lỗi lưu QR: ${it.message}" })
        }
    }

    fun setActiveTab(tab: MainTab) {
        _state.update { it.copy(activeTab = tab) }
        if (tab == MainTab.Contacts) {
            if (_state.value.friends.isEmpty()) loadFriends(force = false)
            if (_state.value.friendRequests.isEmpty()) loadFriendRequests()
        } else if (tab == MainTab.Settings) {
            refreshPermissionAndVaultStatus()
        }
    }

    fun setThreadFilterTab(tab: ThreadFilterTab) {
        _state.update { it.copy(threadFilterTab = tab) }
    }

    fun setThreadFilter(q: String) {
        _state.update { it.copy(threadFilter = q) }
    }

    fun setFriendsFilter(q: String) {
        _state.update { it.copy(friendsFilter = q) }
    }

    fun loadOwnProfile() {
        viewModelScope.launch {
            val (me, ok) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeOwnProfile())
                if (!obj.optBoolean("ok", false)) return@withContext null to false
                MeProfile(
                    uid = obj.optString("uid", ""),
                    name = obj.optString("name", ""),
                    avatar = obj.optString("avatar", ""),
                    phone = obj.optString("phone", ""),
                    status = obj.optString("status", ""),
                ) to true
            }
            if (ok && me != null) {
                saveCachedMe(me)
                _state.update { cur -> cur.copy(me = me) }
                if (me.avatar.isNotBlank()) {
                    viewModelScope.launch { PhotoCache.load(me.avatar, 128) }
                }
            }
        }
    }

    fun scheduleLocalThreadsReload() {
        localThreadsDebounceJob?.cancel()
        localThreadsDebounceJob = viewModelScope.launch {
            delay(900L)
            loadLocalThreads()
        }
    }

    suspend fun loadLocalThreads() {
        val list = withContext(Dispatchers.IO) {
            val obj = parseObj(ZaloBridge.nativeThreadsLocal())
            withContext(Dispatchers.Default) {
                JsonParsers.parseThreads(obj.optJSONArray("threads"))
            }
        }
        if (list.isNotEmpty()) {
            _state.update { it.copy(threads = list, threadsError = null) }
            list.take(8).forEach { t ->
                if (t.avatar.isNotBlank()) {
                    viewModelScope.launch { PhotoCache.load(t.avatar, 96) }
                }
            }
        }
    }

    fun refreshThreads(silent: Boolean = false) {
        if (!silent) {
            _state.update { it.copy(threadsLoading = true, threadsError = null) }
        }
        viewModelScope.launch {
            val (list, ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeThreadsRemote())
                val parsed = withContext(Dispatchers.Default) {
                    JsonParsers.parseThreads(obj.optJSONArray("threads"))
                }
                Triple(parsed, obj.optBoolean("ok", false), obj.optString("error", ""))
            }
            _state.update { cur ->
                val merged = if (list.isNotEmpty()) list else cur.threads
                cur.copy(
                    threads = merged,
                    threadsLoading = false,
                    threadsError = if (!ok && !silent) err.ifBlank { null } else null,
                )
            }
        }
    }

    fun enterDemoMode() {
        viewModelScope.launch(Dispatchers.IO) { ZaloBridge.nativeQrCancel() }
        val now = System.currentTimeMillis()
        val demoThreads = listOf(
            ThreadItem(
                id = "demo_1",
                name = "Minh Anh",
                last = "Chiều nay rảnh đi cà phê không?",
                avatar = "",
                group = false,
                oa = false,
                cloud = false,
                unread = 2,
                lastTs = now - 60_000L,
                pinned = true,
                muted = false,
                hidden = false,
                archived = false,
                lastMine = false,
                lastSender = "Minh Anh",
            ),
            ThreadItem(
                id = "demo_group",
                name = "Nhóm Thiết Kế Zalux",
                last = "@Bạn xem giúp bản giao diện mới nhé!",
                avatar = "",
                group = true,
                oa = false,
                cloud = false,
                unread = 5,
                lastTs = now - 300_000L,
                pinned = false,
                muted = false,
                hidden = false,
                archived = false,
                lastMine = false,
                lastSender = "Khánh Linh",
            ),
            ThreadItem(
                id = "demo_cloud",
                name = "Cloud của tôi",
                last = "Bản ghi chú thiết kế v2.3.0",
                avatar = "",
                group = false,
                oa = false,
                cloud = true,
                unread = 0,
                lastTs = now - 3_600_000L,
                pinned = false,
                muted = false,
                hidden = false,
                archived = false,
                lastMine = true,
                lastSender = "Bạn",
            ),
        )
        val demoFriends = listOf(
            FriendItem(uid = "demo_1", name = "Minh Anh", avatar = "", online = true, status = "Đang hoạt động"),
            FriendItem(uid = "demo_2", name = "Khánh Linh", avatar = "", online = true, status = "Thiết kế UI/UX"),
            FriendItem(uid = "demo_3", name = "Hoàng Nam", avatar = "", online = false, status = ""),
        )
        _state.update { cur ->
            ZaluxUiState(
                screen = AppScreen.Main,
                demoMode = true,
                settings = cur.settings,
                me = MeProfile(
                    uid = "demo_me",
                    name = "Tài khoản Demo",
                    avatar = "",
                    status = "Chế độ dùng thử (không cần đăng nhập)",
                ),
                threads = demoThreads,
                friends = demoFriends,
                toast = "Đang dùng chế độ Demo — không cần đăng nhập",
            )
        }
    }

    private fun demoMessagesFor(threadId: String): List<MessageItem> {
        val now = System.currentTimeMillis()
        return when (threadId) {
            "demo_1" -> listOf(
                MessageItem(
                    msgId = "d1_1", cliId = "dc1_1", fromMe = false, sender = "Minh Anh", senderUid = "demo_1",
                    text = "Chào bạn! Giao diện Liquid Glass mới mượt quá 😍",
                    ts = now - 900_000L, msgType = "chat.text", kind = "text",
                    reactions = listOf(io.zalux.android.model.ReactionBadge("/-heart", 1)),
                ),
                MessageItem(
                    msgId = "d1_2", cliId = "dc1_2", fromMe = true, sender = "Bạn", senderUid = "demo_me",
                    text = "Mình đang test chế độ Demo trên Zalux Android nè! Thử nhấn giữ để thả cảm xúc xem.",
                    ts = now - 600_000L, msgType = "chat.text", kind = "text",
                    quote = io.zalux.android.model.QuotePreview("Minh Anh", "Giao diện Liquid Glass mới mượt quá 😍"),
                    reactions = listOf(io.zalux.android.model.ReactionBadge("/-strong", 2)),
                ),
                MessageItem(
                    msgId = "d1_3", cliId = "dc1_3", fromMe = false, sender = "Minh Anh", senderUid = "demo_1",
                    text = "Xem repo ở đây: https://github.com/KimKhoaDev/zalux-r",
                    ts = now - 120_000L, msgType = "chat.text", kind = "text",
                ),
                MessageItem(
                    msgId = "d1_4", cliId = "dc1_4", fromMe = false, sender = "Minh Anh", senderUid = "demo_1",
                    text = "Chiều nay rảnh đi cà phê không?",
                    ts = now - 60_000L, msgType = "chat.text", kind = "text",
                ),
            )
            "demo_group" -> listOf(
                MessageItem(
                    msgId = "dg_1", cliId = "dgc_1", fromMe = false, sender = "Khánh Linh", senderUid = "demo_2",
                    text = "Mọi người bình chọn màu chủ đạo mới nhé!",
                    ts = now - 600_000L, msgType = "group.poll", kind = "poll",
                    poll = io.zalux.android.model.PollData(
                        pollId = 1001L,
                        question = "Màu nhấn đẹp nhất cho Zalux?",
                        options = listOf(
                            io.zalux.android.model.PollOption(1L, "Xanh Zalo", 5L, true),
                            io.zalux.android.model.PollOption(2L, "Tím Liquid", 3L, false),
                            io.zalux.android.model.PollOption(3L, "Xanh Ngọc", 2L, false),
                        ),
                    ),
                ),
                MessageItem(
                    msgId = "dg_2", cliId = "dgc_2", fromMe = false, sender = "Khánh Linh", senderUid = "demo_2",
                    text = "@Bạn xem giúp bản giao diện mới nhé!",
                    ts = now - 300_000L, msgType = "chat.text", kind = "text",
                ),
            )
            else -> listOf(
                MessageItem(
                    msgId = "dc_1", cliId = "dcc_1", fromMe = true, sender = "Bạn", senderUid = "demo_me",
                    text = "Bản ghi chú thiết kế v2.3.0 — Chế độ Demo hoạt động offline hoàn toàn.",
                    ts = now - 3_600_000L, msgType = "chat.text", kind = "text",
                ),
            )
        }
    }

    fun openThread(threadId: String) {
        VoicePlayer.stop()
        NotificationHelper.cancelThreadNotification(getApplication(), threadId)
        if (_state.value.demoMode) {
            val msgs = demoMessagesFor(threadId)
            _state.update { cur ->
                cur.copy(
                    selectedThreadId = threadId,
                    messages = msgs,
                    messagesLoading = false,
                    pinnedMessages = emptyList(),
                    replyTo = null,
                    actionMessage = null,
                    typingThreadId = null,
                    playingVoiceKey = null,
                    searchOpen = false,
                    threads = cur.threads.map { if (it.id == threadId) it.copy(unread = 0) else it },
                    scrollToBottomNonce = cur.scrollToBottomNonce + 1,
                )
            }
            return
        }
        _state.update { cur ->
            val switching = cur.selectedThreadId != threadId
            cur.copy(
                selectedThreadId = threadId,
                messages = if (switching) emptyList() else cur.messages,
                messagesLoading = switching || cur.messages.isEmpty(),
                pinnedMessages = if (switching) emptyList() else cur.pinnedMessages,
                replyTo = null,
                actionMessage = null,
                typingThreadId = null,
                playingVoiceKey = null,
                searchOpen = false,
            )
        }
        viewModelScope.launch {
            val localMsgs = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeHistoryLocal(threadId, 0L, 40))
                withContext(Dispatchers.Default) {
                    JsonParsers.parseMessages(obj.optJSONArray("messages"))
                }
            }
            if (_state.value.selectedThreadId == threadId && localMsgs.isNotEmpty()) {
                _state.update { cur ->
                    val changed = cur.messages != localMsgs
                    cur.copy(
                        messages = if (changed) localMsgs else cur.messages,
                        messagesLoading = false,
                        scrollToBottomNonce = if (changed) cur.scrollToBottomNonce + 1 else cur.scrollToBottomNonce,
                    )
                }
            }

            withContext(Dispatchers.IO) {
                ZaloBridge.nativeMarkRead(threadId)
            }

            val (remoteMsgs, ok) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeHistoryRemote(threadId, 0L, 40))
                val parsed = withContext(Dispatchers.Default) {
                    JsonParsers.parseMessages(obj.optJSONArray("messages"))
                }
                parsed to obj.optBoolean("ok", false)
            }
            if (_state.value.selectedThreadId == threadId) {
                _state.update { cur ->
                    val candidate = if (remoteMsgs.isNotEmpty() || ok) remoteMsgs else cur.messages
                    val changed = candidate != cur.messages
                    cur.copy(
                        messages = if (changed) candidate else cur.messages,
                        messagesLoading = false,
                        scrollToBottomNonce = if (changed) cur.scrollToBottomNonce + 1 else cur.scrollToBottomNonce,
                    )
                }
                loadPinnedMessages(threadId)
                scheduleLocalThreadsReload()
            }
        }
    }

    fun closeThread() {
        VoicePlayer.stop()
        _state.update {
            it.copy(
                selectedThreadId = null,
                replyTo = null,
                actionMessage = null,
                typingThreadId = null,
                playingVoiceKey = null,
                pinnedMessages = emptyList(),
                groupInfoDialog = null,
                createPollOpen = false,
            )
        }
    }

    fun loadOlderMessages() {
        val tid = _state.value.selectedThreadId ?: return
        val firstTs = _state.value.messages.firstOrNull()?.ts ?: return
        if (firstTs <= 0L || _state.value.loadingOlder) return
        _state.update { it.copy(loadingOlder = true) }
        viewModelScope.launch {
            val older = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeHistoryRemote(tid, firstTs, 40))
                withContext(Dispatchers.Default) {
                    JsonParsers.parseMessages(obj.optJSONArray("messages"))
                }
            }
            if (_state.value.selectedThreadId == tid) {
                _state.update { cur ->
                    if (older.isEmpty()) return@update cur.copy(loadingOlder = false)
                    val existingKeys = cur.messages.mapTo(HashSet()) { it.stableKey }
                    val merged = older.filter { it.stableKey !in existingKeys } + cur.messages
                    cur.copy(messages = merged, loadingOlder = false)
                }
            }
        }
    }

    fun sendText(rawText: String) {
        val tid = _state.value.selectedThreadId ?: return
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val reply = _state.value.replyTo
        val tempCliId = "tmp_${System.currentTimeMillis()}"
        val quotePreview = reply?.let {
            io.zalux.android.model.QuotePreview(
                author = it.sender.ifBlank { if (it.fromMe) "Bạn" else "Zalo" },
                msg = it.text.ifBlank { "[Đính kèm]" },
            )
        }
        val quoteJson = if (reply != null) {
            JSONObject().apply {
                put("msg_id", reply.msgId)
                put("cli_id", reply.cliId)
                put("sender_uid", reply.senderUid)
                put("sender", reply.sender)
                put("text", reply.text)
                put("ts", reply.ts)
            }.toString()
        } else {
            ""
        }

        val optimistic = MessageItem(
            msgId = "",
            cliId = tempCliId,
            fromMe = true,
            sender = _state.value.me.name.ifBlank { "Bạn" },
            senderUid = _state.value.me.uid,
            text = clean,
            ts = System.currentTimeMillis(),
            msgType = "chat.text",
            kind = "text",
            quote = quotePreview,
            sending = true,
        )
        _state.update { cur ->
            val idx = cur.threads.indexOfFirst { it.id == tid }
            val nextThreads = if (idx >= 0) {
                val old = cur.threads[idx]
                cur.threads.toMutableList().apply {
                    removeAt(idx)
                    add(0, old.copy(last = clean, lastTs = optimistic.ts, lastMine = true))
                }
            } else cur.threads
            cur.copy(
                messages = cur.messages + optimistic.copy(sending = cur.demoMode.not()),
                threads = nextThreads,
                replyTo = null,
                scrollToBottomNonce = cur.scrollToBottomNonce + 1,
            )
        }
        if (_state.value.demoMode) return

        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSendText(tid, clean, quoteJson))
                Pair(obj.optBoolean("ok", false), obj.optString("error", ""))
            }
            if (!ok) {
                _state.update { cur ->
                    cur.copy(messages = cur.messages.filterNot { it.cliId == tempCliId })
                }
                showToast("Gửi thất bại: $err")
            } else {
                _state.update { cur ->
                    cur.copy(
                        messages = cur.messages.map { m ->
                            if (m.cliId == tempCliId) m.copy(sending = false) else m
                        },
                    )
                }
                scheduleLocalThreadsReload()
            }
        }
    }

    fun sendMediaUri(uri: Uri, isPhoto: Boolean = false) {
        val tid = _state.value.selectedThreadId ?: return
        val tempCliId = "tmp_media_${System.currentTimeMillis()}"
        val label = if (isPhoto) "ảnh" else "tệp"
        val optimistic = MessageItem(
            msgId = "",
            cliId = tempCliId,
            fromMe = true,
            sender = _state.value.me.name.ifBlank { "Bạn" },
            senderUid = _state.value.me.uid,
            text = "",
            ts = System.currentTimeMillis(),
            msgType = if (isPhoto) "chat.photo" else "chat.file",
            kind = if (isPhoto) "photo" else "file",
            sending = true,
        )
        _state.update { cur ->
            cur.copy(
                messages = cur.messages + optimistic,
                scrollToBottomNonce = cur.scrollToBottomNonce + 1,
            )
        }
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { copyUriToCache(uri) }
            if (path == null) {
                _state.update { cur ->
                    cur.copy(messages = cur.messages.filterNot { it.cliId == tempCliId })
                }
                showToast("Không đọc được $label đã chọn")
                return@launch
            }
            sendLocalFilePath(tid, path, label = label, tempCliId = tempCliId)
        }
    }

    fun sendVoiceFile(file: File) {
        val tid = _state.value.selectedThreadId ?: run {
            runCatching { file.delete() }
            return
        }
        val tempCliId = "tmp_voice_${System.currentTimeMillis()}"
        val optimistic = MessageItem(
            msgId = "",
            cliId = tempCliId,
            fromMe = true,
            sender = _state.value.me.name.ifBlank { "Bạn" },
            senderUid = _state.value.me.uid,
            text = "",
            ts = System.currentTimeMillis(),
            msgType = "chat.voice",
            kind = "voice",
            sending = true,
        )
        _state.update { cur ->
            cur.copy(
                messages = cur.messages + optimistic,
                scrollToBottomNonce = cur.scrollToBottomNonce + 1,
            )
        }
        viewModelScope.launch {
            sendLocalFilePath(tid, file.absolutePath, label = "ghi âm", tempCliId = tempCliId)
        }
    }

    private suspend fun sendLocalFilePath(
        tid: String,
        path: String,
        label: String,
        tempCliId: String? = null,
    ) {
        val (msgs, ok, err) = withContext(Dispatchers.IO) {
            val obj = parseObj(ZaloBridge.nativeSendFile(tid, path))
            val parsed = withContext(Dispatchers.Default) {
                JsonParsers.parseMessages(obj.optJSONArray("messages"))
            }
            Triple(parsed, obj.optBoolean("ok", false), obj.optString("error", ""))
        }
        runCatching { File(path).delete() }
        if (!ok) {
            if (tempCliId != null) {
                _state.update { cur ->
                    cur.copy(messages = cur.messages.filterNot { it.cliId == tempCliId })
                }
            }
            showToast("Gửi $label thất bại: $err")
        } else {
            if (_state.value.selectedThreadId == tid) {
                _state.update { cur ->
                    val nextMsgs = if (msgs.isNotEmpty()) {
                        msgs
                    } else if (tempCliId != null) {
                        cur.messages.map { m -> if (m.cliId == tempCliId) m.copy(sending = false) else m }
                    } else {
                        cur.messages
                    }
                    cur.copy(messages = nextMsgs, scrollToBottomNonce = cur.scrollToBottomNonce + 1)
                }
            }
            scheduleLocalThreadsReload()
        }
    }

    private fun copyUriToCache(uri: Uri): String? {
        val ctx = getApplication<Application>()
        val cr = ctx.contentResolver
        var displayName = "upload_${System.currentTimeMillis()}"
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = c.getString(idx)
                    if (!name.isNullOrBlank()) displayName = name.replace('/', '_')
                }
            }
        }
        val outFile = File(ctx.cacheDir, displayName)
        return runCatching {
            cr.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 128 * 1024)
                }
            } ?: return null
            outFile.absolutePath
        }.getOrNull()
    }

    fun setReplyTo(msg: MessageItem?) {
        _state.update { it.copy(replyTo = msg, actionMessage = null) }
    }

    fun openMessageActions(msg: MessageItem?) {
        _state.update { it.copy(actionMessage = msg) }
    }

    fun openForwardDialog(msg: MessageItem?) {
        _state.update { it.copy(forwardMessage = msg, actionMessage = null) }
    }

    fun openLightbox(url: String?) {
        _state.update { it.copy(lightboxUrl = url?.takeIf { u -> u.isNotBlank() }) }
    }

    fun saveLightboxPhoto(url: String) {
        viewModelScope.launch {
            val res = PhotoCache.saveToGallery(getApplication(), url)
            showToast(res.getOrElse { "Lỗi lưu ảnh: ${it.message}" })
        }
    }

    fun downloadAndOpenFile(url: String, rawFileName: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            showToast("Không tìm thấy đường dẫn tải tệp")
            return
        }
        val app = getApplication<Application>()
        val safeName = rawFileName.ifBlank { "file_${System.currentTimeMillis()}" }
            .replace(Regex("""[/\\:*?"<>|]"""), "_")
        showToast("Đang tải $safeName...")
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(app.cacheDir, "zalux_downloads").apply { mkdirs() }
                    val target = File(dir, safeName)
                    if (!target.isFile || target.length() == 0L) {
                        val tmp = File(dir, "$safeName.tmp")
                        val conn = (java.net.URL(cleanUrl).openConnection() as java.net.HttpURLConnection).apply {
                            instanceFollowRedirects = true
                            connectTimeout = 15_000
                            readTimeout = 30_000
                            setRequestProperty("User-Agent", "Zalux-Android")
                        }
                        try {
                            val code = conn.responseCode
                            if (code !in 200..299) error("HTTP $code")
                            conn.inputStream.use { input ->
                                tmp.outputStream().use { output ->
                                    input.copyTo(output, bufferSize = 128 * 1024)
                                }
                            }
                        } finally {
                            conn.disconnect()
                        }
                        if (target.exists()) target.delete()
                        check(tmp.renameTo(target)) { "Không lưu được tệp" }
                    }
                    target
                }
            }
            res.onSuccess { file ->
                val ext = file.extension.lowercase()
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(ext) ?: "*/*"
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    app,
                    "${app.packageName}.fileprovider",
                    file,
                )
                val openIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val opened = runCatching { app.startActivity(openIntent) }.isSuccess
                if (!opened) {
                    showToast("Đã tải tệp: ${file.name} (không có app để mở)")
                }
            }.onFailure { err ->
                showToast("Lỗi tải tệp: ${err.message ?: ""}")
            }
        }
    }

    fun toggleVoicePlayback(msg: MessageItem) {
        val key = msg.stableKey
        if (_state.value.playingVoiceKey == key) {
            VoicePlayer.stop()
            _state.update { it.copy(playingVoiceKey = null) }
            return
        }
        if (msg.voiceUrl.isBlank()) {
            showToast("Tin nhắn thoại không có URL hợp lệ")
            return
        }
        _state.update { it.copy(playingVoiceKey = key) }
        viewModelScope.launch {
            val started = VoicePlayer.play(getApplication(), key, msg.voiceUrl) {
                _state.update { cur ->
                    if (cur.playingVoiceKey == key) cur.copy(playingVoiceKey = null) else cur
                }
            }
            if (!started) {
                _state.update { it.copy(playingVoiceKey = null) }
                showToast("Không phát được tin nhắn thoại")
            }
        }
    }

    fun sendReaction(msg: MessageItem, emoji: String) {
        val tid = _state.value.selectedThreadId ?: return
        val prevMsgs = _state.value.messages
        _state.update { cur ->
            val nextMsgs = cur.messages.map { m ->
                if (m.stableKey == msg.stableKey) {
                    val existing = m.reactions.indexOfFirst { it.icon == emoji }
                    val nextReacts = if (existing >= 0) {
                        m.reactions.toMutableList().apply {
                            val r = this[existing]
                            this[existing] = r.copy(count = r.count + 1)
                        }
                    } else {
                        m.reactions + io.zalux.android.model.ReactionBadge(icon = emoji, count = 1)
                    }
                    m.copy(reactions = nextReacts)
                } else m
            }
            cur.copy(messages = nextMsgs, actionMessage = null)
        }
        if (_state.value.demoMode) return
        if (msg.msgId.isBlank() || msg.cliId.isBlank()) {
            _state.update { it.copy(messages = prevMsgs) }
            showToast("Không thể thả cảm xúc cho tin chưa đồng bộ xong")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSendReaction(tid, msg.msgId, msg.cliId, emoji))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            if (!ok) {
                _state.update { cur ->
                    if (cur.selectedThreadId == tid) cur.copy(messages = prevMsgs) else cur
                }
                showToast("Thả cảm xúc thất bại: ${err.ifBlank { "lỗi không xác định" }}")
            }
        }
    }

    fun recallMessage(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        if (_state.value.demoMode) {
            _state.update { cur ->
                cur.copy(messages = cur.messages.map { if (it.stableKey == msg.stableKey) it.copy(recalled = true, text = "Tin nhắn đã được thu hồi") else it })
            }
            return
        }
        viewModelScope.launch {
            val (msgs, ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeRecallMessage(tid, msg.msgId, msg.cliId))
                val parsed = withContext(Dispatchers.Default) {
                    JsonParsers.parseMessages(obj.optJSONArray("messages"))
                }
                Triple(parsed, obj.optBoolean("ok", false), obj.optString("error", ""))
            }
            if (!ok) {
                showToast("Thu hồi thất bại: $err")
            } else {
                if (_state.value.selectedThreadId == tid && msgs.isNotEmpty()) {
                    _state.update { it.copy(messages = msgs) }
                }
                scheduleLocalThreadsReload()
            }
        }
    }

    fun deleteMessage(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        if (_state.value.demoMode) {
            _state.update { cur ->
                cur.copy(messages = cur.messages.filterNot { it.stableKey == msg.stableKey })
            }
            return
        }
        viewModelScope.launch {
            val (msgs, ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeDeleteMessage(tid, msg.msgId, msg.cliId, msg.senderUid))
                val parsed = withContext(Dispatchers.Default) {
                    JsonParsers.parseMessages(obj.optJSONArray("messages"))
                }
                Triple(parsed, obj.optBoolean("ok", false), obj.optString("error", ""))
            }
            if (!ok) {
                showToast("Xoá thất bại: $err")
            } else {
                if (_state.value.selectedThreadId == tid && msgs.isNotEmpty()) {
                    _state.update { it.copy(messages = msgs) }
                }
                scheduleLocalThreadsReload()
            }
        }
    }

    fun forwardMessageTo(msg: MessageItem, targetIds: List<String>) {
        val tid = _state.value.selectedThreadId ?: return
        if (targetIds.isEmpty()) return
        _state.update { it.copy(forwardMessage = null) }
        viewModelScope.launch {
            val arrJson = JSONArray(targetIds).toString()
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeForwardMessage(tid, msg.msgId, msg.cliId, arrJson))
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã chuyển tiếp tới ${targetIds.size} hội thoại")
                scheduleLocalThreadsReload()
            } else {
                showToast("Chuyển tiếp thất bại: ${obj.optString("error", "")}")
            }
        }
    }

    fun pinMessage(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        viewModelScope.launch {
            val title = msg.text.ifBlank { msg.fileName.ifBlank { msg.linkTitle.ifBlank { "[Tin nhắn]" } } }
            val obj = withContext(Dispatchers.IO) {
                parseObj(
                    ZaloBridge.nativePinMessage(
                        tid,
                        msg.msgId,
                        msg.cliId,
                        msg.senderUid.ifBlank { _state.value.me.uid },
                        msg.sender.ifBlank { _state.value.me.name },
                        title,
                        msg.msgType,
                    )
                )
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã ghim tin nhắn")
                loadPinnedMessages(tid)
            } else {
                showToast("Không ghim được: ${obj.optString("error", "")}")
            }
        }
    }

    fun unpinMessage(topicId: String, topicType: Long) {
        val tid = _state.value.selectedThreadId ?: return
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeUnpinMessage(tid, topicId, topicType))
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã bỏ ghim")
                loadPinnedMessages(tid)
            }
        }
    }

    private fun loadPinnedMessages(tid: String) {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGetPinned(tid))
                withContext(Dispatchers.Default) {
                    JsonParsers.parsePinned(obj.optJSONArray("items"))
                }
            }
            if (_state.value.selectedThreadId == tid) {
                _state.update { it.copy(pinnedMessages = items) }
            }
        }
    }

    fun votePoll(pollId: Long, optionId: Long) {
        val tid = _state.value.selectedThreadId ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeVotePoll(pollId, optionId)).optBoolean("ok", false)
            }
            if (ok) {
                showToast("Đã bình chọn")
                reloadActiveHistoryFromLocal(tid)
            }
        }
    }

    fun setCreatePollOpen(open: Boolean) {
        _state.update { it.copy(createPollOpen = open) }
    }

    fun createPoll(question: String, options: List<String>, allowMulti: Boolean, isAnonymous: Boolean) {
        val tid = _state.value.selectedThreadId ?: return
        val q = question.trim()
        val opts = options.map { it.trim() }.filter { it.isNotEmpty() }
        if (q.isEmpty() || opts.size < 2) {
            showToast("Cần câu hỏi và ít nhất 2 lựa chọn")
            return
        }
        _state.update { it.copy(createPollOpen = false) }
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(
                    ZaloBridge.nativeCreatePoll(
                        tid,
                        q,
                        JSONArray(opts).toString(),
                        allowMulti,
                        true,
                        isAnonymous,
                    )
                )
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã tạo bình chọn")
                openThread(tid)
            } else {
                showToast("Tạo bình chọn thất bại: ${obj.optString("error", "")}")
            }
        }
    }

    fun togglePinThread(thread: ThreadItem) {
        val next = !thread.pinned
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSetPinConversation(thread.id, next)).optBoolean("ok", false)
            }
            if (ok) {
                showToast(if (next) "Đã ghim hội thoại" else "Đã bỏ ghim hội thoại")
                loadLocalThreads()
                refreshThreads(silent = true)
            } else {
                showToast("Không cập nhật được trạng thái ghim")
            }
        }
    }

    fun toggleMuteThread(thread: ThreadItem) {
        val next = !thread.muted
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSetMuteConversation(thread.id, next)).optBoolean("ok", false)
            }
            if (ok) {
                showToast(if (next) "Đã tắt thông báo" else "Đã bật thông báo")
                loadLocalThreads()
                refreshThreads(silent = true)
            }
        }
    }

    fun toggleHiddenThread(thread: ThreadItem) {
        val next = !thread.hidden
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSetHiddenConversation(thread.id, next)).optBoolean("ok", false)
            }
            if (ok) {
                showToast(if (next) "Đã ẩn trò chuyện" else "Đã bỏ ẩn trò chuyện")
                loadLocalThreads()
                refreshThreads(silent = true)
            }
        }
    }

    fun openSearch(open: Boolean) {
        _state.update {
            it.copy(
                searchOpen = open,
                searchQuery = if (open) it.searchQuery else "",
                searchResults = if (open) it.searchResults else emptyList(),
            )
        }
    }

    fun updateSearchQuery(query: String, threadIdOnly: String = "") {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _state.update { it.copy(searchResults = emptyList(), searchLoading = false) }
            return
        }
        _state.update { it.copy(searchLoading = true) }
        searchJob = viewModelScope.launch {
            delay(200L)
            val results = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSearchMessages(threadIdOnly, query.trim(), 40))
                withContext(Dispatchers.Default) {
                    JsonParsers.parseSearchResults(obj.optJSONArray("results"))
                }
            }
            _state.update { it.copy(searchResults = results, searchLoading = false) }
        }
    }

    fun openGroupInfo(groupId: String) {
        viewModelScope.launch {
            showToast("Đang tải thông tin nhóm...")
            val info = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGroupInfo(groupId))
                JsonParsers.parseGroupInfo(obj.optJSONObject("group"))
            }
            if (info != null) {
                _state.update { it.copy(groupInfoDialog = info) }
            } else {
                showToast("Không tải được thông tin nhóm")
            }
        }
    }

    fun dismissGroupInfo() {
        _state.update { it.copy(groupInfoDialog = null) }
    }

    fun openUserProfile(uid: String) {
        if (uid.isBlank()) return
        viewModelScope.launch {
            val prof = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeUserProfile(uid))
                JsonParsers.parseUserProfile(obj.optJSONObject("profile"))
            }
            if (prof != null) {
                _state.update { it.copy(userProfileDialog = prof) }
            } else {
                showToast("Không tải được hồ sơ người dùng")
            }
        }
    }

    fun dismissUserProfile() {
        _state.update { it.copy(userProfileDialog = null) }
    }

    fun loadFriends(force: Boolean) {
        _state.update { it.copy(friendsLoading = true) }
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeFriendsList(force))
                withContext(Dispatchers.Default) {
                    JsonParsers.parseFriends(obj.optJSONArray("friends"))
                }
            }
            _state.update { cur ->
                cur.copy(
                    friends = if (list.isNotEmpty()) list else cur.friends,
                    friendsLoading = false,
                )
            }
        }
    }

    fun loadFriendRequests() {
        viewModelScope.launch {
            val reqs = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeFriendRequestsIncoming())
                withContext(Dispatchers.Default) {
                    JsonParsers.parseFriendRequests(obj.optJSONArray("requests"))
                }
            }
            _state.update { it.copy(friendRequests = reqs) }
        }
    }

    fun lookupPhone(phone: String) {
        _state.update { it.copy(phoneLookupResult = null, phoneLookupError = null) }
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeFindUserByPhone(phone))
            }
            if (obj.optBoolean("ok", false)) {
                val prof = JsonParsers.parseUserProfile(obj.optJSONObject("profile"))
                _state.update { it.copy(phoneLookupResult = prof, phoneLookupError = null) }
            } else {
                _state.update {
                    it.copy(phoneLookupError = obj.optString("error", "Không tìm thấy tài khoản"))
                }
            }
        }
    }

    fun clearPhoneLookup() {
        _state.update { it.copy(phoneLookupResult = null, phoneLookupError = null) }
    }

    fun sendFriendRequest(uid: String, msg: String = "Xin chào, mình muốn kết bạn với bạn!") {
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSendFriendRequest(uid, msg))
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã gửi lời mời kết bạn")
                clearPhoneLookup()
            } else {
                showToast("Lỗi gửi lời mời: ${obj.optString("error", "")}")
            }
        }
    }

    fun acceptFriendRequest(fid: String) {
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeAcceptFriendRequest(fid))
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã đồng ý kết bạn")
                loadFriendRequests()
                loadFriends(force = true)
            } else {
                showToast("Lỗi đồng ý: ${obj.optString("error", "")}")
            }
        }
    }

    fun rejectFriendRequest(fid: String) {
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeRejectFriendRequest(fid))
            }
            if (obj.optBoolean("ok", false)) {
                showToast("Đã từ chối")
                loadFriendRequests()
            }
        }
    }

    fun loadDisplaySeen() {
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeGetDisplaySeen())
            }
            if (obj.optBoolean("ok", false)) {
                val show = obj.optBoolean("display_seen", true)
                _state.update { cur ->
                    cur.copy(settings = cur.settings.copy(displaySeen = show))
                }
            }
        }
    }

    fun setDisplaySeen(show: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(displaySeen = show)) }
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeSetDisplaySeen(show))
            }
            if (obj.optBoolean("ok", false)) {
                showToast(if (show) "Đã bật hiện trạng thái Đã xem" else "Đã tắt hiện trạng thái Đã xem")
            } else {
                showToast("Lỗi cập nhật: ${obj.optString("error", "")}")
            }
        }
    }

    fun startSync(full: Boolean) {
        seenFirstSyncChunk = false
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeSyncStart(full)) }
            if (res.optBoolean("ok", false)) {
                _state.update {
                    it.copy(
                        sync = it.sync.copy(
                            running = true,
                            status = if (full) "Đang đồng bộ toàn bộ tin nhắn..." else "Đang đồng bộ tin nhắn mới...",
                        )
                    )
                }
            } else {
                showToast(res.optString("error", "Không khởi động được đồng bộ"))
            }
        }
    }

    fun cancelSync() {
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeSyncCancel()
        }
        _state.update { it.copy(sync = SyncState()) }
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (_state.value.updateChecking || _state.value.updateDownloading) return
        _state.update { it.copy(updateChecking = true) }
        viewModelScope.launch {
            val res = UpdateChecker.checkLatestRelease(getApplication())
            _state.update { it.copy(updateChecking = false) }
            res.onSuccess { info ->
                if (info != null) {
                    _state.update { it.copy(updateInfo = info) }
                } else if (manual) {
                    showToast("Bạn đang dùng phiên bản mới nhất!")
                }
            }.onFailure { err ->
                if (manual) showToast("Không kiểm tra được cập nhật: ${err.message ?: ""}")
            }
        }
    }

    fun dismissUpdateDialog() {
        if (!_state.value.updateDownloading) {
            _state.update { it.copy(updateInfo = null) }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _state.value.updateInfo ?: return
        if (_state.value.updateDownloading) return
        _state.update { it.copy(updateDownloading = true, updateProgress = 0) }
        viewModelScope.launch {
            val res = UpdateChecker.downloadAndInstall(getApplication(), info.downloadUrl) { pct ->
                _state.update { it.copy(updateProgress = pct) }
            }
            _state.update { it.copy(updateDownloading = false) }
            res.onSuccess { launched ->
                if (!launched) {
                    showToast("Hãy cấp quyền cài đặt từ nguồn này rồi nhấn Cập nhật lại")
                } else {
                    _state.update { it.copy(updateInfo = null) }
                }
            }.onFailure { err ->
                showToast("Lỗi tải bản cập nhật: ${err.message ?: ""}")
            }
        }
    }

    fun logout(wipe: Boolean = true) {
        periodicJob?.cancel()
        VoicePlayer.stop()
        CallMediaEngine.stopAll(getApplication())
        NotificationHelper.stopCallRinging(getApplication())
        if (_state.value.demoMode) {
            _state.update {
                ZaluxUiState(
                    screen = AppScreen.Login,
                    settings = it.settings,
                )
            }
            startQr()
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { ZaloBridge.nativeLogout(wipe) }
            PhotoCache.clear()
            saveCachedMe(MeProfile())
            _state.update {
                ZaluxUiState(
                    screen = AppScreen.Login,
                    settings = it.settings,
                )
            }
            startQr()
        }
    }

    fun callInvite(peerUid: String, peerName: String, isGroup: Boolean, video: Boolean = false) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeCallInvite(peerUid, peerName, isGroup, video))
            }
            if (!res.optBoolean("ok", false)) {
                showToast("Không gọi được: ${res.optString("error", "")}")
            }
        }
    }

    fun callAccept() {
        val c = _state.value.call ?: return
        NotificationHelper.stopCallRinging(getApplication())
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                parseObj(ZaloBridge.nativeCallAccept(c.callId, c.isGroup))
            }
            if (!res.optBoolean("ok", false)) {
                showToast("Lỗi nghe máy: ${res.optString("error", "")}")
            }
        }
    }

    fun callDeclineWithReply(peerId: String, reply: String) {
        callDecline()
        if (peerId.isNotBlank() && reply.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                ZaloBridge.nativeSendText(peerId, reply, "")
            }
        }
    }

    fun callDecline() {
        val c = _state.value.call ?: return
        CallMediaEngine.stopAll(getApplication())
        NotificationHelper.stopCallRinging(getApplication())
        _state.update { it.copy(call = null) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallDecline(c.callId, c.isGroup)
        }
    }

    fun callHangup() {
        val c = _state.value.call ?: return
        CallMediaEngine.stopAll(getApplication())
        NotificationHelper.stopCallRinging(getApplication())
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
        CallMediaEngine.setSpeaker(getApplication(), !next)
        _state.update { it.copy(call = c.copy(speakerOff = next)) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallSpeaker(next, c.isGroup)
        }
    }

    fun callToggleCamera() {
        val c = _state.value.call ?: return
        val next = !c.camOn
        _state.update { it.copy(call = c.copy(camOn = next, video = c.video || next)) }
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeCallSetCamera(next, c.isGroup)
        }
    }

    fun callSwitchCamera() {
        val c = _state.value.call ?: return
        _state.update { it.copy(call = c.copy(frontCamera = !c.frontCamera)) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toast = msg) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(3_200L)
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
                        "error" -> prev.copy(
                            statusText = p.optString("message", "Lỗi QR"),
                            error = p.optString("message", "Lỗi QR"),
                            loading = false,
                        )
                        else -> prev
                    }
                    cur.copy(qr = nextQr)
                }
            }

            "login-complete" -> {
                val uid = p.optString("uid", "")
                enterMainScreen(uid, autoSync = true)
                val app = getApplication<Application>()
                if (VaultStorage.hasStoragePermission(app)) {
                    delay(1_200L)
                    VaultStorage.exportVault(app, sessionVaultPassword, checkpointFirst = true)
                    refreshVaultStatus()
                }
            }

            "sync-progress" -> {
                val running = p.optBoolean("running", true)
                val status = p.optString("status", "")
                val count = p.optLong("messages", 0L)
                val pct = p.optInt("percent", 0)
                _state.update {
                    it.copy(
                        sync = SyncState(
                            running = running,
                            status = status,
                            messages = count,
                            percent = pct,
                        )
                    )
                }
                val now = System.currentTimeMillis()
                if (!seenFirstSyncChunk || !running || now - lastSyncThreadReloadMs >= 1500L) {
                    seenFirstSyncChunk = true
                    lastSyncThreadReloadMs = now
                    scheduleLocalThreadsReload()
                }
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
                        val formattedObj = p.optJSONObject("formatted") ?: p
                        val incoming = JsonParsers.parseMessage(formattedObj)

                        if (tid.isNotEmpty() && activeTid == tid) {
                            _state.update { cur ->
                                val exists = cur.messages.any {
                                    (incoming.msgId.isNotEmpty() && it.msgId == incoming.msgId) ||
                                        (incoming.cliId.isNotEmpty() && it.cliId == incoming.cliId)
                                }
                                if (exists) {
                                    cur.copy(
                                        messages = cur.messages.map {
                                            if (it.cliId.isNotEmpty() && it.cliId == incoming.cliId) incoming else it
                                        },
                                        typingThreadId = null,
                                    )
                                } else {
                                    val filtered = if (incoming.fromMe) {
                                        val idx = cur.messages.indexOfLast {
                                            it.sending && it.fromMe && it.text == incoming.text
                                        }
                                        if (idx >= 0) cur.messages.toMutableList().apply { removeAt(idx) } else cur.messages
                                    } else {
                                        cur.messages
                                    }
                                    cur.copy(
                                        messages = filtered + incoming,
                                        typingThreadId = null,
                                        scrollToBottomNonce = cur.scrollToBottomNonce + 1,
                                    )
                                }
                            }
                            if (appInForeground) {
                                viewModelScope.launch(Dispatchers.IO) { ZaloBridge.nativeMarkRead(tid) }
                            }
                        }

                        if (tid.isNotEmpty()) {
                            val previewText = incoming.text.ifBlank {
                                when (incoming.kind) {
                                    "photo" -> "[Hình ảnh]"
                                    "video" -> "[Video]"
                                    "sticker" -> "[Sticker]"
                                    "voice" -> "[Tin nhắn thoại]"
                                    "file" -> "[Tệp] ${incoming.fileName}".trim()
                                    "location" -> "[Vị trí]"
                                    "poll" -> "[Bình chọn]"
                                    else -> "[Tin nhắn mới]"
                                }
                            }
                            _state.update { cur ->
                                val idx = cur.threads.indexOfFirst { it.id == tid }
                                if (idx < 0) cur
                                else {
                                    val old = cur.threads[idx]
                                    val updated = old.copy(
                                        last = previewText,
                                        lastTs = maxOf(old.lastTs, incoming.ts),
                                        unread = if (activeTid == tid && appInForeground) 0 else if (!incoming.fromMe) old.unread + 1 else old.unread,
                                    )
                                    val nextList = cur.threads.toMutableList().apply {
                                        removeAt(idx)
                                        add(0, updated)
                                    }
                                    cur.copy(threads = nextList)
                                }
                            }
                        }

                        // Trigger notification & sound for incoming messages when in background or other chat
                        val curState = _state.value
                        val thread = curState.threads.find { it.id == tid }
                        if (!incoming.fromMe &&
                            !incoming.isSystem &&
                            (thread?.muted != true) &&
                            (!appInForeground || activeTid != tid)
                        ) {
                            val title = thread?.name ?: incoming.sender.ifBlank { "Zalo" }
                            val preview = incoming.text.ifBlank {
                                when (incoming.kind) {
                                    "photo" -> "[Hình ảnh]"
                                    "video" -> "[Video]"
                                    "sticker" -> "[Sticker]"
                                    "voice" -> "[Tin nhắn thoại]"
                                    "file" -> "[Tệp] ${incoming.fileName}".trim()
                                    "location" -> "[Vị trí]"
                                    "poll" -> "[Bình chọn]"
                                    else -> "[Tin nhắn mới]"
                                }
                            }
                            NotificationHelper.showMessageNotification(
                                context = getApplication(),
                                threadId = tid,
                                title = title,
                                body = preview,
                                settings = curState.settings,
                                appInForeground = appInForeground,
                            )
                        }

                        scheduleLocalThreadsReload()
                    }
                    "reaction", "recall", "delete", "retime", "clear_unread" -> {
                        if (tid.isNotEmpty() && _state.value.selectedThreadId == tid) {
                            reloadActiveHistoryFromLocal(tid)
                        }
                        scheduleLocalThreadsReload()
                    }
                }
            }

            "call-state" -> applyCallState(p, isGroup = false)
            "group-call-state" -> applyCallState(p, isGroup = true)
            "call-peer-cam" -> {
                val on = p.optBoolean("cam_on", p.optBoolean("on", false))
                _state.update { cur ->
                    val c = cur.call ?: return@update cur
                    cur.copy(call = c.copy(peerCamOn = on, video = c.video || on))
                }
            }
            "call-peer-mute" -> {
                val muted = p.optBoolean("muted", false)
                _state.update { cur ->
                    val c = cur.call ?: return@update cur
                    cur.copy(call = c.copy(peerMuted = muted))
                }
            }
        }
    }

    private suspend fun reloadActiveHistoryFromLocal(tid: String) {
        val items = withContext(Dispatchers.IO) {
            val localRes = parseObj(ZaloBridge.nativeHistoryLocal(tid, 0L, 40))
            withContext(Dispatchers.Default) {
                JsonParsers.parseMessages(localRes.optJSONArray("messages"))
            }
        }
        if (_state.value.selectedThreadId == tid && items.isNotEmpty()) {
            _state.update { it.copy(messages = items) }
        }
    }

    private fun applyCallState(v: JSONObject, isGroup: Boolean) {
        val st = v.optString("state", v.optString("status", ""))
        val low = st.lowercase()
        val app = getApplication<Application>()
        if (low in setOf("ended", "idle", "declined", "missed", "cancelled", "failed", "incoming-ended")) {
            CallMediaEngine.stopAll(app)
            NotificationHelper.stopCallRinging(app)
            _state.update { it.copy(call = null) }
            return
        }
        val prev = _state.value.call
        val callId = v.optString("callId", v.optString("call_id", prev?.callId ?: ""))
        val peerId = v.optString("peerId", v.optString("peer_uid", v.optString("groupId", prev?.peerId ?: "")))
        val rawName = listOf(
            v.optString("name", ""),
            v.optString("peerName", ""),
            v.optString("peer_name", ""),
            v.optString("groupName", ""),
            v.optString("callerName", ""),
        ).firstOrNull { it.isNotBlank() } ?: ""
        val isAllDigits: (String) -> Boolean = { s -> s.isNotBlank() && s.all { it.isDigit() } }
        val threadMatch = if (peerId.isNotBlank()) _state.value.threads.firstOrNull { it.id == peerId } else null
        val friendMatch = if (peerId.isNotBlank()) _state.value.friends.firstOrNull { it.uid == peerId } else null
        val resolvedName = when {
            rawName.isNotBlank() && !isAllDigits(rawName) -> rawName
            threadMatch != null && threadMatch.name.isNotBlank() -> threadMatch.name
            friendMatch != null && friendMatch.name.isNotBlank() -> friendMatch.name
            prev != null && prev.peerName.isNotBlank() && !isAllDigits(prev.peerName) -> prev.peerName
            else -> rawName.ifBlank { if (isGroup) "Cuộc gọi nhóm" else "Người dùng Zalo" }
        }
        val resolvedAvatar = v.optString("avatar", "").ifBlank {
            threadMatch?.avatar?.ifBlank { friendMatch?.avatar ?: "" }
                ?: friendMatch?.avatar
                ?: prev?.peerAvatar
                ?: ""
        }
        val incoming = low == "incoming" ||
            v.optBoolean("incoming", false) ||
            (prev?.incoming == true && low == "ringing")
        val video = v.optBoolean("video", prev?.video ?: false)
        val camOn = if (v.has("cam_on")) v.optBoolean("cam_on", false) else (prev?.camOn ?: video)
        val speakerOff = if (v.has("speaker_off")) v.optBoolean("speaker_off", false) else (prev?.speakerOff ?: !video)
        val connectedAt = when {
            (prev?.connectedAtMs ?: 0L) > 0L -> prev!!.connectedAtMs
            low == "connected" -> System.currentTimeMillis()
            else -> 0L
        }

        val overlay = CallOverlay(
            isGroup = isGroup,
            incoming = incoming,
            callId = callId,
            peerId = peerId,
            peerName = resolvedName,
            peerAvatar = resolvedAvatar,
            status = st.ifBlank { "Đang kết nối..." },
            video = video,
            camOn = camOn,
            peerCamOn = prev?.peerCamOn ?: video,
            peerMuted = prev?.peerMuted ?: false,
            frontCamera = prev?.frontCamera ?: true,
            muted = prev?.muted ?: false,
            speakerOff = speakerOff,
            connectedAtMs = connectedAt,
        )
        _state.update { it.copy(call = overlay) }

        if ((resolvedName == "Người dùng Zalo" || isAllDigits(resolvedName) || resolvedAvatar.isBlank()) &&
            !isGroup && peerId.isNotBlank()
        ) {
            viewModelScope.launch {
                val uObj = withContext(Dispatchers.IO) { parseObj(ZaloBridge.nativeUserProfile(peerId)) }
                val uName = uObj.optString("name", "").ifBlank { uObj.optString("display_name", "") }
                val uAv = uObj.optString("avatar", "")
                if (uName.isNotBlank() || uAv.isNotBlank()) {
                    _state.update { cur ->
                        val c = cur.call ?: return@update cur
                        if (c.peerId != peerId) return@update cur
                        cur.copy(
                            call = c.copy(
                                peerName = uName.ifBlank { c.peerName },
                                peerAvatar = uAv.ifBlank { c.peerAvatar },
                            ),
                        )
                    }
                }
            }
        }

        if (incoming && (low == "incoming" || low == "ringing")) {
            NotificationHelper.startCallRinging(app, overlay, _state.value.settings)
        } else {
            NotificationHelper.stopCallRinging(app)
        }
    }

    private var lastTypingSentMs: Long = 0L

    fun notifyTyping(threadId: String, typing: Boolean) {
        if (_state.value.demoMode || threadId.isBlank()) return
        val now = System.currentTimeMillis()
        if (typing && now - lastTypingSentMs < 3500L) return
        lastTypingSentMs = if (typing) now else 0L
        viewModelScope.launch(Dispatchers.IO) {
            if (typing) ZaloBridge.nativeTypingStart(threadId) else ZaloBridge.nativeTypingStop(threadId)
        }
    }

    fun saveMessageToCloud(msg: MessageItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(actionMessage = null) }
        if (_state.value.demoMode) {
            showToast("Đã lưu vào Cloud (Demo)")
            return
        }
        val cloudId = _state.value.threads.firstOrNull { it.cloud }?.id
            ?: _state.value.me.uid
        if (cloudId.isBlank() || msg.msgId.isBlank() || msg.cliId.isBlank()) {
            showToast("Không xác định được Cloud hoặc ID tin nhắn")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSaveToCloud(tid, msg.msgId, msg.cliId, cloudId))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã lưu vào Cloud của tôi" else "Lưu Cloud thất bại: $err")
        }
    }

    fun openContactCardPicker(open: Boolean) {
        _state.update { it.copy(contactCardOpen = open) }
        if (open && _state.value.friends.isEmpty() && !_state.value.demoMode) {
            loadFriends(false)
        }
    }

    fun sendContactCard(friend: FriendItem) {
        val tid = _state.value.selectedThreadId ?: return
        _state.update { it.copy(contactCardOpen = false) }
        if (_state.value.demoMode) {
            showToast("Đã gửi danh thiếp ${friend.name} (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSendContactCard(tid, friend.uid, ""))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã gửi danh thiếp ${friend.name}" else "Gửi danh thiếp lỗi: $err")
        }
    }

    fun pollAddOption(pollId: Long, optionText: String) {
        val clean = optionText.trim()
        if (clean.isEmpty()) return
        if (_state.value.demoMode) {
            showToast("Đã thêm phương án (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativePollAddOption(pollId, clean))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã thêm phương án mới" else "Thêm phương án lỗi: $err")
            if (ok) _state.value.selectedThreadId?.let { openThread(it) }
        }
    }

    fun pollLock(pollId: Long) {
        if (_state.value.demoMode) {
            showToast("Đã khoá bình chọn (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativePollLock(pollId))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã khoá bình chọn" else "Khoá bình chọn lỗi: $err")
        }
    }

    fun openTodoDialog(open: Boolean) {
        _state.update { it.copy(todoDialogOpen = open) }
        if (open) loadTodos()
    }

    fun loadTodos() {
        if (_state.value.demoMode) {
            if (_state.value.todos.isEmpty()) {
                _state.update {
                    it.copy(
                        todos = listOf(
                            io.zalux.android.model.TodoItem("d1", "Kiểm tra bản v2.6.0", false),
                            io.zalux.android.model.TodoItem("d2", "Thiết kế lại Liquid Glass", true),
                        ),
                    )
                }
            }
            return
        }
        _state.update { it.copy(todosLoading = true) }
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeTodoList())
                val arr = obj.optJSONArray("data") ?: obj.optJSONObject("data")?.optJSONArray("items")
                if (arr == null) emptyList() else buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id", o.optString("todoId", ""))
                        val content = o.optString("content", o.optString("title", ""))
                        if (id.isNotBlank() && content.isNotBlank()) {
                            val status = o.optInt("status", 0)
                            add(
                                io.zalux.android.model.TodoItem(
                                    id = id,
                                    content = content,
                                    done = status == 2 || o.optBoolean("done", false),
                                    dueMs = o.optLong("dueDate", 0L),
                                    threadId = o.optString("threadId", ""),
                                )
                            )
                        }
                    }
                }
            }
            _state.update { it.copy(todos = items, todosLoading = false) }
        }
    }

    fun createTodo(content: String) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        if (_state.value.demoMode) {
            val item = io.zalux.android.model.TodoItem("local-${System.currentTimeMillis()}", clean, false)
            _state.update { it.copy(todos = listOf(item) + it.todos) }
            showToast("Đã thêm việc cần làm")
            return
        }
        viewModelScope.launch {
            val tid = _state.value.selectedThreadId ?: ""
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeTodoCreate(clean, -1L, tid))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            if (ok) {
                showToast("Đã thêm việc cần làm")
                loadTodos()
            } else {
                showToast("Thêm việc lỗi: $err")
            }
        }
    }

    fun toggleTodo(item: io.zalux.android.model.TodoItem) {
        val nextDone = !item.done
        _state.update { cur ->
            cur.copy(todos = cur.todos.map { if (it.id == item.id) it.copy(done = nextDone) else it })
        }
        if (_state.value.demoMode) return
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeTodoUpdateStatus(item.id, nextDone)
        }
    }

    fun deleteTodo(item: io.zalux.android.model.TodoItem) {
        _state.update { cur -> cur.copy(todos = cur.todos.filterNot { it.id == item.id }) }
        if (_state.value.demoMode) return
        viewModelScope.launch(Dispatchers.IO) {
            ZaloBridge.nativeTodoDelete(item.id)
        }
    }

    fun openMuteDialog(thread: ThreadItem?) {
        _state.update { it.copy(muteDialogThread = thread) }
    }

    fun setMuteTimed(threadId: String, durationSecs: Long) {
        val action = if (durationSecs == 0L) 3L else 1L
        val muted = durationSecs != 0L
        _state.update { cur ->
            cur.copy(
                muteDialogThread = null,
                threads = cur.threads.map { if (it.id == threadId) it.copy(muted = muted) else it },
            )
        }
        if (_state.value.demoMode) {
            showToast(if (muted) "Đã tắt thông báo (Demo)" else "Đã bật thông báo (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeSetMuteTimed(threadId, action, durationSecs))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            if (!ok) showToast("Đổi thông báo lỗi: $err")
            else showToast(if (muted) "Đã tắt thông báo" else "Đã bật thông báo")
        }
    }

    fun openCreateGroup(open: Boolean) {
        _state.update { it.copy(createGroupOpen = open) }
        if (open && _state.value.friends.isEmpty() && !_state.value.demoMode) {
            loadFriends(false)
        }
    }

    fun createGroup(name: String, memberUids: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty() || memberUids.isEmpty()) {
            showToast("Nhập tên nhóm và chọn thành viên")
            return
        }
        _state.update { it.copy(createGroupOpen = false) }
        if (_state.value.demoMode) {
            showToast("Đã tạo nhóm \"$clean\" (Demo)")
            return
        }
        viewModelScope.launch {
            val membersJson = JSONArray(memberUids).toString()
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeCreateGroup(clean, membersJson))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã tạo nhóm \"$clean\"" else "Tạo nhóm lỗi: $err")
            if (ok) refreshThreads()
        }
    }

    fun renameGroup(groupId: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        if (_state.value.demoMode) {
            showToast("Đã đổi tên nhóm (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeRenameGroup(groupId, clean))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã đổi tên nhóm thành \"$clean\"" else "Đổi tên lỗi: $err")
            if (ok) {
                _state.update { cur ->
                    cur.copy(
                        threads = cur.threads.map { if (it.id == groupId) it.copy(name = clean) else it },
                        groupInfoDialog = cur.groupInfoDialog?.let { if (it.id == groupId) it.copy(name = clean) else it },
                    )
                }
            }
        }
    }

    fun inviteGroupMembers(groupId: String, memberUids: List<String>) {
        if (memberUids.isEmpty() || _state.value.demoMode) return
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGroupInviteMembers(groupId, JSONArray(memberUids).toString()))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã thêm thành viên vào nhóm" else "Thêm thành viên lỗi: $err")
        }
    }

    fun removeGroupMember(groupId: String, uid: String) {
        if (_state.value.demoMode) return
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGroupRemoveMembers(groupId, JSONArray(listOf(uid)).toString()))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã mời thành viên ra khỏi nhóm" else "Xoá thành viên lỗi: $err")
            if (ok) {
                _state.update { cur ->
                    cur.copy(
                        groupInfoDialog = cur.groupInfoDialog?.let { g ->
                            if (g.id == groupId) g.copy(members = g.members.filterNot { it.uid == uid }) else g
                        },
                    )
                }
            }
        }
    }

    fun leaveGroup(groupId: String) {
        _state.update { it.copy(groupInfoDialog = null) }
        if (_state.value.demoMode) {
            showToast("Đã rời nhóm (Demo)")
            return
        }
        viewModelScope.launch {
            val (ok, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGroupLeave(groupId, false))
                obj.optBoolean("ok", false) to obj.optString("error", "")
            }
            showToast(if (ok) "Đã rời nhóm" else "Rời nhóm lỗi: $err")
            if (ok) {
                _state.update { cur ->
                    cur.copy(
                        selectedThreadId = if (cur.selectedThreadId == groupId) null else cur.selectedThreadId,
                        threads = cur.threads.filterNot { it.id == groupId },
                    )
                }
            }
        }
    }

    fun fetchGroupLink(groupId: String, action: String = "detail") {
        if (_state.value.demoMode) {
            _state.update { it.copy(groupInviteLink = "https://zalo.me/g/demo123456") }
            return
        }
        viewModelScope.launch {
            val (ok, link, err) = withContext(Dispatchers.IO) {
                val obj = parseObj(ZaloBridge.nativeGroupLink(groupId, action))
                Triple(obj.optBoolean("ok", false), obj.optString("link", ""), obj.optString("error", ""))
            }
            if (ok) {
                _state.update { it.copy(groupInviteLink = link) }
                showToast(if (action == "disable") "Đã tắt link tham gia" else "Đã cập nhật link nhóm")
            } else {
                showToast("Lỗi link nhóm: $err")
            }
        }
    }

    private fun parseObj(raw: String): JSONObject {
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }
}
