package cn.hkwl1.schoolassistant.util

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.util.HashMap

/**
 * 课表离线交换：JSON -> Base64 -> "CP1:xxxx" -> 二维码。
 * 全程不联网，不经过任何服务器。
 */
object Qr {

    private const val PREFIX = "CP1:"

    fun pack(json: String): String =
        PREFIX + Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    fun unpack(text: String): String? {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) return null
        return runCatching {
            String(Base64.decode(t.substring(PREFIX.length), Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()
    }

    fun bitmap(text: String, sizePx: Int = 720): Bitmap {
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        hints[EncodeHintType.MARGIN] = 1
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }
}
