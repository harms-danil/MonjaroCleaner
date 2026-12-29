package app.mcleaner.ui.about

import app.mcleaner.ui.common.QR_PIXELS
import app.mcleaner.ui.common.qrPixels
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class TipQrTest {
    private val pixels = qrPixels(TIP_URL)

    @Test
    fun `a phone reads exactly the tip link from the code`() {
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(QR_PIXELS, QR_PIXELS, pixels)))
        assertEquals("https://pay.cloudtips.ru/p/611907cd", QRCodeReader().decode(image).text)
    }

    @Test
    fun `the code is black on white with a white margin, whatever the app theme`() {
        assertEquals(setOf(BLACK, WHITE), pixels.toSet())
        val last = QR_PIXELS - 1
        val edge = (0..last).flatMap { listOf(pixels[it], pixels[last * QR_PIXELS + it], pixels[it * QR_PIXELS], pixels[it * QR_PIXELS + last]) }
        assertEquals(setOf(WHITE), edge.toSet())
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
