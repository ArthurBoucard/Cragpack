package app.cragpack.domain.settings

import app.cragpack.domain.format.FormatNames
import app.cragpack.domain.grade.GradeDisplay
import app.cragpack.domain.objective.ClimbStyle

enum class Theme { Auto, Dark, Sunlight }

/** The app's language; [tag] null = the phone's (French if it's French, else English). */
enum class Language(val tag: String?) { Auto(null), English("en"), French("fr") }

/**
 * This phone's preferences. Defaults: grades as entered (D7), theme and language follow the system (D10), media waits for Wi-Fi.
 * [style] is the last style picked on Add project or Log a send, the next one's default.
 */
data class Settings(
    val gradeDisplay: GradeDisplay = GradeDisplay(),
    val theme: Theme = Theme.Auto,
    val language: Language = Language.Auto,
    val wifiOnly: Boolean = true,
    val style: ClimbStyle = ClimbStyle.Sport,
)

/** "820 KB", "12 MB", "1.2 GB" (in French "1,2 Go"). */
fun formatBytes(bytes: Long): String {
    val (kb, mb, gb) = FormatNames.current.bytes
    return when {
        bytes < 1_000_000 -> "${(bytes + 999) / 1_000} $kb"
        bytes < 1_000_000_000 -> "${(bytes + 500_000) / 1_000_000} $mb"
        else -> "${bytes / 1_000_000_000}${FormatNames.current.decimal}${bytes % 1_000_000_000 / 100_000_000} $gb"
    }
}
