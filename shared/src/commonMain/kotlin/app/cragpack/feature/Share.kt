package app.cragpack.feature

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** Opens the phone's share menu with [text] (an invite link). */
@Composable
expect fun rememberShareText(): (text: String) -> Unit

/** Opens the phone's share menu with a PNG image (the recap card). */
@Composable
expect fun rememberShareImage(): (png: ByteArray) -> Unit

/** The image as PNG bytes. Slow-ish (a 1080×1350 card): call it off the main thread. */
expect fun ImageBitmap.toPng(): ByteArray
