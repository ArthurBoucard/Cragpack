package app.cragpack.feature

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
actual fun rememberShareImage(): suspend (png: ByteArray) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { png ->
            val uri = withContext(Dispatchers.IO) { sharedImage(context, png) }
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The chooser shows a preview of the image, and passes on the read grant, through the clip data.
            context.startActivity(Intent.createChooser(send, null).apply { clipData = ClipData.newRawUri(null, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
}

@Composable
actual fun rememberSaveImage(): suspend (png: ByteArray) -> SavedImage {
    val context = LocalContext.current
    val share = rememberShareImage()
    return remember(context) {
        { png ->
            if (Build.VERSION.SDK_INT < 29) {
                share(png)
                SavedImage.Shared
            } else {
                withContext(Dispatchers.IO) { saveToPictures(context, png) }
                SavedImage.Saved
            }
        }
    }
}

/** Into Pictures/Cragpack, no permission needed from Android 10. Pending until written, so a gallery never shows half a file. */
@RequiresApi(29)
private fun saveToPictures(context: Context, png: ByteArray) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "cragpack-recap-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Cragpack")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        ?: error("The gallery refused the image")
    try {
        resolver.openOutputStream(uri)!!.use { it.write(png) }
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
    resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
}

/** One file, overwritten by each share: the share menu only needs it until the other app has read it. */
private fun sharedImage(context: Context, png: ByteArray): Uri {
    val file = File(context.cacheDir, "share/cragpack-recap.png").apply { parentFile!!.mkdirs(); writeBytes(png) }
    return FileProvider.getUriForFile(context, "${context.packageName}.share", file)
}

actual fun ImageBitmap.toPng(): ByteArray =
    ByteArrayOutputStream().also { asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
