package app.mcleaner.ui.common

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** [text] as a QR code, drawn on the device. Black on white with a white margin in any theme, or a phone may not read it. */
@Composable
fun QrCode(text: String, size: Dp, contentDescription: String) {
    val qr = remember(text) { Bitmap.createBitmap(qrPixels(text), QR_PIXELS, QR_PIXELS, Bitmap.Config.RGB_565).asImageBitmap() }
    Image(
        qr,
        contentDescription = contentDescription,
        modifier = Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(androidx.compose.ui.graphics.Color.White),
    )
}

/** Side of the generated square image. */
internal const val QR_PIXELS = 512

internal fun qrPixels(text: String): IntArray {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, QR_PIXELS, QR_PIXELS)
    return IntArray(QR_PIXELS * QR_PIXELS) { i -> if (m[i % QR_PIXELS, i / QR_PIXELS]) Color.BLACK else Color.WHITE }
}
