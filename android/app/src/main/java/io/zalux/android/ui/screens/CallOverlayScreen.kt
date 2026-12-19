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

    LaunchedEffect(isMediaActive, call.camOn, hasCamPerm, localPreviewSurface, call.frontCamera) {
        if (isMediaActive && call.camOn && hasCamPerm) {
            CallMediaEngine.startCamera(context, localPreviewSurface, call.frontCamera, lowBandwidth = false)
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
    val isIncomingRinging = call.incoming && isRinging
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

    // Unified compact sizes — identical on phones and smartwatches
    val topBtnSize = 36.dp
    val bottomBtnSize = 44.dp
    val endBtnSize = 50.dp
    val topPad = dp.roundTopPad + 10.dp
    val bottomPad = dp.roundBottomPad + 16.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = if (isVideoUi) {
                        listOf(Color(0xFF050811), Color(0xFF070B16), Color(0xFF050811))
                    } else {
                        listOf(
                            Color(0xFF060B16),
                            colors.accent.copy(alpha = 0.20f).blendOver(Color(0xFF0B1426)),
                            Color(0xFF070D19),
                        )
                    },
                ),
            ),
    ) {
        // 1. Background layer (remote video surface OR audio ambient center avatar)
        if (isVideoUi) {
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
            // Subtle readability scrims
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.60f), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.66f)))),
            )
            if (!call.peerCamOn && !isConnected) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PulsingAvatarHalo(
                        name = call.peerName,
                        avatarUrl = call.peerAvatar,
                        accent = colors.accent,
                        avatarSize = 68.dp,
                        animate = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = call.peerName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = dp.horizontalPad)
                    .padding(bottom = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PulsingAvatarHalo(
                    name = call.peerName,
                    avatarUrl = call.peerAvatar,
                    accent = if (isIncomingRinging) colors.onlineGreen else colors.accent,
                    avatarSize = 74.dp,
                    animate = isRinging,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = call.peerName,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        append(statusText)
                        if (isScreenSharing) append(" • Chia sẻ MH")
                        else if (call.peerMuted) append(" • Tắt mic")
                    },
                    color = if (isConnected) colors.onlineGreen else Color.White.copy(alpha = 0.76f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 2. Top Floating Bar: compact info pill (left) + floating action buttons (right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = topPad, start = dp.horizontalPad, end = dp.horizontalPad),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(Capsule())
                    .background(Color(0x990C1424))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), Capsule())
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) colors.onlineGreen else colors.accent),
                )
                Text(
                    text = if (isVideoUi) call.peerName else (if (call.isGroup) "Nhóm" else if (call.video) "Video" else "Thoại"),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isVideoUi) {
                    Text(
                        text = "• $statusText",
                        color = Color.White.copy(alpha = 0.74f),
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                }
            }

            // Floating utility buttons on TOP (no container wrapper)
            if (isMediaActive) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showScreenShare) {
                        FloatingCallIcon(
                            icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                            desc = "Chia sẻ màn hình",
                            active = isScreenSharing,
                            activeColor = colors.accent,
                            size = topBtnSize,
                            onClick = toggleScreenShare,
                        )
                    }
                    if (call.camOn) {
                        FloatingCallIcon(
                            icon = Icons.Rounded.FlipCameraAndroid,
                            desc = "Đảo camera",
                            active = false,
                            activeColor = colors.accent,
                            size = topBtnSize,
                            onClick = onSwitchCamera,
                        )
                    }
                    FloatingCallIcon(
                        icon = if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        desc = "Loa ngoài",
                        active = !call.speakerOff,
                        activeColor = colors.accent,
                        size = topBtnSize,
                        onClick = onToggleSpeaker,
                    )
                }
            }
        }

        // 3. Compact local camera PiP (when camera on)
        if (isVideoUi && call.camOn) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = topPad + topBtnSize + 10.dp, end = dp.horizontalPad)
                    .size(74.dp, 102.dp)
                    .clip(RoundedRectangle(14.dp))
                    .background(Color(0xFF101827))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedRectangle(14.dp)),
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
            }
        }

        // 4. Bottom Floating Buttons (NO wrapping dock/bar — every button floats directly)
        if (isIncomingRinging) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = dp.horizontalPad, end = dp.horizontalPad, bottom = bottomPad),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (onDeclineWithReply != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf("Đang bận", "Gọi lại sau", "Nhắn tin").forEach { reply ->
                            Box(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.20f), Capsule())
                                    .clickable { onDeclineWithReply(reply) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(reply, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FloatingCallIcon(
                        icon = Icons.Rounded.CallEnd,
                        desc = "Từ chối",
                        active = true,
                        activeColor = colors.danger,
                        size = 56.dp,
                        onClick = onDecline,
                    )
                    FloatingCallIcon(
                        icon = if (call.video) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        desc = "Trả lời",
                        active = true,
                        activeColor = colors.onlineGreen,
                        size = 56.dp,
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
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = bottomPad),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FloatingCallIcon(
                    icon = if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    desc = "Micro",
                    active = call.muted,
                    activeColor = Color.White,
                    activeIconTint = Color(0xFF0F172A),
                    size = bottomBtnSize,
                    onClick = onToggleMute,
                )
                FloatingCallIcon(
                    icon = if (call.camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    desc = "Camera",
                    active = call.camOn,
                    activeColor = colors.accent,
                    size = bottomBtnSize,
                    onClick = handleToggleCam,
                )
                FloatingCallIcon(
                    icon = Icons.Rounded.CallEnd,
                    desc = "Kết thúc",
                    active = true,
                    activeColor = colors.danger,
                    size = endBtnSize,
                    onClick = onHangup,
                )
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
            targetValue = 1.16f,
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
        modifier = Modifier.size(avatarSize * 1.44f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize * 1.28f)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = if (animate) 0.38f else 0.24f),
                            accent.copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .size(avatarSize + 6.dp)
                .clip(CircleShape)
                .border(1.25.dp, Color.White.copy(alpha = 0.26f), CircleShape),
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
private fun FloatingCallIcon(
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
            .background(if (active) activeColor else Color(0xA6141F35))
            .border(0.75.dp, Color.White.copy(alpha = if (active) 0.24f else 0.16f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) activeIconTint else Color.White,
            modifier = Modifier.size(size * 0.46f),
        )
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
