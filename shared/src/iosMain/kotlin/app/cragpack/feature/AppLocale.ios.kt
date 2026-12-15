package app.cragpack.feature

import androidx.compose.runtime.Composable
import platform.Foundation.NSUserDefaults

/** iOS reads the app's language from AppleLanguages; removing it goes back to Settings → Cragpack → Language. */
@Composable
actual fun ProvideAppLocale(tag: String?, content: @Composable () -> Unit) {
    // ponytail: untested on a device (no Mac). Compose resources read NSLocale.preferredLanguages, which follows this key.
    val defaults = NSUserDefaults.standardUserDefaults
    if (tag == null) defaults.removeObjectForKey("AppleLanguages") else defaults.setObject(listOf(tag), "AppleLanguages")
    content()
}
