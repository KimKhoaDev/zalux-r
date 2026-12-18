package io.zalux.android.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.QrState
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
fun LoginScreen(
    qr: QrState,
    dp: DisplayProfile,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onRefreshQr: () -> Unit,
) {
    val colors = LocalZaluxColors.current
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
                verticalArrangement = Arrangement.spacedBy(if (dp.isWatch) 10.dp else 14.dp),
            ) {
                Text(
                    text = "Đăng nhập Zalux",
                    style = if (dp.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = qr.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (qr.error != null) colors.danger else colors.textSecondary,
                    textAlign = TextAlign.Center,
                )

                val qrSize = if (dp.isWatch) 142.dp else 218.dp
                Box(
                    modifier = Modifier
                        .size(qrSize)
                        .clip(RoundedRectangle(20.dp))
                        .background(Color.White)
                        .padding(if (dp.isWatch) 8.dp else 12.dp),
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
                            modifier = Modifier.size(30.dp),
                            color = colors.accent,
                        )
                    }
                }

                LiquidButton(
                    onClick = onRefreshQr,
                    backdrop = backdrop,
                    tint = colors.accent,
                    glassEnabled = glassEnabled,
                    isDarkTheme = colors.isDark,
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (qr.error != null) "Lấy mã QR mới" else "Làm mới mã QR",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
