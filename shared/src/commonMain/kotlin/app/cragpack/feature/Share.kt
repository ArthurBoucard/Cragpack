package app.cragpack.feature

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** Opens the phone's share menu with [text] (an invite link). */
@Composable
expect fun rememberShareText(): (text: String) -> Unit

/** Opens the phone's share menu with a PNG image (the recap card). */
@Composable
expect fun rememberShareImage(): suspend (png: ByteArray) -> Unit

/** Opens the phone's share menu with a file called [name] (the data export). */
@Composable
expect fun rememberShareFile(): suspend (name: String, mime: String, bytes: ByteArray) -> Unit

enum class SavedImage { Saved, Shared, Denied }

/**
 * Saves a PNG to the phone's photos: [SavedImage.Saved]. Android 8–9 would need a storage permission, so
 * there it opens the share menu instead ([SavedImage.Shared]); [SavedImage.Denied] when iOS has no Photos access.
 */
@Composable
expect fun rememberSaveImage(): suspend (png: ByteArray) -> SavedImage

/** The image as PNG bytes. Slow-ish (a 1080×1350 card): call it off the main thread. */
expect fun ImageBitmap.toPng(): ByteArray
