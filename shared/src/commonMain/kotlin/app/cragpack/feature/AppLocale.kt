package app.cragpack.feature

import org.jetbrains.compose.resources.stringResource
import app.cragpack.domain.format.FormatNames
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.runtime.Composable

/**
 * Shows [content] in the language [tag] ("en", "fr"), or the phone's when null (Settings → Language → Auto).
 * Compose resources read the locale from here; App() wraps everything in key(tag) so a change redraws every screen.
 */
@Composable
expect fun ProvideAppLocale(tag: String?, content: @Composable () -> Unit)

/** Hands the current language's month and weekday names and units to the formatting in domain/format/Dates.kt. */
@Composable
fun ProvideFormatNames() {
    FormatNames.current = FormatNames(
        stringArrayResource(Res.array.month_short),
        stringArrayResource(Res.array.weekday_short),
        stringArrayResource(Res.array.byte_units),
        stringResource(Res.string.decimal_mark),
    )
}
