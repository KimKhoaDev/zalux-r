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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import io.zalux.android.model.QrState
import io.zalux.android.ui.glass.LiquidGlassPillButton
import io.zalux.android.ui.glass.LiquidGlassSurface
import io.zalux.android.ui.theme.DisplayProfile
import io.zalux.android.ui.theme.LocalZaluxColors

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
        if (qr.qrBase64.isBlank()) {
            null
        } else {
            runCatching {
                val bytes = Base64.decode(qr.qrBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val qrSide = if (dp.isWatch) {
        (dp.widthDp * 0.56f).dp.coerceIn(112.dp, 180.dp)
    } else {
        (dp.widthDp * 0.58f).dp.coerceIn(190.dp, 250.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dp.horizontalPad,
                end = dp.horizontalPad,
                top = dp.roundTopPad + if (dp.isWatch) 8.dp else 28.dp,
                bottom = dp.roundBottomPad + 18.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Zalux",
            style = MaterialTheme.typography.headlineSmall,
            color = colors.accent,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = qr.statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(if (dp.isWatch) 10.dp else 20.dp))

        LiquidGlassSurface(
            backdrop = backdrop,
            glassEnabled = glassEnabled,
            shape = RoundedRectangle(26f.dp),
            modifier = Modifier.padding(4.dp),
        ) {
            Box(
                modifier = Modifier.padding(if (dp.isWatch) 10.dp else 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(if (dp.isWatch) 6.dp else 10.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Mã QR đăng nhập Zalo",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(qrSide),
                        )
                    }
                } else if (qr.loading) {
                    Box(
                        modifier = Modifier.size(qrSide),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(qrSide)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Chưa có mã QR",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (!qr.error.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = qr.error,
                style = MaterialTheme.typography.labelMedium,
                color = colors.danger,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(if (dp.isWatch) 10.dp else 18.dp))
        LiquidGlassPillButton(
            onClick = onRefreshQr,
            backdrop = backdrop,
            glassEnabled = glassEnabled,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = "Lấy mã QR mới",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
