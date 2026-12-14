package app.cragpack.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaCodecInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

internal actual fun writeVideoFrame(video: String, out: String): Boolean {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(video)
        val frame = retriever.getFrameAtTime(0) ?: return false
        return writeJpeg(frame, out, 80)
    } finally {
        retriever.release()
    }
}

internal actual fun compressImage(src: String, out: String, maxEdge: Int, quality: Int): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(src, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
    // Decode at the smallest power-of-two that still covers maxEdge, so a 50 MP photo doesn't fill the memory.
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
    val decoded = BitmapFactory.decodeFile(src, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return false
    val (w, h) = fitWithin(decoded.width, decoded.height, maxEdge)
    val matrix = orientation(ExifInterface(src).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL))
    matrix.preScale(w.toFloat() / decoded.width, h.toFloat() / decoded.height)
    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (upright !== decoded) decoded.recycle()
    return writeJpeg(upright, out, quality).also { upright.recycle() } // a new bitmap carries no EXIF
}

/** The turn (and mirror) EXIF asks for, so the pixels themselves end up upright. */
private fun orientation(exif: Int) = Matrix().apply {
    when (exif) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
    }
}

private fun writeJpeg(bitmap: Bitmap, out: String, quality: Int): Boolean {
    val ok = runCatching { FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) } }.getOrDefault(false)
    if (!ok) File(out).delete() // a half-written file would be trusted forever
    return ok
}

internal actual fun videoDurationMs(path: String): Long? = withRetriever(path) {
    extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
}

private fun <T> withRetriever(path: String, read: MediaMetadataRetriever.() -> T?): T? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.read()
    } catch (_: Exception) {
        null
    } finally {
        retriever.release()
    }
}

/** Media3 Transformer; it must be built, started and cancelled on a thread with a Looper, so all of it runs on main. */
internal actual suspend fun compressVideo(src: String, out: String, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.Main) {
    val shortSide = withRetriever(src) {
        listOf(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            .mapNotNull { extractMetadata(it)?.toIntOrNull() }.minOrNull()
    } ?: return@withContext false
    val effects = if (shortSide > VIDEO_SHORT_SIDE) Effects(emptyList(), listOf(Presentation.createForShortSide(VIDEO_SHORT_SIDE))) else Effects.EMPTY
    val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(src)))).setEffects(effects).build()
    coroutineScope {
        val progress = ProgressHolder()
        var running: Transformer? = null
        val poll = launch {
            while (isActive) {
                running?.let { if (it.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(progress.progress / 100f) }
                delay(250)
            }
        }
        try {
            suspendCancellableCoroutine { cont ->
                running = Transformer.Builder(appContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(appContext)
                        // Constant bitrate: in the default (variable) mode some encoders overshoot by half, past the 25 MB cap.
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder().setBitrate(VIDEO_BITRATE).setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR).build(),
                        )
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) = cont.resume(true)
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) = cont.resume(false)
                })
                .build()
                    .also { t ->
                        t.start(item, out)
                        cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { t.cancel() } }
                    }
            }
        } finally {
            poll.cancel()
        }
    }
}

internal actual fun freeBytes(): Long = appContext.filesDir.usableSpace
