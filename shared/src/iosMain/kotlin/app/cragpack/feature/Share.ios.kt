package app.cragpack.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage

@Composable
actual fun rememberShareText(): (text: String) -> Unit = remember { { text -> shareSheet(text) } }

@Composable
actual fun rememberShareImage(): (png: ByteArray) -> Unit = remember { { png -> shareSheet(UIImage(data = png.toNSData())) } }

// ponytail: iPhone only; an iPad would need the sheet anchored to the Share button.
private fun shareSheet(item: Any) {
    UIApplication.sharedApplication.keyWindow?.rootViewController
        ?.presentViewController(UIActivityViewController(listOf(item), null), animated = true, completion = null)
}

actual fun ImageBitmap.toPng(): ByteArray =
    Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
