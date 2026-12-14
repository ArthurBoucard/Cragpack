package app.cragpack.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderStatusFailed
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVAssetWriterStatusFailed
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoScalingModeKey
import platform.AVFoundation.AVVideoScalingModeResizeAspect
import platform.AVFoundation.AVVideoWidthKey
import platform.AVFoundation.duration
import platform.AVFoundation.naturalSize
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.tracksWithMediaType
import platform.AVFoundation.transform
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.kCMTimeZero
import platform.CoreVideo.kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
import platform.Foundation.NSFileManager
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeVideoFrame(video: String, out: String): Boolean {
    val generator = AVAssetImageGenerator(AVURLAsset(NSURL.fileURLWithPath(video), null))
    generator.appliesPreferredTrackTransform = true // portrait phone videos stay upright
    val frame = generator.copyCGImageAtTime(CMTimeMake(0, 1), null, null) ?: return false
    val jpeg = UIImageJPEGRepresentation(UIImage.imageWithCGImage(frame), 0.8)
    CGImageRelease(frame)
    return jpeg?.writeToFile(out, true) ?: false
}

/** UIImage reads HEIC too; drawing it applies its orientation, and the new JPEG carries no EXIF. */
@OptIn(ExperimentalForeignApi::class)
internal actual fun compressImage(src: String, out: String, maxEdge: Int, quality: Int): Boolean {
    val image = UIImage.imageWithContentsOfFile(src) ?: return false
    val (w, h) = image.size.useContents { fitWithin(width.roundToInt(), height.roundToInt(), maxEdge) }
    if (w <= 0 || h <= 0) return false
    val format = UIGraphicsImageRendererFormat().apply { scale = 1.0; opaque = true }
    val jpeg = UIGraphicsImageRenderer(CGSizeMake(w.toDouble(), h.toDouble()), format)
        .JPEGDataWithCompressionQuality(quality / 100.0) { image.drawInRect(CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble())) }
    return jpeg.writeToFile(out, true)
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun videoDurationMs(path: String): Long? {
    val asset = AVURLAsset(NSURL.fileURLWithPath(path), null)
    if (asset.tracksWithMediaType(AVMediaTypeVideo).isEmpty()) return null
    return (CMTimeGetSeconds(asset.duration) * 1000).toLong().takeIf { it > 0 }
}

/**
 * AVAssetReader decodes, AVAssetWriter re-encodes at an explicit bitrate (Apple's export presets can't set one).
 * Audio goes mono AAC: beta is about the moves. Runs as one loop feeding both tracks in turn, as the writer wants them interleaved.
 * ponytail: compiled by CI but never run (no Mac); try it on an iPhone before the iOS release.
 */
