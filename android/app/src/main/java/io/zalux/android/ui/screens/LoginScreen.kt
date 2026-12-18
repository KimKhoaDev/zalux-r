package io.zalux.android.ui.screens

import android.app.Activity
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.QrState
import io.zalux.android.ui.glass.FastCard
import io.zalux.android.ui.glass.FloatingGlassSurface
import io.zalux.android.ui.glass.LiquidButton
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

@Composable
fun BootingScreen(
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    error: String?,
) {
    val colors = LocalZaluxColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(dp.horizontalPad),
        contentAlignment = Alignment.Center,
    ) {
        FloatingGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(28.dp),
        ) {
            Column(
                modifier = Modifier.padding(if (dp.isWatch) 20.dp else 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (error == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = colors.accent,
                        strokeWidth = 3.dp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Zalux",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Đang khôi phục phiên Zalo...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = "Lỗi khởi động",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.danger,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun VaultUnlockScreen(
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    busy: Boolean,
    error: String?,
    onUnlock: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val colors = LocalZaluxColors.current
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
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
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(if (dp.isWatch) 16.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (dp.isWatch) 42.dp else 54.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.LockOpen,
                        null,
                        tint = colors.accent,
                        modifier = Modifier.size(if (dp.isWatch) 22.dp else 28.dp),
                    )
                }
                Text(
                    text = "Khôi phục Vault Zalux",
                    style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Phát hiện bản sao lưu mã hoá tại Documents/Zalux/zalux_vault.enc. Nhập mật khẩu Vault để khôi phục dữ liệu cũ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(16.dp))
                        .background(colors.bgBottom.copy(alpha = 0.45f))
                        .border(0.75.dp, colors.glassBorder, RoundedRectangle(16.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (password.isEmpty()) {
                            Text("Mật khẩu hoặc mã PIN Vault...", color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                        BasicTextField(
                            value = password,
                            onValueChange = { password = it },
                            singleLine = true,
                            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                            cursorBrush = SolidColor(colors.accent),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IconButton(onClick = { visible = !visible }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = colors.danger,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }

                LiquidButton(
                    onClick = { if (!busy) onUnlock(password) },
                    backdrop = backdrop,
                    tint = colors.accent,
                    glassEnabled = glassEnabled,
                    isDarkTheme = colors.isDark,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    }
                    Text("Mở khoá & Khôi phục", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                Text(
                    text = "Bỏ qua → Đăng nhập tài khoản mới bằng QR",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .clip(Capsule())
                        .clickable(enabled = !busy, onClick = onSkip)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun LoginScreen(
    qr: QrState,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onRefreshQr: () -> Unit,
    onSaveQr: (String) -> Unit,
) {
    val colors = LocalZaluxColors.current
    val context = LocalContext.current

    // Boost screen brightness temporarily while scanning QR for instant recognition
    DisposableEffect(context) {
        val activity = context as? Activity
        val window = activity?.window
        val lp = window?.attributes
        val prevBrightness = lp?.screenBrightness ?: -1f
        if (window != null && lp != null && lp.screenBrightness < 0.85f) {
            lp.screenBrightness = 0.88f
            window.attributes = lp
        }
        onDispose {
            if (window != null && lp != null) {
                lp.screenBrightness = prevBrightness
                window.attributes = lp
            }
        }
    }

    val qrBitmap = remember(qr.qrBase64) {
        if (qr.qrBase64.isBlank()) null
        else runCatching {
            val raw = Base64.decode(qr.qrBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
        }.getOrNull()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + 12.dp,
                bottom = dp.roundBottomPad + 16.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        FloatingGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(30.dp),
            blurRadius = 16.dp,
            modifier = Modifier
                .widthIn(max = 410.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(if (dp.isWatch) 14.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 8.dp else 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (dp.isWatch) 28.dp else 36.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0068FF), Color(0xFF33B5FF))
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(if (dp.isWatch) 16.dp else 20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (dp.isWatch) "Zalux QR" else "Đăng nhập Zalux",
                        style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Status badge pill
                val isScanned = qr.scannedName.isNotBlank()
                val statusTint = when {
                    qr.error != null -> colors.danger
                    isScanned -> colors.onlineGreen
                    else -> colors.accent
                }
                Box(
                    modifier = Modifier
                        .clip(Capsule())
                        .background(statusTint.copy(alpha = 0.14f))
                        .border(0.6.dp, statusTint.copy(alpha = 0.32f), Capsule())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = qr.statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (qr.error != null || isScanned) statusTint else colors.textPrimary,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium,
                    )
                }

                // Crisp high-contrast QR Code frame (pure white quiet zone)
                val qrSize = if (dp.isWatch) 144.dp else 238.dp
                Box(
                    modifier = Modifier
                        .size(qrSize)
                        .clip(RoundedRectangle(22.dp))
                        .background(Color.White)
                        .border(1.5.dp, Color.White, RoundedRectangle(22.dp))
                        .padding(if (dp.isWatch) 9.dp else 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Mã QR Zalo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    } else if (qr.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = Color(0xFF0068FF),
                        )
                    }
                }

                if (!dp.isWatch) {
                    FastCard(
                        shape = RoundedRectangle(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Cách đăng nhập nhanh:",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "1. Mở Zalo trên điện thoại → chọn biểu tượng Quét QR ở góc trên",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                            )
                            Text(
                                "2. Đưa camera vào mã trên hoặc lưu ảnh QR để quét từ thư viện",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiquidButton(
                        onClick = onRefreshQr,
                        backdrop = backdrop,
                        tint = colors.accent,
                        glassEnabled = glassEnabled,
                        isDarkTheme = colors.isDark,
                        height = if (dp.isWatch) 36.dp else 44.dp,
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = if (dp.isWatch) "Đổi mã" else if (qr.error != null) "Lấy mã mới" else "Làm mới mã",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    if (!dp.isWatch && qr.qrBase64.isNotBlank()) {
                        FastCard(
                            shape = Capsule(),
                            onClick = { onSaveQr(qr.qrBase64) },
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Download, null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lưu QR", color = colors.textPrimary, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}
