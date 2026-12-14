package app.cragpack.feature

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
actual fun rememberShareText(): (text: String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}

@Composable
actual fun rememberShareImage(): (png: ByteArray) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { png ->
            val uri = sharedImage(context, png)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The chooser shows a preview of the image, and passes on the read grant, through the clip data.
            context.startActivity(Intent.createChooser(send, null).apply { clipData = ClipData.newRawUri(null, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
}

/** One file, overwritten by each share: the share menu only needs it until the other app has read it. */
internal fun sharedImage(context: Context, png: ByteArray): Uri {
    val file = File(context.cacheDir, "share/cragpack-recap.png").apply { parentFile!!.mkdirs(); writeBytes(png) }
    return FileProvider.getUriForFile(context, "${context.packageName}.share", file)
}

actual fun ImageBitmap.toPng(): ByteArray =
    ByteArrayOutputStream().also { asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