@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun compressVideo(src: String, out: String, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
    val asset = AVURLAsset(NSURL.fileURLWithPath(src), null)
    val videoTrack = asset.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: return@withContext false
    val audioTrack = asset.tracksWithMediaType(AVMediaTypeAudio).firstOrNull() as? AVAssetTrack
    val seconds = CMTimeGetSeconds(asset.duration).takeIf { it > 0 } ?: return@withContext false
    NSFileManager.defaultManager.removeItemAtPath(out, null)

    val reader = AVAssetReader(asset, null)
    val writer = AVAssetWriter(NSURL.fileURLWithPath(out), AVFileTypeMPEG4, null)
    // "PixelFormatType" is kCVPixelBufferPixelFormatTypeKey's value: the CFString constant doesn't bridge to a map key cleanly.
    val videoOut = AVAssetReaderTrackOutput(videoTrack, mapOf<Any?, Any?>("PixelFormatType" to kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange))
    val (w, h) = videoTrack.naturalSize.useContents { shortSideTo(width.roundToInt(), height.roundToInt()) }
    val videoIn = AVAssetWriterInput(
        AVMediaTypeVideo,
        mapOf<Any?, Any?>(
            AVVideoCodecKey to AVVideoCodecTypeH264,
            AVVideoWidthKey to w,
            AVVideoHeightKey to h,
            AVVideoScalingModeKey to AVVideoScalingModeResizeAspect,
            AVVideoCompressionPropertiesKey to mapOf<Any?, Any?>(AVVideoAverageBitRateKey to VIDEO_BITRATE),
        ),
    )
    videoIn.transform = videoTrack.preferredTransform // portrait stays portrait
    videoIn.expectsMediaDataInRealTime = false
    if (!reader.canAddOutput(videoOut) || !writer.canAddInput(videoIn)) return@withContext false
    reader.addOutput(videoOut)
    writer.addInput(videoIn)

    var audio: Pair<AVAssetReaderTrackOutput, AVAssetWriterInput>? = null
    if (audioTrack != null) {
        val audioOut = AVAssetReaderTrackOutput(audioTrack, mapOf<Any?, Any?>(AVFormatIDKey to kAudioFormatLinearPCM))
        val audioIn = AVAssetWriterInput(
            AVMediaTypeAudio,
            mapOf<Any?, Any?>(AVFormatIDKey to kAudioFormatMPEG4AAC, AVNumberOfChannelsKey to 1, AVSampleRateKey to 44_100, AVEncoderBitRateKey to 64_000),
        )
        audioIn.expectsMediaDataInRealTime = false
        if (reader.canAddOutput(audioOut) && writer.canAddInput(audioIn)) {
            reader.addOutput(audioOut)
            writer.addInput(audioIn)
            audio = audioOut to audioIn
        }
    }

    if (!writer.startWriting() || !reader.startReading()) return@withContext false
    writer.startSessionAtSourceTime(kCMTimeZero.readValue())
    var videoDone = false
    var audioDone = audio == null
    fun pump(output: AVAssetReaderTrackOutput, input: AVAssetWriterInput, isVideo: Boolean): Boolean? {
        if (!input.readyForMoreMediaData) return null
        val buffer = output.copyNextSampleBuffer() ?: run { input.markAsFinished(); return true }
        if (isVideo) onProgress((CMTimeGetSeconds(CMSampleBufferGetPresentationTimeStamp(buffer)) / seconds).toFloat().coerceIn(0f, 1f))
        val ok = input.appendSampleBuffer(buffer)
        CFRelease(buffer)
        return if (ok) false else throw IllegalStateException("append failed")
    }
    try {
        while (!videoDone || !audioDone) {
            ensureActive()
            if (reader.status == AVAssetReaderStatusFailed || writer.status == AVAssetWriterStatusFailed) break
            var moved = false
            if (!videoDone) pump(videoOut, videoIn, true)?.let { videoDone = it; moved = true }
            audio?.let { (o, i) -> if (!audioDone) pump(o, i, false)?.let { audioDone = it; moved = true } }
            if (!moved) NSThread.sleepForTimeInterval(0.01)
        }
    } catch (e: Exception) {
        reader.cancelReading()
        writer.cancelWriting()
        if (e is kotlinx.coroutines.CancellationException) throw e
        return@withContext false
    }
    if (!videoDone || !audioDone) {
        reader.cancelReading()
        writer.cancelWriting()
        return@withContext false
    }
    suspendCancellableCoroutine { cont -> writer.finishWritingWithCompletionHandler { cont.resume(writer.status == AVAssetWriterStatusCompleted) } }
}

/** [width]×[height] scaled so the short side is [VIDEO_SHORT_SIDE] (never enlarged), rounded to even sizes as H.264 wants. */
private fun shortSideTo(width: Int, height: Int): Pair<Int, Int> {
    val short = minOf(width, height)
    val scale = if (short > VIDEO_SHORT_SIDE) VIDEO_SHORT_SIDE.toDouble() / short else 1.0
    fun even(v: Double) = (v / 2).roundToInt() * 2
    return even(width * scale) to even(height * scale)
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun freeBytes(): Long =
    (platform.Foundation.NSFileManager.defaultManager.attributesOfFileSystemForPath(platform.Foundation.NSHomeDirectory(), null)
        ?.get(platform.Foundation.NSFileSystemFreeSize) as? platform.Foundation.NSNumber)?.longLongValue ?: Long.MAX_VALUE
