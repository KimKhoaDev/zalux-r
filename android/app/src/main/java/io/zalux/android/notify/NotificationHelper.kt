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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object NotificationHelper {
    const val EXTRA_THREAD_ID = "zalux_open_thread_id"
    const val CHANNEL_MESSAGES = "zalux_messages_v2"
    const val CHANNEL_CALLS = "zalux_calls_v2"
    const val CHANNEL_SERVICE = "zalux_keepalive_v1"

    private const val CALL_NOTIFICATION_ID = 90_001
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeCallRingtone: Ringtone? = null
    private var ringRepeatJob: Job? = null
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
            setSound(null, null) // Sound managed directly so custom URI takes effect immediately
            enableVibration(false)
            enableLights(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Cuộc gọi đến",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Thông báo cuộc gọi Zalo"
            setSound(null, null) // Looping ringtone managed directly
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            "Kết nối nền Zalux",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Giữ kết nối WebSocket nhận tin nhắn & cuộc gọi"
            setSound(null, null)
            enableVibration(false)
        }

        nm.createNotificationChannel(msgChannel)
        nm.createNotificationChannel(callChannel)
        nm.createNotificationChannel(serviceChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun buildKeepAliveNotification(context: Context): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_zalux)
            .setContentTitle("Zalux đang chạy nền")
            .setContentText("Đang lắng nghe tin nhắn và cuộc gọi mới")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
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
                vibrateOnce(context, 140L)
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

        val notif = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_zalux)
            .setContentTitle(title.ifBlank { "Tin nhắn Zalo" })
            .setContentText(body.ifBlank { "[Tin nhắn mới]" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { "[Tin nhắn mới]" }))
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

        if (!settings.callRingtoneEnabled || activeCallRingtone?.isPlaying == true) return
        stopPreview()

        val uri = parseRingtoneUri(settings.callRingtoneUri)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        runCatching {
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            ringtone.play()
            activeCallRingtone = ringtone

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                ringRepeatJob?.cancel()
                ringRepeatJob = scope.launch {
                    while (isActive) {
                        delay(1_500L)
                        if (activeCallRingtone?.isPlaying == false) {
                            runCatching { activeCallRingtone?.play() }
                        }
                    }
                }
            }
        }

        if (settings.vibrationEnabled) {
            startCallVibration(context)
        }
    }

    fun stopCallRinging(context: Context) {
        ringRepeatJob?.cancel()
        ringRepeatJob = null
        runCatching { activeCallRingtone?.stop() }
        activeCallRingtone = null
        stopVibration(context)
        runCatching {
            NotificationManagerCompat.from(context).cancel(CALL_NOTIFICATION_ID)
        }
    }

    fun previewRingtone(context: Context, uriStr: String, isCall: Boolean) {
        stopPreview()
        val uri = parseRingtoneUri(uriStr) ?: RingtoneManager.getDefaultUri(
            if (isCall) RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION
        ) ?: return
        runCatching {
            val r = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(
                    if (isCall) AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                    else AudioAttributes.USAGE_NOTIFICATION
                )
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
        runCatching { previewRingtoneObj?.stop() }
        previewRingtoneObj = null
    }

    fun getRingtoneTitle(context: Context, uriStr: String, isCall: Boolean): String {
        if (uriStr.isBlank()) return "Mặc định hệ thống"
        val uri = parseRingtoneUri(uriStr) ?: return "Mặc định hệ thống"
        return runCatching {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: if (isCall) "Nhạc chuông tuỳ chỉnh" else "Âm báo tuỳ chỉnh"
    }

    private fun playNotificationSound(context: Context, customUriStr: String) {
        val uri = parseRingtoneUri(customUriStr)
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

    private fun parseRingtoneUri(raw: String): Uri? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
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
