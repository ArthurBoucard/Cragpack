package app.cragpack.feature

import androidx.compose.runtime.Composable
import platform.Foundation.NSUserDefaults

/**
 * iOS reads the app's language from AppleLanguages, which Settings → Cragpack → Language also writes. Auto takes
 * ours away only while it's still the one we set, so a choice made in iOS Settings stays.
 */
@Composable
actual fun ProvideAppLocale(tag: String?, content: @Composable () -> Unit) {
    // ponytail: untested on a device (no Mac). Compose resources read NSLocale.preferredLanguages, which follows this key;
    // iOS may only apply it at the next launch.
    val defaults = NSUserDefaults.standardUserDefaults
    val ours = defaults.stringForKey(OURS)
    val now = defaults.stringArrayForKey("AppleLanguages")?.singleOrNull() as? String
    if (tag != null && tag != now) {
        defaults.setObject(listOf(tag), "AppleLanguages")
        defaults.setObject(tag, OURS)
    } else if (tag == null && ours != null) {
        if (now == ours) defaults.removeObjectForKey("AppleLanguages")
        defaults.removeObjectForKey(OURS)
    }
    content()
}

/** The language this app put in AppleLanguages, if any. */
private const val OURS = "cragpackLanguage"
