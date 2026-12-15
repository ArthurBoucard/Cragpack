package app.cragpack.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cragpack.data.db.CragpackDb
import app.cragpack.domain.grade.GradeDisplay
import app.cragpack.domain.grade.GradeScale
import app.cragpack.domain.objective.ClimbStyle
import app.cragpack.domain.settings.Language
import app.cragpack.domain.settings.Settings
import app.cragpack.domain.settings.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Device-only preferences, kept as key/value rows. Unknown or missing values fall back to the defaults. */
class SettingsRepository internal constructor(private val db: CragpackDb) {
    private val q get() = db.settingQueries

    /** Read once at start-up so the first frame already has the right theme. */
    fun current(): Settings = parse(q.selectAll().executeAsList().associate { it.name to it.data_ })

    fun observe(): Flow<Settings> = q.selectAll().asFlow().mapToList(Dispatchers.IO).map { rows -> parse(rows.associate { it.name to it.data_ }) }

    fun observeStorageBytes(): Flow<Long> = q.selectStorageBytes().asFlow().mapToOne(Dispatchers.IO)

    fun setGradeDisplay(value: GradeDisplay) = db.transaction {
        q.put(GRADES, value.boulders?.name ?: AS_ENTERED)
        q.put(ROUTE_GRADES, value.routes?.name ?: AS_ENTERED)
    }
    fun setTheme(value: Theme) = q.put(THEME, value.name)
    fun setLanguage(value: Language) = q.put(LANGUAGE, value.name)
    fun setWifiOnly(value: Boolean) = q.put(WIFI_ONLY, value.toString())
    fun setStyle(value: ClimbStyle) = q.put(STYLE, value.name)

    private fun parse(map: Map<String, String>): Settings {
        val defaults = Settings()
        return Settings(
            gradeDisplay = GradeDisplay(boulders = scale(map[GRADES], boulder = true), routes = scale(map[ROUTE_GRADES], boulder = false)),
            theme = map[THEME]?.let { v -> Theme.entries.firstOrNull { it.name == v } } ?: defaults.theme,
            language = map[LANGUAGE]?.let { v -> Language.entries.firstOrNull { it.name == v } } ?: defaults.language,
            wifiOnly = map[WIFI_ONLY]?.toBooleanStrictOrNull() ?: defaults.wifiOnly,
            style = map[STYLE]?.let { v -> ClimbStyle.entries.firstOrNull { it.name == v } } ?: defaults.style,
        )
    }

    /** A scale of the right discipline, else null: as entered. */
    private fun scale(name: String?, boulder: Boolean) = GradeScale.entries.firstOrNull { it.name == name && it.isBoulder == boulder }

    private companion object {
        const val GRADES = "grade_display" // boulders; kept from when it was the only grade setting
        const val ROUTE_GRADES = "route_grade_display"
        const val AS_ENTERED = "AsEntered"
        const val STYLE = "climb_style"
        const val THEME = "theme"
        const val LANGUAGE = "language"
        const val WIFI_ONLY = "wifi_only"
    }
}
