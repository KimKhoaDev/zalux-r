package io.zalux.android.media

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.Image
import android.media.ImageReader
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
import android.util.Range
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
    private var imageReader: ImageReader? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var screenShareEncoder: MediaCodec? = null
    private var screenShareDrainThread: Thread? = null
    private val screenShareRunning = AtomicBoolean(false)
    private var lastCameraFront: Boolean = true
    private var lastLowBandwidth: Boolean = false
    private var tmpSrcPlane: ByteArray = ByteArray(0)
    private var tmpDstPlane: ByteArray = ByteArray(0)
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
        }.onFailure { android.util.Log.e("ZaluxCall", "AudioRecord init failed", it) }.getOrNull()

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
        }.onFailure { android.util.Log.e("ZaluxCall", "AudioTrack init failed", it) }.getOrNull()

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
                        Thread.sleep(2)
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
                    val pcm = ZaloBridge.nativePollCallAudio(25)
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
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            var codec: MediaCodec? = null
            var activeHevc: Boolean? = null
            val info = MediaCodec.BufferInfo()

            try {
                while (decoderRunning.get()) {
                    val framed = ZaloBridge.nativePollCallVideo(15) ?: continue
                    if (framed.size <= 1) continue
                    val isHevc = framed[0].toInt() == 1

                    if (codec == null || activeHevc != isHevc) {
                        runCatching { codec?.stop() }
                        runCatching { codec?.release() }
                        val mime = if (isHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
                        codec = runCatching {
                            MediaCodec.createDecoderByType(mime).apply {
                                val fmt = MediaFormat.createVideoFormat(mime, 480, 640).apply {
                                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                                    }
                                }
                                configure(fmt, surface, null, 0)
                                start()
                            }
                        }.getOrElse {
                            runCatching {
                                MediaCodec.createDecoderByType(mime).apply {
                                    val fmt = MediaFormat.createVideoFormat(mime, 480, 640)
                                    configure(fmt, surface, null, 0)
                                    start()
                                }
                            }.onFailure { err -> android.util.Log.e("ZaluxCall", "Decoder init failed", err) }.getOrNull()
                        }
                        activeHevc = isHevc
                    }

                    val c = codec ?: continue
                    val inIdx = c.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val payloadLen = framed.size - 1
                            val n = minOf(inBuf.remaining(), payloadLen)
                            inBuf.put(framed, 1, n)
                            c.queueInputBuffer(inIdx, 0, n, System.nanoTime() / 1000L, 0)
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
    fun startCamera(context: Context, previewSurface: Surface?, front: Boolean, lowBandwidth: Boolean = false) {
        if (cameraRunning.get() && lastCameraFront == front && lastPreviewSurface == previewSurface && lastLowBandwidth == lowBandwidth) {
            return
        }
        stopCamera()
        lastCameraFront = front
        lastLowBandwidth = lowBandwidth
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

        val chars = runCatching { cm.getCameraCharacteristics(camId) }.getOrNull()
        val sensorOrientation = chars?.get(CameraCharacteristics.SENSOR_ORIENTATION)
            ?: if (front) 270 else 90
        val swapDims = sensorOrientation == 90 || sensorOrientation == 270
        val fpsRanges = chars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val targetFpsRange: Range<Int>? = fpsRanges
            ?.filter { it.upper in 12..20 }
            ?.minByOrNull { it.upper }

        // Always pick 16-aligned dimensions (360 is NOT divisible by 16 and fails on many hardware H.264 encoders!)
        val supportedYuv = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.YUV_420_888)
        val chosenSize = if (lowBandwidth) {
            supportedYuv?.firstOrNull { it.width == 320 && it.height == 240 }
                ?: supportedYuv?.firstOrNull { it.width == 640 && it.height == 480 }
        } else {
            supportedYuv?.firstOrNull { it.width == 640 && it.height == 480 }
                ?: supportedYuv?.firstOrNull { it.width % 16 == 0 && it.height % 16 == 0 && it.width in 320..640 && it.height in 240..480 }
        }
        val capW = chosenSize?.width ?: if (lowBandwidth) 320 else 640
        val capH = chosenSize?.height ?: if (lowBandwidth) 240 else 480
        val encW = if (swapDims) capH else capW
        val encH = if (swapDims) capW else capH
        val targetBitrate = if (lowBandwidth) 180_000 else 400_000

        val ht = HandlerThread("zalux-cam2").apply { start() }
        val h = Handler(ht.looper)
        cameraThread = ht
        cameraHandler = h

        fun tryCreateEncoder(w: Int, hPx: Int, colorFmt: Int, withPriority: Boolean): MediaCodec? {
            var c: MediaCodec? = null
            return runCatching {
                c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, hPx).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFmt)
                    setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    if (withPriority) setInteger(MediaFormat.KEY_PRIORITY, 0)
                }
                c!!.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                c!!
            }.onFailure { err ->
                android.util.Log.w("ZaluxCall", "Encoder init failed ${w}x${hPx} fmt=$colorFmt: ${err.message}")
                runCatching { c?.release() }
            }.getOrNull()
        }

        var useSurfaceFallback = false
        val enc = tryCreateEncoder(encW, encH, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible, true)
            ?: tryCreateEncoder(encW, encH, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible, false)
            ?: run {
                useSurfaceFallback = true
                tryCreateEncoder(capW, capH, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface, false)
            }
            ?: return

        val encSurface: Surface? = if (useSurfaceFallback) enc.createInputSurface() else null
        enc.start()
        videoEncoder = enc
        encoderInputSurface = encSurface
        cameraRunning.set(true)

        val reader: ImageReader? = if (!useSurfaceFallback) {
            ImageReader.newInstance(capW, capH, ImageFormat.YUV_420_888, 3).also { r ->
                imageReader = r
                var lastFrameNs = 0L
                val minIntervalNs = 60_000_000L // ~16 fps cap
                r.setOnImageAvailableListener({ ir ->
                    val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        if (!cameraRunning.get()) return@setOnImageAvailableListener
                        val nowNs = System.nanoTime()
                        if (nowNs - lastFrameNs < minIntervalNs) return@setOnImageAvailableListener
                        val codec = videoEncoder ?: return@setOnImageAvailableListener
                        val inIdx = codec.dequeueInputBuffer(0)
                        if (inIdx < 0) return@setOnImageAvailableListener
                        val dstImg = codec.getInputImage(inIdx)
                        if (dstImg == null) {
                            codec.queueInputBuffer(inIdx, 0, 0, nowNs / 1000L, 0)
                            return@setOnImageAvailableListener
                        }
                        val ok = runCatching {
                            rotateYuvImage(img, dstImg, sensorOrientation, mirrorX = front)
                        }.onFailure { err ->
                            android.util.Log.w("ZaluxCall", "rotateYuvImage failed: ${err.message}")
                        }.isSuccess
                        val sizeBytes = if (ok) encW * encH * 3 / 2 else 0
                        codec.queueInputBuffer(inIdx, 0, sizeBytes, nowNs / 1000L, 0)
                        if (ok) lastFrameNs = nowNs
                    } catch (_: Throwable) {
                    } finally {
                        img.close()
                    }
                }, h)
            }
        } else {
            null
        }

        encoderDrainThread = Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            val info = MediaCodec.BufferInfo()
            var configNal: ByteArray? = null
            try {
                while (cameraRunning.get()) {
                    val outIdx = enc.dequeueOutputBuffer(info, 5_000)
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
            if (encSurface != null) add(encSurface)
            if (reader != null) add(reader.surface)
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
                        val reqBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            targets.forEach { addTarget(it) }
                            if (targetFpsRange != null) {
                                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, targetFpsRange)
                            }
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
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null
        lastPreviewSurface = null
    }

    @Synchronized
    fun startScreenShare(context: Context, resultCode: Int, data: Intent): Boolean {
        stopScreenShare(context)
        stopCamera()
        ScreenShareService.start(context)
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            ?: return false
        val proj = runCatching { mgr.getMediaProjection(resultCode, data) }.getOrNull() ?: return false
        val dm = context.resources.displayMetrics
        val w = 720
        val h = ((dm.heightPixels.toFloat() / dm.widthPixels.coerceAtLeast(1)) * w)
            .toInt()
            .coerceIn(720, 1280)
            .let { it - (it % 16) }
        val dpi = dm.densityDpi

        val enc = runCatching {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
        }.onFailure {
            runCatching { proj.stop() }
            ScreenShareService.stop(context)
        }.getOrNull() ?: return false

        val surface = enc.createInputSurface()
        enc.start()
        mediaProjection = proj
        screenShareEncoder = enc
        screenShareRunning.set(true)

        virtualDisplay = runCatching {
            proj.createVirtualDisplay(
                "ZaluxScreenShare",
                w,
                h,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null,
            )
        }.getOrNull()

        screenShareDrainThread = Thread {
            val info = MediaCodec.BufferInfo()
            var configNal: ByteArray? = null
            try {
                while (screenShareRunning.get()) {
                    val outIdx = enc.dequeueOutputBuffer(info, 10_000)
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
            name = "zalux-screen-tx"
            start()
        }
        return true
    }

    @Synchronized
    fun stopScreenShare(context: Context) {
        screenShareRunning.set(false)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        screenShareDrainThread?.join(200)
        screenShareDrainThread = null
        runCatching { screenShareEncoder?.stop() }
        runCatching { screenShareEncoder?.release() }
        screenShareEncoder = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        ScreenShareService.stop(context)
    }

    @Synchronized
    fun stopAll(context: Context) {
        stopScreenShare(context)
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
            if (target != null && am.setCommunicationDevice(target)) {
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

    private fun rotateYuvImage(src: Image, dst: Image, degrees: Int, mirrorX: Boolean) {
        val srcW = src.width
        val srcH = src.height
        val dstW = dst.width
        val dstH = dst.height
        val deg = ((degrees % 360) + 360) % 360
        for (p in 0..2) {
            val sp = src.planes[p]
            val dp = dst.planes[p]
            val sW = if (p == 0) srcW else srcW / 2
            val sH = if (p == 0) srcH else srcH / 2
            val dW = if (p == 0) dstW else dstW / 2
            val dH = if (p == 0) dstH else dstH / 2
            val sBuf = sp.buffer
            val dBuf = dp.buffer
            val sRow = sp.rowStride
            val sPix = sp.pixelStride
            val dRow = dp.rowStride
            val dPix = dp.pixelStride

            sBuf.rewind()
            val sRead = sBuf.remaining()
            if (tmpSrcPlane.size < sRead) tmpSrcPlane = ByteArray(sRead)
            val srcArr = tmpSrcPlane
            sBuf.get(srcArr, 0, sRead)
            sBuf.rewind()

            dBuf.rewind()
            val dLimit = dBuf.remaining()

            if (dPix == 1) {
                if (tmpDstPlane.size < dLimit) tmpDstPlane = ByteArray(dLimit)
                val dstArr = tmpDstPlane
                when (deg) {
                    90 -> for (dy in 0 until dH) {
                        val dOff = dy * dRow
                        val sx = dy
                        for (dx in 0 until dW) {
                            val mx = if (mirrorX) (dW - 1 - dx) else dx
                            val sIdx = (sH - 1 - mx) * sRow + sx * sPix
                            val dIdx = dOff + dx
                            if (sIdx in 0 until sRead && dIdx in 0 until dLimit) dstArr[dIdx] = srcArr[sIdx]
                        }
                    }
                    180 -> for (dy in 0 until dH) {
                        val dOff = dy * dRow
                        val sOff = (sH - 1 - dy) * sRow
                        for (dx in 0 until dW) {
                            val mx = if (mirrorX) (dW - 1 - dx) else dx
                            val sIdx = sOff + (sW - 1 - mx) * sPix
                            val dIdx = dOff + dx
                            if (sIdx in 0 until sRead && dIdx in 0 until dLimit) dstArr[dIdx] = srcArr[sIdx]
                        }
                    }
                    270 -> for (dy in 0 until dH) {
                        val dOff = dy * dRow
                        val sx = sW - 1 - dy
                        for (dx in 0 until dW) {
                            val mx = if (mirrorX) (dW - 1 - dx) else dx
                            val sIdx = mx * sRow + sx * sPix
                            val dIdx = dOff + dx
                            if (sIdx in 0 until sRead && dIdx in 0 until dLimit) dstArr[dIdx] = srcArr[sIdx]
                        }
                    }
                    else -> for (dy in 0 until dH) {
                        val dOff = dy * dRow
                        val sOff = dy * sRow
                        for (dx in 0 until dW) {
                            val mx = if (mirrorX) (dW - 1 - dx) else dx
                            val sIdx = sOff + mx * sPix
                            val dIdx = dOff + dx
                            if (sIdx in 0 until sRead && dIdx in 0 until dLimit) dstArr[dIdx] = srcArr[sIdx]
                        }
                    }
                }
                dBuf.put(dstArr, 0, dLimit)
                dBuf.rewind()
            } else {
                // Interleaved UV (pixelStride == 2): write only this channel's bytes without reading dBuf
                for (dy in 0 until dH) {
                    val dOff = dy * dRow
                    for (dx in 0 until dW) {
                        val mx = if (mirrorX) (dW - 1 - dx) else dx
                        val sx: Int
                        val sy: Int
                        when (deg) {
                            90 -> { sx = dy; sy = sH - 1 - mx }
                            180 -> { sx = sW - 1 - mx; sy = sH - 1 - dy }
                            270 -> { sx = sW - 1 - dy; sy = mx }
                            else -> { sx = mx; sy = dy }
                        }
                        val sIdx = sy * sRow + sx * sPix
                        val dIdx = dOff + dx * dPix
                        if (sIdx in 0 until sRead && dIdx in 0 until dLimit) {
                            dBuf.put(dIdx, srcArr[sIdx])
                        }
                    }
                }
                dBuf.rewind()
            }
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
