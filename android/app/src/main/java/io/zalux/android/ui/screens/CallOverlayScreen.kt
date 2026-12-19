package io.zalux.android.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.media.CallMediaEngine
import io.zalux.android.model.CallOverlay
import io.zalux.android.ui.glass.FloatingGlassSurface
import io.zalux.android.ui.glass.LiquidButton
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun CallOverlayScreen(
    call: CallOverlay,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onHangup: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    showScreenShare: Boolean = true,
    onDeclineWithReply: ((String) -> Unit)? = null,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCamPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPerm = grants[Manifest.permission.RECORD_AUDIO] ?: hasAudioPerm
        hasCamPerm = grants[Manifest.permission.CAMERA] ?: hasCamPerm
    }

    var askedPermForCall by remember(call.callId) { mutableStateOf(false) }
    val needVideoPerms = call.video || call.camOn
    LaunchedEffect(call.callId, call.incoming, call.status, needVideoPerms) {
        val activeMedia = !call.incoming || call.status.lowercase() == "connected"
        if (activeMedia && (!hasAudioPerm || (needVideoPerms && !hasCamPerm)) && !askedPermForCall) {
            askedPermForCall = true
            val missing = buildList {
                if (!hasAudioPerm) add(Manifest.permission.RECORD_AUDIO)
                if (needVideoPerms && !hasCamPerm) add(Manifest.permission.CAMERA)
            }
            if (missing.isNotEmpty()) {
                permLauncher.launch(missing.toTypedArray())
            }
        }
    }

    // Start 2-way audio engine as soon as call is active/connected and mic permission is held
    val isMediaActive = !call.incoming || call.status.lowercase() == "connected"
    LaunchedEffect(call.callId, isMediaActive, hasAudioPerm, call.speakerOff) {
        if (isMediaActive && hasAudioPerm) {
            CallMediaEngine.startAudio(context, !call.speakerOff)
        }
    }

    var isScreenSharing by remember(call.callId) { mutableStateOf(false) }
    val screenShareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            isScreenSharing = CallMediaEngine.startScreenShare(context, res.resultCode, res.data!!)
        }
    }

    var remoteSurface by remember { mutableStateOf<Surface?>(null) }
    var localPreviewSurface by remember { mutableStateOf<Surface?>(null) }

    LaunchedEffect(isMediaActive, remoteSurface, call.video, call.peerCamOn) {
        if (isMediaActive && (call.video || call.peerCamOn) && remoteSurface != null) {
            CallMediaEngine.attachRemoteSurface(remoteSurface)
        } else {
            CallMediaEngine.stopDecoder()
        }
    }

    LaunchedEffect(isMediaActive, call.camOn, hasCamPerm, localPreviewSurface, call.frontCamera, dp.isWatch) {
        if (isMediaActive && call.camOn && hasCamPerm) {
            CallMediaEngine.startCamera(context, localPreviewSurface, call.frontCamera, lowBandwidth = dp.isWatch)
        } else {
            CallMediaEngine.stopCamera()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            CallMediaEngine.stopAll(context)
        }
    }

    var elapsedSecs by remember(call.connectedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(call.connectedAtMs) {
        if (call.connectedAtMs > 0L) {
            while (isActive) {
                elapsedSecs = ((System.currentTimeMillis() - call.connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSecs = 0L
        }
    }

    val statusText = when {
        call.connectedAtMs > 0L -> formatDurationSec(elapsedSecs)
        call.status.equals("incoming", true) -> "Đang gọi đến..."
        call.status.equals("ringing", true) && call.incoming -> "Đang gọi đến..."
        call.status.equals("ringing", true) -> "Đang đổ chuông..."
        call.status.equals("connected", true) -> "Đã kết nối"
        else -> call.status
    }

    val isVideoUi = isMediaActive && (call.video || call.peerCamOn || call.camOn)

    if (isVideoUi) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B14)),
        ) {
            // Remote full-screen Video SurfaceView
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                remoteSurface = holder.surface
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                                remoteSurface = holder.surface
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                remoteSurface = null
                            }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Fallback avatar center while waiting for peer's first video frame
            if (!call.peerCamOn && call.connectedAtMs <= 0L) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ZaluxAvatar(call.peerName, call.peerAvatar, if (dp.isWatch) 56.dp else 88.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(call.peerName, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text(statusText, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Local camera PiP SurfaceView
            if (call.camOn) {
                val pipW = if (dp.isWatch) 58.dp else 108.dp
                val pipH = if (dp.isWatch) 78.dp else 148.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = dp.roundTopPad + 14.dp, end = dp.horizontalPad)
                        .size(pipW, pipH)
                        .clip(RoundedRectangle(18.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedRectangle(18.dp)),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                setZOrderMediaOverlay(true)
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        localPreviewSurface = holder.surface
                                    }

                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                                        localPreviewSurface = holder.surface
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        localPreviewSurface = null
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Top Call Info Pill
            FloatingGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                tintColor = Color(0xAA0E172A),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = dp.roundTopPad + 14.dp, start = dp.horizontalPad),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        text = call.peerName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = buildString {
                            append(statusText)
                            if (call.peerMuted) append(" • Đối phương tắt mic")
                        },
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                    )
                }
            }

            // Bottom Control Dock
            FloatingGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                tintColor = Color(0xB8111A2E),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = dp.horizontalPad,
                        end = dp.horizontalPad,
                        bottom = dp.roundBottomPad + 18.dp,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (dp.isWatch) 6.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiquidButton(
                        onClick = onToggleMute,
                        backdrop = backdrop,
                        tint = if (call.muted) colors.accent else Color.Unspecified,
                        glassEnabled = glassEnabled,
                        isDarkTheme = true,
                        height = if (dp.isWatch) 38.dp else 46.dp,
                        horizontalPadding = if (dp.isWatch) 10.dp else 14.dp,
                    ) {
                        Icon(
                            if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    LiquidButton(
                        onClick = {
                            if (!hasCamPerm) {
                                permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                            } else {
                                onToggleCamera()
                            }
                        },
                        backdrop = backdrop,
                        tint = if (call.camOn) colors.accent else Color.Unspecified,
                        glassEnabled = glassEnabled,
                        isDarkTheme = true,
                        height = if (dp.isWatch) 38.dp else 46.dp,
                        horizontalPadding = if (dp.isWatch) 10.dp else 14.dp,
                    ) {
                        Icon(
                            if (call.camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    if (call.camOn && !dp.isWatch) {
                        LiquidButton(
                            onClick = onSwitchCamera,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            isDarkTheme = true,
                            height = 46.dp,
                            horizontalPadding = 14.dp,
                        ) {
                            Icon(Icons.Rounded.FlipCameraAndroid, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }

                    if (!dp.isWatch && showScreenShare) {
                        LiquidButton(
                            onClick = {
                                if (isScreenSharing) {
                                    CallMediaEngine.stopScreenShare(context)
                                    isScreenSharing = false
                                } else {
                                    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                    if (mgr != null) screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                                }
                            },
                            backdrop = backdrop,
                            tint = if (isScreenSharing) colors.accent else Color.Unspecified,
                            glassEnabled = glassEnabled,
                            isDarkTheme = true,
                            height = 46.dp,
                            horizontalPadding = 12.dp,
                        ) {
                            Text(if (isScreenSharing) "Dừng" else "Share", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!dp.isWatch) {
                        LiquidButton(
                            onClick = onToggleSpeaker,
                            backdrop = backdrop,
                            tint = if (!call.speakerOff) colors.accent else Color.Unspecified,
                            glassEnabled = glassEnabled,
                            isDarkTheme = true,
                            height = 46.dp,
                            horizontalPadding = 14.dp,
                        ) {
                            Icon(
                                if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    LiquidButton(
                        onClick = onHangup,
                        backdrop = backdrop,
                        tint = colors.danger,
                        glassEnabled = glassEnabled,
                        isDarkTheme = true,
                        height = if (dp.isWatch) 38.dp else 46.dp,
                        horizontalPadding = if (dp.isWatch) 12.dp else 16.dp,
                    ) {
                        Icon(Icons.Rounded.CallEnd, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        return
    }

    // Full-screen FaceTime / Zalo style Audio & Incoming Call UI
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF080D1A), Color(0xFF0F1B35), Color(0xFF091122)),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + if (dp.isWatch) 12.dp else 20.dp,
                bottom = dp.roundBottomPad + if (dp.isWatch) 16.dp else 28.dp,
            ),
    ) {
        // Top call type pill
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(Capsule())
                .background(Color.White.copy(alpha = 0.08f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), Capsule())
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (call.isGroup) "Cuộc gọi nhóm" else if (call.video) "Cuộc gọi video Zalo" else "Cuộc gọi thoại Zalo",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.88f),
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Center caller avatar with radial glow + name + live timer
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = if (dp.isWatch) 36.dp else 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val avatarSize = if (dp.isWatch) 60.dp else 112.dp
            val ringSize = if (dp.isWatch) 78.dp else 144.dp
            Box(
                modifier = Modifier
                    .size(ringSize)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                colors.accent.copy(alpha = 0.34f),
                                colors.accent.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                        ),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(avatarSize + 6.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ZaluxAvatar(
                        name = call.peerName,
                        avatarUrl = call.peerAvatar,
                        size = avatarSize,
                    )
                }
            }

            Spacer(Modifier.height(if (dp.isWatch) 10.dp else 20.dp))
            Text(
                text = call.peerName,
                style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = buildString {
                    append(statusText)
                    if (call.peerMuted) append(" • Đối phương tắt mic")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
            )
        }

        // Bottom circular action buttons (bigger and closer to caller name for incoming calls)
        if (call.incoming && (call.status.equals("incoming", true) || call.status.equals("ringing", true))) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = if (dp.isWatch) 24.dp else 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            if (!dp.isWatch && onDeclineWithReply != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Đang bận", "Gọi lại sau", "Nhắn tin nhé").forEach { reply ->
                        Box(
                            modifier = Modifier
                                .clip(Capsule())
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { onDeclineWithReply(reply) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(reply, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (dp.isWatch) 10.dp else 40.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallCircleAction(
                    icon = Icons.Rounded.CallEnd,
                    label = if (dp.isWatch) null else "Từ chối",
                    bgColor = colors.danger,
                    size = if (dp.isWatch) 54.dp else 72.dp,
                    onClick = onDecline,
                )
                CallCircleAction(
                    icon = if (call.video) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    label = if (dp.isWatch) null else "Nghe máy",
                    bgColor = colors.onlineGreen,
                    size = if (dp.isWatch) 54.dp else 72.dp,
                    onClick = {
                        val missing = buildList {
                            if (!hasAudioPerm) add(Manifest.permission.RECORD_AUDIO)
                            if (call.video && !hasCamPerm) add(Manifest.permission.CAMERA)
                        }
                        if (missing.isNotEmpty()) {
                            permLauncher.launch(missing.toTypedArray())
                        }
                        onAccept()
                    },
                )
            }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CallCircleAction(
                        icon = if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (dp.isWatch) null else if (call.muted) "Bật mic" else "Tắt mic",
                        bgColor = if (call.muted) colors.accent else Color.White.copy(alpha = 0.14f),
                        size = if (dp.isWatch) 42.dp else 54.dp,
                        onClick = onToggleMute,
                    )
                    CallCircleAction(
                        icon = if (call.camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        label = if (dp.isWatch) null else "Camera",
                        bgColor = if (call.camOn) colors.accent else Color.White.copy(alpha = 0.14f),
                        size = if (dp.isWatch) 42.dp else 54.dp,
                        onClick = {
                            if (!hasCamPerm) {
                                permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                            } else {
                                onToggleCamera()
                            }
                        },
                    )
                    if (!dp.isWatch && call.camOn) {
                        CallCircleAction(
                            icon = Icons.Rounded.FlipCameraAndroid,
                            label = "Đảo cam",
                            bgColor = Color.White.copy(alpha = 0.14f),
                            size = 54.dp,
                            onClick = onSwitchCamera,
                        )
                    }
                    CallCircleAction(
                        icon = if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        label = if (dp.isWatch) null else if (call.speakerOff) "Loa trong" else "Loa ngoài",
                        bgColor = if (!call.speakerOff) colors.accent else Color.White.copy(alpha = 0.14f),
                        size = if (dp.isWatch) 42.dp else 54.dp,
                        onClick = onToggleSpeaker,
                    )
                    if (dp.isWatch) {
                        CallCircleAction(
                            icon = Icons.Rounded.CallEnd,
                            label = null,
                            bgColor = colors.danger,
                            size = 44.dp,
                            onClick = onHangup,
                        )
                    }
                }
                if (!dp.isWatch) {
                    Spacer(Modifier.height(22.dp))
                    CallCircleAction(
                        icon = Icons.Rounded.CallEnd,
                        label = "Kết thúc",
                        bgColor = colors.danger,
                        size = 64.dp,
                        onClick = onHangup,
                    )
                }
            }
        }
    }
}

@Composable
private fun CallCircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String?,
    bgColor: Color,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bgColor)
                .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(size * 0.44f),
            )
        }
        if (label != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
