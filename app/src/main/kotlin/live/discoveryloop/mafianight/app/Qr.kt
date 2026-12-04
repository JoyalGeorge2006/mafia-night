package live.discoveryloop.mafianight.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** QR payload: mafia://HOST:PORT/ROOMCODE */
fun joinPayload(hostInfo: String, room: String) = "mafia://$hostInfo/$room"

/** Returns host and port, or null if the text is not one of our codes. */
fun parseJoinPayload(text: String): Pair<String, Int>? {
    if (!text.startsWith("mafia://")) return null
    val hp = text.removePrefix("mafia://").substringBefore('/')
    val host = hp.substringBefore(':')
    val port = hp.substringAfter(':', "47321").toIntOrNull() ?: return null
    return if (host.isBlank()) null else host to port
}

fun qrBitmap(text: String, px: Int = 512): ImageBitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, px, px)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    for (x in 0 until px) for (y in 0 until px) bmp.setPixel(x, y, if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    return bmp.asImageBitmap()
}
