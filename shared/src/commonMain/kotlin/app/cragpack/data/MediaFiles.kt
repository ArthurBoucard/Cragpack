package app.cragpack.data

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.copyTo
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/**
 * Beta media lives in the app's own files folder. Paths are stored relative to it,
 * because iOS moves the app's folder when the app updates.
 */
object MediaFiles {
    class Imported(val id: String, val mime: String, val bytes: Long, val localPath: String, val durationSec: Int? = null)

    /**
     * How a picked file is compressed at import, so this phone keeps only what every phone will get (tech spec §4).
     * Images become JPEG, upright, without EXIF (no GPS, no camera serial); the original stays in the gallery.
     */
    enum class Kind(internal val maxEdge: Int, internal val quality: Int) {
        Photo(2048, 80),
        /** Guidebook scans: bigger, so small print stays readable. */
        Topo(3072, 85),
        /** 720p H.264, at most [MAX_VIDEO_MS]. */
        Video(0, 0),
    }

    /** Videos up to 2 minutes (half a second of slack for how phones round lengths): ~22 MB at the target bitrate. */
    const val MAX_VIDEO_MS = 120_500L

    /** What the server takes per file (supabase/006_media.sql). */
    const val MAX_BYTES = 25L * 1024 * 1024

    /** The picked file can't be used: too long, too big, or not something this phone can read. [message] says why. */
    class Refused(message: String) : Exception(message)

    /**
     * Copies a picked file into app storage, compressed for its [kind]. [onProgress] (0..1) follows a video's compression.
     * Throws [Refused] for a file it can't take.
     */
    suspend fun import(file: PlatformFile, kind: Kind, onProgress: (Float) -> Unit = {}): Imported = withContext(Dispatchers.IO) {
        val id = newId()
        FileKit.filesDir.resolve("media").createDirectories()
        // A plain file first: the gallery hands out content URIs the platform decoders can't all open.
        val picked = FileKit.cacheDir.resolve("import-$id")
        try {
            file.copyTo(picked)
            val src = picked.absolutePath()
            if (kind == Kind.Video) {
                val ms = videoDurationMs(src) ?: throw Refused("This phone can't read that video.")
                if (ms > MAX_VIDEO_MS) throw Refused("Videos up to 2 min. Trim it in your gallery first.")
                val path = "media/$id.mp4"
                if (!compressVideo(src, absolute(path), onProgress)) fail(path, "This phone couldn't compress that video.")
                finish(id, path, "video/mp4", ((ms + 500) / 1000).toInt())
            } else {
                val path = "media/$id.jpg"
                if (!compressImage(src, absolute(path), kind.maxEdge, kind.quality)) fail(path, "This phone can't read that image.")
                finish(id, path, "image/jpeg", null)
            }
        } finally {
            if (picked.exists()) picked.delete()
        }
    }

    private suspend fun finish(id: String, path: String, mime: String, durationSec: Int?): Imported {
        val bytes = FileKit.filesDir.resolve(path).size()
        if (bytes > MAX_BYTES) fail(path, "That file is too big to share, even compressed.")
        return Imported(id, mime, bytes, path, durationSec)
    }

    private suspend fun fail(path: String, message: String): Nothing {
        FileKit.filesDir.resolve(path).let { if (it.exists()) it.delete() }
        throw Refused(message)
    }

    fun absolute(localPath: String): String = FileKit.filesDir.resolve(localPath).absolutePath()

    /** Where a media file lives on this phone, relative to the files folder. */
    internal fun pathFor(mediaId: String, mime: String) = "media/$mediaId.${extension(mime)}"

    internal suspend fun read(localPath: String): ByteArray = FileKit.filesDir.resolve(localPath).readBytes()

    /** Removes a file and the first frame made from it, if any. */
    internal suspend fun delete(localPath: String) {
        listOf(localPath, "$localPath.jpg").map { FileKit.filesDir.resolve(it) }.filter { it.exists() }.forEach { it.delete() }
    }

    /** Every file name in the media folder (photos, videos, video frames). */
    internal fun listMedia(): List<String> =
        FileKit.filesDir.resolve("media").takeIf { it.exists() }?.list()?.map { it.name }.orEmpty()

    internal suspend fun write(localPath: String, bytes: ByteArray) {
        FileKit.filesDir.resolve("media").createDirectories()
        FileKit.filesDir.resolve(localPath).write(bytes)
    }

    /**
     * A video's first frame as a JPEG next to it ("media/x.mp4.jpg"), made the first time it's asked for.
     * Returns its absolute path, or null if the phone can't read the video.
     */
    suspend fun videoFrame(localPath: String): String? = withContext(Dispatchers.IO) {
        val frame = FileKit.filesDir.resolve("$localPath.jpg")
        val out = frame.absolutePath()
        out.takeIf { frame.exists() || runCatching { writeVideoFrame(absolute(localPath), out) }.getOrDefault(false) }
    }
}

/** The file extension the server and the phone use for [mime] (only these two exist: 006_media.sql). */
internal fun extension(mime: String) = if (mime == "video/mp4") "mp4" else "jpg"

/** [width]×[height] shrunk to fit [maxEdge] on its longer side, keeping the ratio; never enlarged. */
internal fun fitWithin(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
    val longest = maxOf(width, height)
    if (longest <= maxEdge) return width to height
    val scale = maxEdge.toDouble() / longest
    return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
}

/** Writes the first frame of the video at [video] as a JPEG to [out]; false if the video can't be read. Both are absolute paths. */
internal expect fun writeVideoFrame(video: String, out: String): Boolean

/** [src] as an upright JPEG at [out], its longer side at most [maxEdge] px, without EXIF. False if it can't be read. */
internal expect fun compressImage(src: String, out: String, maxEdge: Int, quality: Int): Boolean

/** The video's length, or null if the phone can't read it. */
internal expect fun videoDurationMs(path: String): Long?

/** [src] as 720p H.264 + AAC at [out] (target bitrate [VIDEO_BITRATE]). False if it failed; [out] may then be half written. */
internal expect suspend fun compressVideo(src: String, out: String, onProgress: (Float) -> Unit): Boolean

/** Short side of a compressed video. Smaller videos keep their size. */
internal const val VIDEO_SHORT_SIDE = 720

/** 1.4 Mbps: two minutes plus audio stay under [MediaFiles.MAX_BYTES], with room for an encoder that overshoots. */
internal const val VIDEO_BITRATE = 1_400_000

/** Bytes this app can still write to the phone's storage. */
internal expect fun freeBytes(): Long
