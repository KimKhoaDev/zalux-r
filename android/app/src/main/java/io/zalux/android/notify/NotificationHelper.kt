package io.zalux.android.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.zalux.android.MainActivity
import io.zalux.android.R
import io.zalux.android.model.CallOverlay
import io.zalux.android.model.UiSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class ZaluxSoundItem(
    val file: String,
    val name: String,
)

object ZaluxSounds {
    val notiSounds = listOf(
        ZaluxSoundItem("noti-pop.mp3", "Pop ngắn (Mặc định)"),
        ZaluxSoundItem("noti-chime.mp3", "Chuông thanh"),
        ZaluxSoundItem("noti-bells.mp3", "Chuông gió"),
        ZaluxSoundItem("noti-bubble.mp3", "Bong bóng"),
        ZaluxSoundItem("noti-confirm.mp3", "Xác nhận"),
        ZaluxSoundItem("noti-digital.mp3", "Kỹ thuật số"),
        ZaluxSoundItem("noti-doorbell.mp3", "Chuông cửa"),
        ZaluxSoundItem("noti-elevator.mp3", "Thang máy"),
        ZaluxSoundItem("noti-flute.mp3", "Tiếng sáo"),
        ZaluxSoundItem("noti-interface.mp3", "Giao diện"),
        ZaluxSoundItem("noti-longpop.mp3", "Bật nhẹ"),
        ZaluxSoundItem("noti-magic.mp3", "Lung linh"),
        ZaluxSoundItem("noti-positive.mp3", "Tích cực"),
        ZaluxSoundItem("noti-scifi.mp3", "Khoa học viễn tưởng"),
    )

    val callRingtones = listOf(
        ZaluxSoundItem("ringtone-classic.mp3", "Điện thoại văn phòng (Mặc định)"),
        ZaluxSoundItem("ringtone-marimba.mp3", "Marimba"),
        ZaluxSoundItem("ringtone-marimba-waiting.mp3", "Marimba chờ"),
        ZaluxSoundItem("ringtone-old.mp3", "Điện thoại cổ điển"),
        ZaluxSoundItem("ringtone-vintage.mp3", "Cổ điển nhẹ"),
        ZaluxSoundItem("ringtone-hold.mp3", "Chờ máy"),
        ZaluxSoundItem("ringtone-waiting.mp3", "Nhạc chờ"),
        ZaluxSoundItem("ringtone-urgent.mp3", "Khẩn cấp"),
        ZaluxSoundItem("ringtone-futuristic.mp3", "Tương lai"),
        ZaluxSoundItem("ringtone-spell.mp3", "Phép thuật"),
        ZaluxSoundItem("ringtone-toy.mp3", "Chuông vui nhộn"),
    )
}

object NotificationHelper {
    const val EXTRA_THREAD_ID = "zalux_open_thread_id"
    const val CHANNEL_MESSAGES = "zalux_messages_v3"
    const val CHANNEL_CALLS = "zalux_calls_v3"

    private const val CALL_NOTIFICATION_ID = 90_001
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeCallPlayer: MediaPlayer? = null
    private var activeCallRingtone: Ringtone? = null
    private var activeMsgPlayer: MediaPlayer? = null
    private var previewPlayer: MediaPlayer? = null
    private var previewRingtoneObj: Ringtone? = null
    private var previewStopJob: Job? = null
    private var lastNotifySoundMs: Long = 0L

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Tin nhắn mới",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Thông báo tin nhắn Zalo mới"
            setSound(null, null)
            enableVibration(false)
            enableLights(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Cuộc gọi đến",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Thông báo cuộc gọi Zalo"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannel(msgChannel)
        nm.createNotificationChannel(callChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun showMessageNotification(
        context: Context,
        threadId: String,
        title: String,
        body: String,
        settings: UiSettings,
        appInForeground: Boolean,
    ) {
        if (!settings.notificationsEnabled) return
        ensureChannels(context)

        val now = System.currentTimeMillis()
        if (settings.messageSoundEnabled && now - lastNotifySoundMs >= 900L) {
            lastNotifySoundMs = now
            playNotificationSound(context, settings.messageRingtoneUri)
            if (settings.vibrationEnabled) {
                vibrateOnce(context, 120L)
            }
        }

        if (appInForeground || !hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_THREAD_ID, threadId)
        }
        val pi = PendingIntent.getActivity(
            context,
            threadId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val shownBody = if (settings.notifyHidePreview) {
            "Bạn có tin nhắn mới"
        } else {
            body.ifBlank { "[Tin nhắn mới]" }
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_zalux)
            .setContentTitle(title.ifBlank { "Tin nhắn Zalo" })
            .setContentText(shownBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(shownBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(threadId.hashCode(), notif)
        }
    }

    fun cancelThreadNotification(context: Context, threadId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(threadId.hashCode())
        }
    }

    fun startCallRinging(
        context: Context,
        call: CallOverlay,
        settings: UiSettings,
    ) {
        if (!call.incoming || call.status.lowercase() != "ringing") return
        ensureChannels(context)

        if (hasNotificationPermission(context)) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                CALL_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val label = if (call.isGroup) "Cuộc gọi nhóm đến" else if (call.video) "Cuộc gọi video đến" else "Cuộc gọi thoại đến"
            val notif = NotificationCompat.Builder(context, CHANNEL_CALLS)
                .setSmallIcon(R.drawable.ic_stat_zalux)
                .setContentTitle(call.peerName)
                .setContentText(label)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(pi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(CALL_NOTIFICATION_ID, notif)
            }
        }

        if (!settings.callRingtoneEnabled || activeCallPlayer?.isPlaying == true || activeCallRingtone?.isPlaying == true) {
            return
        }
        stopPreview()

        val chosen = settings.callRingtoneUri.ifBlank { "ringtone-classic.mp3" }
        val playedAsset = playAssetMedia(
            context = context,
            assetFile = chosen,
            usage = AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            loop = true,
        )?.also { activeCallPlayer = it } != null

        if (!playedAsset) {
            val uri = parseRingtoneUri(chosen)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                runCatching {
                    val r = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
                    r.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) r.isLooping = true
                    r.play()
                    activeCallRingtone = r
                }
            }
        }

