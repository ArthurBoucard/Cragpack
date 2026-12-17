package app.cragpack.feature

import platform.Foundation.writeToFile
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage

@Composable
actual fun rememberShareText(): (text: String) -> Unit = remember { { text -> shareSheet(text) } }

@Composable
actual fun rememberShareImage(): suspend (png: ByteArray) -> Unit = remember { { png -> shareSheet(UIImage(data = png.toNSData())) } }

@Composable
actual fun rememberShareFile(): suspend (name: String, mime: String, bytes: ByteArray) -> Unit = remember {
    { name, _, bytes ->
        // A file URL, so the share sheet offers Save to Files and keeps the name.
        val path = NSTemporaryDirectory() + name
        bytes.toNSData().writeToFile(path, atomically = true)
        shareSheet(NSURL.fileURLWithPath(path))
    }
}

/** iOS asks for add-only Photos access the first time (NSPhotoLibraryAddUsageDescription in project.yml). */
@Composable
actual fun rememberSaveImage(): suspend (png: ByteArray) -> SavedImage = remember {
    { png ->
        val image = UIImage(data = png.toNSData())
        suspendCoroutine { done ->
            PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                { PHAssetChangeRequest.creationRequestForAssetFromImage(image) },
                // ponytail: any failure reads as no access, by far the likely one; split them if others show up.
                completionHandler = { ok, _ -> done.resume(if (ok) SavedImage.Saved else SavedImage.Denied) },
            )
        }
    }
}

// ponytail: iPhone only; an iPad would need the sheet anchored to the Share button.
private fun shareSheet(item: Any) {
    UIApplication.sharedApplication.keyWindow?.rootViewController
        ?.presentViewController(UIActivityViewController(listOf(item), null), animated = true, completion = null)
}

actual fun ImageBitmap.toPng(): ByteArray =
    Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
