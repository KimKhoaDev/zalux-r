package io.zalux.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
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
import io.zalux.android.ui.glass.LiquidGlassPillButton
import io.zalux.android.ui.glass.LiquidGlassSurface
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + 16.dp,
                bottom = dp.roundBottomPad + 20.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(28f.dp),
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

                if (call.incoming) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LiquidGlassPillButton(
                            onClick = onAccept,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = colors.onlineGreen,
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Nghe", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        LiquidGlassPillButton(
                            onClick = onDecline,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = colors.danger,
                        ) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Từ chối", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassPillButton(
                            onClick = onToggleMute,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = if (call.muted) colors.accent else colors.accentSoft,
                        ) {
                            Icon(
                                imageVector = if (call.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (call.muted) Color.White else colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        LiquidGlassPillButton(
                            onClick = onToggleSpeaker,
                            backdrop = backdrop,
                            glassEnabled = glassEnabled,
                            tint = if (call.speakerOff) colors.accent else colors.accentSoft,
                        ) {
                            Icon(
                                imageVector = if (call.speakerOff) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = if (call.speakerOff) Color.White else colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LiquidGlassPillButton(
                        onClick = onHangup,
                        backdrop = backdrop,
                        glassEnabled = glassEnabled,
                        tint = colors.danger,
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kết thúc", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