        if (settings.vibrationEnabled) {
            startCallVibration(context)
        }
    }

    fun stopCallRinging(context: Context) {
        runCatching { activeCallPlayer?.stop() }
        runCatching { activeCallPlayer?.release() }
        activeCallPlayer = null
        runCatching { activeCallRingtone?.stop() }
        activeCallRingtone = null
        stopVibration(context)
        runCatching {
            NotificationManagerCompat.from(context).cancel(CALL_NOTIFICATION_ID)
        }
    }

    fun previewRingtone(context: Context, soundPref: String, isCall: Boolean) {
        stopPreview()
        val target = soundPref.ifBlank {
            if (isCall) "ringtone-classic.mp3" else "noti-pop.mp3"
        }
        val usage = if (isCall) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_NOTIFICATION
        val assetMp = playAssetMedia(context, target, usage, loop = false)
        if (assetMp != null) {
            previewPlayer = assetMp
            previewStopJob = scope.launch {
                delay(3_200L)
                stopPreview()
            }
            return
        }
        val uri = parseRingtoneUri(target) ?: RingtoneManager.getDefaultUri(
            if (isCall) RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION
        ) ?: return
        runCatching {
            val r = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            r.play()
            previewRingtoneObj = r
            previewStopJob = scope.launch {
                delay(3_200L)
                stopPreview()
            }
        }
    }

    fun stopPreview() {
        previewStopJob?.cancel()
        previewStopJob = null
        runCatching { previewPlayer?.stop() }
        runCatching { previewPlayer?.release() }
        previewPlayer = null
        runCatching { previewRingtoneObj?.stop() }
        previewRingtoneObj = null
    }

    fun getRingtoneTitle(context: Context, soundPref: String, isCall: Boolean): String {
        val clean = soundPref.trim()
        if (clean.isEmpty()) {
            return if (isCall) "Điện thoại văn phòng (Mặc định)" else "Pop ngắn (Mặc định)"
        }
        ZaluxSounds.notiSounds.find { it.file == clean }?.let { return it.name }
        ZaluxSounds.callRingtones.find { it.file == clean }?.let { return it.name }
        val uri = parseRingtoneUri(clean) ?: return clean
        return runCatching {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: if (isCall) "Nhạc chuông hệ thống" else "Âm báo hệ thống"
    }

    private fun playNotificationSound(context: Context, soundPref: String) {
        val target = soundPref.ifBlank { "noti-pop.mp3" }
        runCatching { activeMsgPlayer?.release() }
        activeMsgPlayer = null
        val assetMp = playAssetMedia(context, target, AudioAttributes.USAGE_NOTIFICATION, loop = false)
        if (assetMp != null) {
            activeMsgPlayer = assetMp
            assetMp.setOnCompletionListener { mp ->
                runCatching { mp.release() }
                if (activeMsgPlayer === mp) activeMsgPlayer = null
            }
            return
        }
        val uri = parseRingtoneUri(target)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        runCatching {
            val r = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            r.play()
        }
    }

    private fun playAssetMedia(
        context: Context,
        assetFile: String,
        usage: Int,
        loop: Boolean,
    ): MediaPlayer? {
        if (!assetFile.endsWith(".mp3", ignoreCase = true) || assetFile.contains('/')) return null
        return runCatching {
            val afd = context.assets.openFd("sounds/$assetFile")
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = loop
                prepare()
                start()
            }
        }.getOrNull()
    }

    private fun parseRingtoneUri(raw: String): Uri? {
        val trimmed = raw.trim()
        if (!trimmed.contains("://")) return null
        return runCatching { Uri.parse(trimmed) }.getOrNull()
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateOnce(context: Context, ms: Long) {
        val v = getVibrator(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private fun startCallVibration(context: Context) {
        val v = getVibrator(context) ?: return
        val pattern = longArrayOf(0L, 800L, 600L)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
        }
    }

    private fun stopVibration(context: Context) {
        runCatching { getVibrator(context)?.cancel() }
    }
}
