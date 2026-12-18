package io.zalux.android.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Simple, low-overhead inline AAC (.m4a) voice recorder for chat composer (Android 7.0+).
 */
class VoiceRecorder {
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(context: Context): Boolean {
        cancel()
        val f = File(context.cacheDir, "zalux_voice_${System.currentTimeMillis()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return runCatching {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(16_000)
            rec.setAudioEncodingBitRate(48_000)
            rec.setAudioChannels(1)
            rec.setOutputFile(f.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            outFile = f
            startedAtMs = System.currentTimeMillis()
            true
        }.getOrElse {
            runCatching { rec.release() }
            runCatching { f.delete() }
            recorder = null
            outFile = null
            false
        }
    }

    fun maxAmplitude(): Int {
        return runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
    }

    fun stopAndGetFile(): File? {
        val r = recorder ?: return null
        val f = outFile
        recorder = null
        outFile = null
        val elapsed = System.currentTimeMillis() - startedAtMs
        return runCatching {
            r.stop()
            r.release()
            if (elapsed < 400L || f == null || !f.exists() || f.length() < 256L) {
                f?.delete()
                null
            } else {
                f
            }
        }.getOrElse {
            runCatching { r.release() }
            f?.delete()
            null
        }
    }

    fun cancel() {
        val r = recorder
        val f = outFile
        recorder = null
        outFile = null
        if (r != null) {
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        runCatching { f?.delete() }
    }
}
