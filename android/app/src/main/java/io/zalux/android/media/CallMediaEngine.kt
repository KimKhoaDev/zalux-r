package io.zalux.android.media

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import io.zalux.android.bridge.ZaloBridge
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-duplex Android 7.0+ voice & hardware H.264/HEVC video engine bridging directly
 * to Rust `zalo-media` / `zalo-app` call channels (`16 kHz` mono Opus + Annex-B RTP).
 */
object CallMediaEngine {
    private const val SAMPLE_RATE = 16_000
    private const val FRAME_SAMPLES = 320 // 20ms @ 16kHz

    private val audioRunning = AtomicBoolean(false)
    private val decoderRunning = AtomicBoolean(false)
    private val cameraRunning = AtomicBoolean(false)

    private var recordThread: Thread? = null
    private var playThread: Thread? = null
    private var decoderThread: Thread? = null
    private var encoderDrainThread: Thread? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var remoteSurface: Surface? = null

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var videoEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var lastCameraFront: Boolean = true
    private var lastPreviewSurface: Surface? = null

    @Synchronized
    fun startAudio(context: Context, speakerOn: Boolean) {
        if (audioRunning.get()) {
            setSpeaker(context, speakerOn)
            return
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        requestCallFocus(am)
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeakerRouting(am, speakerOn)

        val minRecBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(FRAME_SAMPLES * 2 * 4)

        val rec = runCatching {
            @SuppressLint("MissingPermission")
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBytes * 2,
            )
        }.getOrNull()

        if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
            audioRecord = rec
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
                }
            }
        } else {
            runCatching { rec?.release() }
        }

        val minPlayBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(FRAME_SAMPLES * 2 * 4)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minPlayBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
            audioTrack = track
        } else {
            runCatching { track?.release() }
        }

        audioRunning.set(true)

        audioRecord?.let { r ->
            recordThread = Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                val buf = ShortArray(FRAME_SAMPLES)
                runCatching { r.startRecording() }
                while (audioRunning.get()) {
                    val read = r.read(buf, 0, buf.size)
                    if (read == buf.size) {
                        ZaloBridge.nativePushCallAudio(buf)
                    } else if (read > 0) {
                        ZaloBridge.nativePushCallAudio(buf.copyOf(read))
                    } else {
                        Thread.sleep(10)
                    }
                }
            }.apply {
                isDaemon = true
                name = "zalux-mic-tx"
                start()
            }
        }

        audioTrack?.let { t ->
            playThread = Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                runCatching { t.play() }
                while (audioRunning.get()) {
                    val pcm = ZaloBridge.nativePollCallAudio(40)
                    if (pcm != null && pcm.isNotEmpty()) {
                        t.write(pcm, 0, pcm.size)
                    }
                }
            }.apply {
                isDaemon = true
                name = "zalux-spk-rx"
                start()
            }
        }
    }

    fun setSpeaker(context: Context, on: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        applySpeakerRouting(am, on)
    }

    @Synchronized
    fun stopAudio(context: Context) {
        audioRunning.set(false)
        recordThread?.join(200)
        playThread?.join(200)
        recordThread = null
        playThread = null

        runCatching { aec?.release() }
        runCatching { ns?.release() }
        aec = null
        ns = null

        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { am.clearCommunicationDevice() }
            }
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            am.mode = AudioManager.MODE_NORMAL
            abandonCallFocus(am)
        }
    }

    @Synchronized
    fun attachRemoteSurface(surface: Surface?) {
        if (remoteSurface == surface && decoderRunning.get()) return
        stopDecoder()
        remoteSurface = surface
        if (surface == null || !surface.isValid) return

        decoderRunning.set(true)
        decoderThread = Thread {
            var codec: MediaCodec? = null
            var activeHevc: Boolean? = null
            val info = MediaCodec.BufferInfo()
            var ptsUs = 0L

            try {
                while (decoderRunning.get()) {
                    val framed = ZaloBridge.nativePollCallVideo(40) ?: continue
                    if (framed.size <= 1) continue
                    val isHevc = framed[0].toInt() == 1
                    val auBytes = framed.copyOfRange(1, framed.size)

                    if (codec == null || activeHevc != isHevc) {
                        runCatching { codec?.stop() }
                        runCatching { codec?.release() }
                        val mime = if (isHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
                        codec = runCatching {
                            MediaCodec.createDecoderByType(mime).apply {
                                val fmt = MediaFormat.createVideoFormat(mime, 640, 480)
                                configure(fmt, surface, null, 0)
                                start()
                            }
                        }.getOrNull()
                        activeHevc = isHevc
                    }

                    val c = codec ?: continue
                    val inIdx = c.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val n = minOf(inBuf.remaining(), auBytes.size)
                            inBuf.put(auBytes, 0, n)
                            c.queueInputBuffer(inIdx, 0, n, ptsUs, 0)
                            ptsUs += 33_333L
                        }
                    }
                    while (decoderRunning.get()) {
                        val outIdx = c.dequeueOutputBuffer(info, 0)
                        if (outIdx >= 0) {
                            c.releaseOutputBuffer(outIdx, true)
                        } else {
                            break
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
            }
        }.apply {
            isDaemon = true
            name = "zalux-vid-rx"
            start()
        }
    }

    @Synchronized
    fun stopDecoder() {
        decoderRunning.set(false)
        decoderThread?.join(250)
        decoderThread = null
        remoteSurface = null
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startCamera(context: Context, previewSurface: Surface?, front: Boolean) {
        if (cameraRunning.get() && lastCameraFront == front && lastPreviewSurface == previewSurface) {
            return
        }
        stopCamera()
        lastCameraFront = front
        lastPreviewSurface = previewSurface

        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val desiredFacing = if (front) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val camId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
        } ?: cm.cameraIdList.firstOrNull() ?: return

        val ht = HandlerThread("zalux-cam2").apply { start() }
        val h = Handler(ht.looper)
        cameraThread = ht
        cameraHandler = h

        val enc = runCatching {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 640, 480).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
        }.getOrNull() ?: return

        val encSurface = enc.createInputSurface()
        enc.start()
        videoEncoder = enc
        encoderInputSurface = encSurface
        cameraRunning.set(true)

        encoderDrainThread = Thread {
            val info = MediaCodec.BufferInfo()
            var configNal: ByteArray? = null
            try {
                while (cameraRunning.get()) {
                    val outIdx = enc.dequeueOutputBuffer(info, 25_000)
                    if (outIdx >= 0) {
                        val buf = enc.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            buf.get(chunk)
                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            if (isConfig) {
                                configNal = chunk
                            } else if (isKey && configNal != null) {
                                val combined = ByteArray(configNal!!.size + chunk.size)
                                System.arraycopy(configNal!!, 0, combined, 0, configNal!!.size)
                                System.arraycopy(chunk, 0, combined, configNal!!.size, chunk.size)
                                ZaloBridge.nativePushCallVideo(combined)
                            } else {
                                ZaloBridge.nativePushCallVideo(chunk)
                            }
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                    }
                }
            } catch (_: Throwable) {
            }
        }.apply {
            isDaemon = true
            name = "zalux-vid-tx"
            start()
        }

        val targets = buildList {
            add(encSurface)
            if (previewSurface != null && previewSurface.isValid) add(previewSurface)
        }

        runCatching {
            cm.openCamera(
                camId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (!cameraRunning.get()) {
                            camera.close()
                            return
                        }
                        cameraDevice = camera
                        val reqBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            targets.forEach { addTarget(it) }
                        }
                        val sessionCb = object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                if (!cameraRunning.get()) {
                                    session.close()
                                    return
                                }
                                captureSession = session
                                runCatching {
                                    session.setRepeatingRequest(reqBuilder.build(), null, h)
                                }
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {}
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val configs = targets.map { OutputConfiguration(it) }
                            val cfg = SessionConfiguration(
                                SessionConfiguration.SESSION_REGULAR,
                                configs,
                                Executors.newSingleThreadExecutor(),
                                sessionCb,
                            )
                            camera.createCaptureSession(cfg)
                        } else {
                            @Suppress("DEPRECATION")
                            camera.createCaptureSession(targets, sessionCb, h)
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                    }
                },
                h,
            )
        }
    }

    @Synchronized
    fun stopCamera() {
        cameraRunning.set(false)
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        encoderDrainThread?.join(200)
        encoderDrainThread = null
        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null
        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null
        lastPreviewSurface = null
    }

    @Synchronized
    fun stopAll(context: Context) {
        stopCamera()
        stopDecoder()
        stopAudio(context)
    }

    private fun applySpeakerRouting(am: AudioManager, speakerOn: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wantedType = if (speakerOn) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            } else {
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            }
            val target = am.availableCommunicationDevices.firstOrNull { it.type == wantedType }
            if (target != null) {
                am.setCommunicationDevice(target)
                return
            }
        }
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = speakerOn
    }

    private fun requestCallFocus(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun abandonCallFocus(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
    }
}
