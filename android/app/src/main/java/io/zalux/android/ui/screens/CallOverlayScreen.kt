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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

    val isRinging = call.status.equals("incoming", true) || call.status.equals("ringing", true)
    val isConnected = call.connectedAtMs > 0L || call.status.equals("connected", true)
    val statusText = when {
        call.connectedAtMs > 0L -> formatDurationSec(elapsedSecs)
        call.status.equals("incoming", true) -> "Đang gọi đến..."
        call.status.equals("ringing", true) && call.incoming -> "Đang gọi đến..."
        call.status.equals("ringing", true) -> "Đang đổ chuông..."
        call.status.equals("connected", true) -> "Đã kết nối"
        else -> call.status
    }

    val toggleScreenShare: () -> Unit = {
        if (isScreenSharing) {
            CallMediaEngine.stopScreenShare(context)
            isScreenSharing = false
        } else {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mgr != null) screenShareLauncher.launch(mgr.createScreenCaptureIntent())
        }
    }

    val handleToggleCam: () -> Unit = {
        if (!hasCamPerm) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        } else {
            onToggleCamera()
        }
    }

    val isVideoUi = isMediaActive && (call.video || call.peerCamOn || call.camOn || isScreenSharing)

    // ──────────────────────────────────────────────────────────────────────────
    // 1. VIDEO & SCREEN-SHARE CALL SCREEN
    // ──────────────────────────────────────────────────────────────────────────
    if (isVideoUi) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050811)),
        ) {
            // Full-screen remote video surface
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) { remoteSurface = holder.surface }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) { remoteSurface = holder.surface }
                            override fun surfaceDestroyed(holder: SurfaceHolder) { remoteSurface = null }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Fallback center avatar while waiting for peer's video frame
            if (!call.peerCamOn && !isConnected) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PulsingAvatarHalo(
                        name = call.peerName,
                        avatarUrl = call.peerAvatar,
                        accent = colors.accent,
                        avatarSize = if (dp.isWatch) 58.dp else 94.dp,
                        animate = true,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = call.peerName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = statusText,
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            // Top & bottom scrims for crisp readability over bright video
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (dp.isWatch) 72.dp else 132.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (dp.isWatch) 84.dp else 160.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    ),
            )

            // Top floating call header pill
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = dp.roundTopPad + if (dp.isWatch) 8.dp else 12.dp, start = dp.horizontalPad, end = if (call.camOn) (if (dp.isWatch) 72.dp else 128.dp) else dp.horizontalPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FloatingGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = Capsule(),
                    tintColor = Color(0x990B1220),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (dp.isWatch) 10.dp else 12.dp, vertical = if (dp.isWatch) 6.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isConnected) colors.onlineGreen else colors.accent),
                        )
                        Column {
                            Text(
                                text = call.peerName,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (dp.isWatch) 12.sp else 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append(statusText)
                                    if (isScreenSharing) append(" • Đang chia sẻ màn hình")
                                    else if (call.peerMuted) append(" • Đã tắt mic")
                                },
                                color = Color.White.copy(alpha = 0.76f),
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Local camera PiP preview
            if (call.camOn) {
                val pipW = if (dp.isWatch) 56.dp else 104.dp
                val pipH = if (dp.isWatch) 74.dp else 144.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = dp.roundTopPad + if (dp.isWatch) 8.dp else 12.dp, end = dp.horizontalPad)
                        .size(pipW, pipH)
                        .clip(RoundedRectangle(if (dp.isWatch) 14.dp else 20.dp))
                        .background(Color(0xFF101827))
                        .border(1.25.dp, Color.White.copy(alpha = 0.38f), RoundedRectangle(if (dp.isWatch) 14.dp else 20.dp)),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                setZOrderMediaOverlay(true)
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) { localPreviewSurface = holder.surface }
                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) { localPreviewSurface = holder.surface }
                                    override fun surfaceDestroyed(holder: SurfaceHolder) { localPreviewSurface = null }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!dp.isWatch) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable(onClick = onSwitchCamera),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.FlipCameraAndroid,
                                contentDescription = "Đảo camera",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Bottom floating Liquid Glass control dock
            FloatingGlassSurface(
                backdrop = backdrop,
                glassEnabled = glassEnabled,
                shape = Capsule(),
                tintColor = Color(0xB30F172A),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = dp.horizontalPad,
                        end = dp.horizontalPad,
                        bottom = dp.roundBottomPad + if (dp.isWatch) 10.dp else 20.dp,
                    ),
            ) {
                val btnSize = if (dp.isWatch) 40.dp else 50.dp
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (dp.isWatch) 10.dp else 14.dp,
                        vertical = if (dp.isWatch) 8.dp else 10.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (dp.isWatch) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CallDockIcon(
                        icon = if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        desc = "Micro",
                        active = call.muted,
                        activeColor = Color.White,
                        activeIconTint = Color(0xFF0F172A),
                        size = btnSize,
                        onClick = onToggleMute,
                    )
                    CallDockIcon(
                        icon = if (call.camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        desc = "Camera",
                        active = call.camOn,
                        activeColor = colors.accent,
                        size = btnSize,
                        onClick = handleToggleCam,
                    )
                    if (!dp.isWatch && showScreenShare) {
                        CallDockIcon(
                            icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                            desc = if (isScreenSharing) "Dừng chia sẻ" else "Chia sẻ màn hình",
                            active = isScreenSharing,
                            activeColor = colors.accent,
                            size = btnSize,
                            onClick = toggleScreenShare,
                        )
                    }
                    if (!dp.isWatch) {
                        CallDockIcon(
                            icon = if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            desc = "Loa ngoài",
                            active = !call.speakerOff,
                            activeColor = colors.accent,
                            size = btnSize,
                            onClick = onToggleSpeaker,
                        )
                    }
                    CallDockIcon(
                        icon = Icons.Rounded.CallEnd,
                        desc = "Kết thúc",
                        active = true,
                        activeColor = colors.danger,
                        size = if (dp.isWatch) 42.dp else 52.dp,
                        onClick = onHangup,
                    )
                }
            }
        }
        return
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 2. AUDIO & INCOMING CALL SCREEN (Phone & Smartwatch)
    // ──────────────────────────────────────────────────────────────────────────
    val isIncomingRinging = call.incoming && isRinging
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060B16),
                        colors.accent.copy(alpha = 0.22f).blendOver(Color(0xFF0B1426)),
                        Color(0xFF070D19),
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + if (dp.isWatch) 10.dp else 18.dp,
                bottom = dp.roundBottomPad + if (dp.isWatch) 14.dp else 26.dp,
            ),
    ) {
        // Top call type pill
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(Capsule())
                .background(Color.White.copy(alpha = 0.08f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), Capsule())
                .padding(horizontal = if (dp.isWatch) 10.dp else 14.dp, vertical = if (dp.isWatch) 4.dp else 6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (call.video) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = if (isIncomingRinging) colors.onlineGreen else colors.accent,
                    modifier = Modifier.size(if (dp.isWatch) 12.dp else 14.dp),
                )
                Text(
                    text = when {
                        call.isGroup -> "Cuộc gọi nhóm"
                        call.video -> if (dp.isWatch) "Video" else "Cuộc gọi video"
                        else -> if (dp.isWatch) "Thoại" else "Cuộc gọi thoại"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = if (dp.isWatch) 10.sp else 12.sp,
                    color = Color.White.copy(alpha = 0.9f),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Center caller avatar + pulsing halo + name + status/timer
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = if (dp.isWatch) 42.dp else if (isIncomingRinging) 110.dp else 132.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PulsingAvatarHalo(
                name = call.peerName,
                avatarUrl = call.peerAvatar,
                accent = if (isIncomingRinging) colors.onlineGreen else colors.accent,
                avatarSize = if (dp.isWatch) 64.dp else 116.dp,
                animate = isRinging,
            )

            Spacer(Modifier.height(if (dp.isWatch) 8.dp else 20.dp))
            Text(
                text = call.peerName,
                style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(Capsule())
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = buildString {
                        append(statusText)
                        if (call.peerMuted) append(" • Đối phương tắt mic")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isConnected) colors.onlineGreen else Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Bottom controls
        if (isIncomingRinging) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = if (dp.isWatch) 12.dp else 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 10.dp else 22.dp),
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
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.18f), Capsule())
                                    .clickable { onDeclineWithReply(reply) }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = reply,
                                    color = Color.White.copy(alpha = 0.94f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (dp.isWatch) 14.dp else 44.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CallCircleAction(
                        icon = Icons.Rounded.CallEnd,
                        label = if (dp.isWatch) null else "Từ chối",
                        bgColor = colors.danger,
                        size = if (dp.isWatch) 56.dp else 72.dp,
                        onClick = onDecline,
                    )
                    CallCircleAction(
                        icon = if (call.video) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        label = if (dp.isWatch) null else "Trả lời",
                        bgColor = colors.onlineGreen,
                        size = if (dp.isWatch) 56.dp else 72.dp,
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
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 10.dp else 22.dp),
            ) {
                // Frosted pill grouping secondary audio controls
                FloatingGlassSurface(
                    backdrop = backdrop,
                    glassEnabled = glassEnabled,
                    shape = RoundedRectangle(if (dp.isWatch) 28.dp else 30.dp),
                    tintColor = Color(0x88111B30),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (dp.isWatch) 10.dp else 18.dp,
                            vertical = if (dp.isWatch) 8.dp else 14.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(if (dp.isWatch) 10.dp else 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CallCircleAction(
                            icon = if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = if (dp.isWatch) null else if (call.muted) "Bật mic" else "Tắt mic",
                            bgColor = if (call.muted) Color.White else Color.White.copy(alpha = 0.14f),
                            iconTint = if (call.muted) Color(0xFF0F172A) else Color.White,
                            size = if (dp.isWatch) 42.dp else 54.dp,
                            onClick = onToggleMute,
                        )
                        CallCircleAction(
                            icon = if (call.camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = if (dp.isWatch) null else "Camera",
                            bgColor = if (call.camOn) colors.accent else Color.White.copy(alpha = 0.14f),
                            size = if (dp.isWatch) 42.dp else 54.dp,
                            onClick = handleToggleCam,
                        )
                        if (!dp.isWatch && showScreenShare && isMediaActive) {
                            CallCircleAction(
                                icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                                label = if (isScreenSharing) "Dừng" else "Chia sẻ",
                                bgColor = if (isScreenSharing) colors.accent else Color.White.copy(alpha = 0.14f),
                                size = 54.dp,
                                onClick = toggleScreenShare,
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
                }

                if (!dp.isWatch) {
                    CallCircleAction(
                        icon = Icons.Rounded.CallEnd,
                        label = "Kết thúc",
                        bgColor = colors.danger,
                        size = 66.dp,
                        onClick = onHangup,
                    )
                }
            }
        }
    }
}

@Composable
private fun PulsingAvatarHalo(
    name: String,
    avatarUrl: String,
    accent: Color,
    avatarSize: Dp,
    animate: Boolean,
) {
    val pulse = if (animate) {
        val transition = rememberInfiniteTransition(label = "callPulse")
        val s by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulseScale",
        )
        s
    } else {
        1f
    }

    Box(
        modifier = Modifier.size(avatarSize * 1.48f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize * 1.32f)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = if (animate) 0.40f else 0.26f),
                            accent.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .size(avatarSize + 8.dp)
                .clip(CircleShape)
                .border(1.5.dp, Color.White.copy(alpha = 0.26f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ZaluxAvatar(
                name = name,
                avatarUrl = avatarUrl,
                size = avatarSize,
            )
        }
    }
}

@Composable
private fun CallDockIcon(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    activeColor: Color,
    activeIconTint: Color = Color.White,
    size: Dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) activeColor else Color.White.copy(alpha = 0.15f))
            .border(0.75.dp, Color.White.copy(alpha = if (active) 0.22f else 0.12f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) activeIconTint else Color.White,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

@Composable
private fun CallCircleAction(
    icon: ImageVector,
    label: String?,
    bgColor: Color,
    size: Dp,
    iconTint: Color = Color.White,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bgColor)
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(size * 0.44f),
            )
        }
        if (label != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun Color.blendOver(background: Color): Color {
    val a = this.alpha
    return Color(
        red = this.red * a + background.red * (1f - a),
        green = this.green * a + background.green * (1f - a),
        blue = this.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}
