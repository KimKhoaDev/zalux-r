package io.zalux.android.bridge

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    external fun nativeSetPinConversation(threadId: String, pinned: Boolean): String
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
    private val cache = LruCache<String, ImageBitmap>(96)
    private val inflight = ConcurrentHashMap<String, Mutex>()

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
                val bytes = ZaloBridge.nativeFetchPhotoBytes(url) ?: return@withContext null
                if (bytes.isEmpty()) return@withContext null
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
                    ?: return@withContext null
                val img = bmp.asImageBitmap()
                cache.put(url, img)
                img
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }
}
