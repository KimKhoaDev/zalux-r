package io.zalux.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.CallOverlay
import io.zalux.android.ui.glass.FloatingGlassSurface
import io.zalux.android.ui.glass.LiquidButton
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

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
) {
    val colors = LocalZaluxColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + 16.dp,
                bottom = dp.roundBottomPad + 20.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        FloatingGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(28.dp),
        ) {
            Column(
                modifier = Modifier.padding(if (dp.isWatch) 18.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (call.isGroup) "Cuộc gọi nhóm" else if (call.video) "Cuộc gọi video" else "Cuộc gọi thoại",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                )
                Spacer(Modifier.height(10.dp))
                ZaluxAvatar(
                    name = call.peerName,
                    avatarUrl = "",
                    size = if (dp.isWatch) 52.dp else 72.dp,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = call.peerName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = call.status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(if (dp.isWatch) 16.dp else 24.dp))

                if (call.incoming && call.status.lowercase() == "ringing") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LiquidButton(
                            onClick = onDecline,
                            backdrop = backdrop,
                            tint = colors.danger,
                            glassEnabled = glassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Icon(Icons.Rounded.CallEnd, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            if (!dp.isWatch) Text("Từ chối", color = Color.White)
                        }
                        LiquidButton(
                            onClick = onAccept,
                            backdrop = backdrop,
                            tint = colors.onlineGreen,
                            glassEnabled = glassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Icon(Icons.Rounded.Call, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            if (!dp.isWatch) Text("Nghe máy", color = Color.White)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidButton(
                            onClick = onToggleMute,
                            backdrop = backdrop,
                            tint = if (call.muted) colors.accent else Color.Unspecified,
                            glassEnabled = glassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Icon(
                                if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                null,
                                tint = if (call.muted) Color.White else colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        LiquidButton(
                            onClick = onToggleSpeaker,
                            backdrop = backdrop,
                            tint = if (!call.speakerOff) colors.accent else Color.Unspecified,
                            glassEnabled = glassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Icon(
                                if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                null,
                                tint = if (!call.speakerOff) Color.White else colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        LiquidButton(
                            onClick = onHangup,
                            backdrop = backdrop,
                            tint = colors.danger,
                            glassEnabled = glassEnabled,
                            isDarkTheme = colors.isDark,
                        ) {
                            Icon(Icons.Rounded.CallEnd, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
