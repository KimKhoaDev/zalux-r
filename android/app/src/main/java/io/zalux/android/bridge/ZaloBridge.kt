package io.zalux.android.bridge

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

interface EventCallback {
    fun onEvent(event: String, payloadJson: String)
}

object ZaloBridge {
    init {
        System.loadLibrary("zalo_android")
    }

    external fun nativeInit(dataDir: String, callback: EventCallback): String
    external fun nativeRestore(): String
    external fun nativeQrStart(): String
    external fun nativeQrCancel(): String
    external fun nativeLogout(wipe: Boolean): String
    external fun nativeOwnProfile(): String
    external fun nativeThreadsLocal(): String
    external fun nativeThreadsRemote(): String
    external fun nativeHistoryLocal(threadId: String, beforeTs: Long, limit: Int): String
    external fun nativeHistoryRemote(threadId: String, beforeTs: Long, limit: Int): String
    external fun nativeMarkRead(threadId: String)
    external fun nativeSendText(threadId: String, text: String, quoteJson: String): String
    external fun nativeSendFile(threadId: String, path: String): String
    external fun nativeSendReaction(
        threadId: String,
        msgId: String,
        cliMsgId: String,
        emoji: String
    ): String

    external fun nativeRecallMessage(threadId: String, msgId: String, cliMsgId: String): String
    external fun nativeDeleteMessage(
        threadId: String,
        msgId: String,
        cliMsgId: String,
        uidFrom: String
    ): String

    external fun nativeVotePoll(pollId: Long, optionId: Long): String
    external fun nativeCreatePoll(
        groupId: String,
        question: String,
        optionsJson: String,
        allowMulti: Boolean,
        allowAdd: Boolean,
        isAnonymous: Boolean
    ): String

    external fun nativeSetPinConversation(threadId: String, pinned: Boolean): String
    external fun nativeSetMuteConversation(threadId: String, muted: Boolean): String
    external fun nativeSetHiddenConversation(threadId: String, hidden: Boolean): String
    external fun nativeSearchMessages(threadId: String, query: String, limit: Int): String
    external fun nativeForwardMessage(
        threadId: String,
        msgId: String,
        cliId: String,
        targetsJson: String
    ): String

    external fun nativePinMessage(
        threadId: String,
        msgId: String,
        cliId: String,
        senderUid: String,
        senderName: String,
        title: String,
        msgType: String
    ): String

    external fun nativeUnpinMessage(threadId: String, topicId: String, topicType: Long): String
    external fun nativeGetPinned(threadId: String): String
    external fun nativeGroupInfo(groupId: String): String
    external fun nativeUserProfile(uid: String): String
    external fun nativeFriendRequestsIncoming(): String
    external fun nativeFindUserByPhone(phone: String): String
    external fun nativeSendFriendRequest(toUid: String, msg: String): String
    external fun nativeAcceptFriendRequest(fid: String): String
    external fun nativeRejectFriendRequest(fid: String): String
    external fun nativeGetDisplaySeen(): String
    external fun nativeSetDisplaySeen(show: Boolean): String

    external fun nativeFriendsList(force: Boolean): String
    external fun nativeSyncStart(full: Boolean): String
    external fun nativeSyncCancel(): String
    external fun nativeSyncStatus(): String
    external fun nativeFetchPhotoBytes(url: String): ByteArray?
    external fun nativeCallInvite(peerUid: String, peerName: String, isGroup: Boolean): String
    external fun nativeCallAccept(callId: String, isGroup: Boolean): String
    external fun nativeCallDecline(callId: String, isGroup: Boolean): String
    external fun nativeCallHangup(isGroup: Boolean): String
    external fun nativeCallMute(callId: String, muted: Boolean, isGroup: Boolean)
    external fun nativeCallSpeaker(speakerOff: Boolean, isGroup: Boolean)
    external fun nativeShrinkMemory()
}

object PhotoCache {
    private val cache = LruCache<String, ImageBitmap>(128)
    private val inflight = ConcurrentHashMap<String, Mutex>()
    private val fetchSemaphore = Semaphore(4)

    fun peek(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        return cache.get(url)
    }

    suspend fun load(url: String, maxDimPx: Int): ImageBitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }

        val key = "$url@$maxDimPx"
        val mutex = inflight.getOrPut(key) { Mutex() }
        return mutex.withLock {
            cache.get(url)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                fetchSemaphore.withPermit {
                    cache.get(url)?.let { return@withPermit it }
                    val bytes = ZaloBridge.nativeFetchPhotoBytes(url) ?: return@withPermit null
                    if (bytes.isEmpty()) return@withPermit null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight)
                    if (longest > maxDimPx && maxDimPx > 0) {
                        while ((longest / (sample * 2)) >= maxDimPx) {
                            sample *= 2
                        }
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: return@withPermit null
                    val img = bmp.asImageBitmap()
                    cache.put(url, img)
                    img
                }
            }
        }
    }

    suspend fun saveToGallery(context: Context, url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = ZaloBridge.nativeFetchPhotoBytes(url)
                ?.takeIf { it.isNotEmpty() }
                ?: error("Không tải được dữ liệu ảnh")
            val filename = "Zalux_${System.currentTimeMillis()}.jpg"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Zalux")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Không tạo được mục MediaStore")
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Không ghi được ảnh")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Đã lưu vào Thư viện/Zalux"
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
                val target = File(dir, filename)
                FileOutputStream(target).use { it.write(bytes) }
                "Đã lưu: ${target.name}"
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }
}

object VoicePlayer {
    private var player: MediaPlayer? = null
    private var currentKey: String? = null

    suspend fun play(
        context: Context,
        key: String,
        url: String,
        onComplete: () -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val bytes = ZaloBridge.nativeFetchPhotoBytes(url) ?: return@withContext false
        if (bytes.isEmpty()) return@withContext false
        val ext = if (url.contains(".aac", ignoreCase = true)) ".aac" else ".m4a"
        val tmp = File(context.cacheDir, "voice_${key.hashCode()}$ext")
        FileOutputStream(tmp).use { it.write(bytes) }
        withContext(Dispatchers.Main) {
            stop()
            runCatching {
                val mp = MediaPlayer().apply {
                    setDataSource(tmp.absolutePath)
                    setOnCompletionListener {
                        currentKey = null
                        onComplete()
                    }
                    prepare()
                    start()
                }
                player = mp
                currentKey = key
                true
            }.getOrElse {
                stop()
                false
            }
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        currentKey = null
    }
}
