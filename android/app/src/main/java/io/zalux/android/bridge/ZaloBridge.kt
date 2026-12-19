package io.zalux.android.bridge

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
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
    external fun nativeCallInvite(peerUid: String, peerName: String, isGroup: Boolean, video: Boolean): String
    external fun nativeCallSetCamera(on: Boolean, isGroup: Boolean): String
    external fun nativeCallAccept(callId: String, isGroup: Boolean): String
    external fun nativeCallDecline(callId: String, isGroup: Boolean): String
    external fun nativeCallHangup(isGroup: Boolean): String
    external fun nativeCallMute(callId: String, muted: Boolean, isGroup: Boolean)
    external fun nativeCallSpeaker(speakerOff: Boolean, isGroup: Boolean)
    external fun nativePushCallAudio(pcm: ShortArray)
    external fun nativePollCallAudio(timeoutMs: Int): ShortArray?
    external fun nativePushCallVideo(nal: ByteArray)
    external fun nativePollCallVideo(timeoutMs: Int): ByteArray?
    external fun nativeShrinkMemory()
    external fun nativeCheckpointDb(): String
    external fun nativeTypingStart(threadId: String)
    external fun nativeTypingStop(threadId: String)
    external fun nativeSaveToCloud(threadId: String, msgId: String, cliId: String, cloudId: String): String
    external fun nativeSendContactCard(threadId: String, contactUid: String, phone: String): String
    external fun nativePollDetail(pollId: Long): String
    external fun nativePollAddOption(pollId: Long, optionText: String): String
    external fun nativePollLock(pollId: Long): String
    external fun nativeTodoList(): String
    external fun nativeTodoCreate(content: String, dueMs: Long, threadId: String): String
    external fun nativeTodoUpdateStatus(id: String, done: Boolean): String
    external fun nativeTodoDelete(id: String): String
    external fun nativeSetMuteTimed(threadId: String, action: Long, durationSecs: Long): String
    external fun nativeCreateGroup(name: String, membersJson: String): String
    external fun nativeRenameGroup(groupId: String, name: String): String
    external fun nativeGroupInviteMembers(groupId: String, membersJson: String): String
    external fun nativeGroupRemoveMembers(groupId: String, membersJson: String): String
    external fun nativeGroupLeave(groupId: String, silent: Boolean): String
    external fun nativeGroupLink(groupId: String, action: String): String
}

@OptIn(ExperimentalCoroutinesApi::class)
object PhotoCache {
    private val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 10L).toInt().coerceIn(6 * 1024, 24 * 1024)
    private val cache = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }
    private val inflight = ConcurrentHashMap<String, Mutex>()
    private val diskDispatcher = Dispatchers.IO.limitedParallelism(8)
    private val netDispatcher = Dispatchers.IO.limitedParallelism(12)
    private val writeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "zalux-img-disk").apply { isDaemon = true }
    }
    private val writeCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val HEX = "0123456789abcdef".toCharArray()

    @Volatile
    private var diskCacheDir: File? = null

    fun init(context: Context) {
        val dir = File(context.cacheDir, "img_cache")
        if (!dir.exists()) runCatching { dir.mkdirs() }
        diskCacheDir = dir
    }

    fun peek(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        return cache.get(url)
    }

    suspend fun load(url: String, maxDimPx: Int): ImageBitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }

        val key = "$url@$maxDimPx"
        val mutex = inflight.getOrPut(key) { Mutex() }
        return try {
            mutex.withLock {
                cache.get(url)?.let { return@withLock it }
                val diskFile = diskCacheDir?.let { File(it, sha256Hex(url)) }
                val cachedBytes = if (diskFile != null) {
                    withContext(diskDispatcher) {
                        if (diskFile.isFile && diskFile.length() > 0L) {
                            runCatching { diskFile.readBytes() }.getOrNull()
                        } else null
                    }
                } else null

                val bytes = cachedBytes ?: withContext(netDispatcher) {
                    ZaloBridge.nativeFetchPhotoBytes(url)
                }?.also { fetched ->
                    if (fetched.isNotEmpty() && diskFile != null) {
                        writeExecutor.execute {
                            runCatching {
                                diskFile.writeBytes(fetched)
                                if (writeCounter.incrementAndGet() % 30 == 0) {
                                    trimDiskCacheIfNeeded()
                                }
                            }
                        }
                    }
                }

                if (bytes == null || bytes.isEmpty()) return@withLock null

                withContext(Dispatchers.Default) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight)
                    if (longest > maxDimPx && maxDimPx > 0) {
                        while ((longest / (sample * 2)) >= maxDimPx) {
                            sample *= 2
                        }
                    }
                    val isJpeg = bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        if (isJpeg) inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: return@withContext null
                    val img = bmp.asImageBitmap()
                    cache.put(url, img)
                    img
                }
            }
        } finally {
            inflight.remove(key, mutex)
        }
    }

    suspend fun saveToGallery(context: Context, url: String): Result<String> = withContext(Dispatchers.IO) {
        val diskFile = diskCacheDir?.let { File(it, sha256Hex(url)) }
        val bytes = (if (diskFile != null && diskFile.isFile && diskFile.length() > 0L) {
            runCatching { diskFile.readBytes() }.getOrNull()
        } else null)
            ?: ZaloBridge.nativeFetchPhotoBytes(url)?.takeIf { it.isNotEmpty() }
            ?: return@withContext Result.failure(IllegalStateException("Không tải được dữ liệu ảnh"))
        saveImageBytesToGallery(context, bytes, "Zalux_${System.currentTimeMillis()}.jpg", "image/jpeg")
    }

    suspend fun saveQrToGallery(context: Context, base64: String): Result<String> = withContext(Dispatchers.IO) {
        val raw = runCatching { Base64.decode(base64, Base64.DEFAULT) }
            .getOrElse { return@withContext Result.failure(IllegalArgumentException("Mã QR không hợp lệ")) }
        if (raw.isEmpty()) return@withContext Result.failure(IllegalStateException("Chưa có dữ liệu QR"))
        saveImageBytesToGallery(context, raw, "Zalux_QR_${System.currentTimeMillis()}.png", "image/png")
    }

    private fun saveImageBytesToGallery(
        context: Context,
        bytes: ByteArray,
        filename: String,
        mimeType: String,
    ): Result<String> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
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

    private fun trimDiskCacheIfNeeded() {
        val dir = diskCacheDir ?: return
        val files = dir.listFiles() ?: return
        if (files.size < 180) return
        val total = files.sumOf { it.length() }
        if (total <= 40L * 1024L * 1024L) return
        files.sortedBy { it.lastModified() }.take(files.size / 3).forEach { it.delete() }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    fun trimToHalf() {
        cache.trimToSize(cache.maxSize() / 2)
    }

    fun evictMemory() {
        cache.evictAll()
    }

    fun clear() {
        cache.evictAll()
        runCatching { diskCacheDir?.listFiles()?.forEach { it.delete() } }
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
