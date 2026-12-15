package app.cragpack.feature

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

@Composable
actual fun ProvideAppLocale(tag: String?, content: @Composable () -> Unit) {
    val locale = tag?.let(Locale::forLanguageTag) ?: phoneLocale(LocalContext.current)
    Locale.setDefault(locale)
    val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale) }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}

/** The language picked for Cragpack in Android's settings (13+), else the phone's. */
private fun phoneLocale(context: Context): Locale {
    if (Build.VERSION.SDK_INT >= 33) {
        val manager = context.getSystemService(LocaleManager::class.java)
        manager.applicationLocales.takeUnless { it.isEmpty }?.let { return it[0] }
        return manager.systemLocales[0]
    }
    return Resources.getSystem().configuration.locales[0]
}
