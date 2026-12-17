package app.cragpack.data

import app.cragpack.data.db.CragpackDb
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * Settings → Export my data (GDPR access and portability): one JSON file of everything this phone holds about
 * you, built from the local database, so it works offline and without an account. Crewmates appear by name only.
 * Media is listed, not attached: the files stay in the app (Settings → Storage), and the server's copies go a
 * week after the trip anyway (D14). Settings come from [SettingsRepository.current], so the session tokens kept
 * beside them never leave the phone.
 */
class DataExport internal constructor(private val db: CragpackDb, private val settings: SettingsRepository) {

    fun fileName(today: LocalDate) = "cragpack-export-$today.json"

    fun json(exportedAt: Instant): String = format.encodeToString(Export.serializer(), build(exportedAt))

    private fun build(exportedAt: Instant): Export {
        val q = db.exportQueries
        val me = db.userQueries.selectMe().executeAsOne()
        val s = settings.current()
        val crew = q.exportCrew().executeAsList().groupBy({ it.trip_id }, { Climber(it.name, it.role) })
        val sectors = q.exportSectors().executeAsList().groupBy({ it.trip_id }, { Sector(it.name, it.approach_note) })
        val days = q.exportDays().executeAsList().groupBy({ it.trip_id }, { Day(it.date, it.sector, it.is_rest != 0L, it.notes) })
        val wanted = q.exportInterests().executeAsList().groupBy({ it.objective_id }, { it.name })
        val beta = q.exportBeta().executeAsList().groupBy({ it.objective_id }) {
            Beta(it.type, it.added_by, Instant.fromEpochMilliseconds(it.created_at).toString(), it.local_path?.substringAfterLast('/'), it.url, it.text, it.duration_sec)
        }
        val projects = q.exportObjectives().executeAsList().groupBy({ it.trip_id }) {
            Project(
                it.name, it.style, grade(it.grade_value, it.grade_scale), it.sector,
                if (it.lat != null && it.lng != null) Location(it.lat, it.lng) else null,
                it.added_by, it.planned_on, wanted[it.id].orEmpty(), beta[it.id].orEmpty(),
            )
        }
        val bringing = q.exportClaims().executeAsList().groupBy({ it.gear_item_id }, { Bringing(it.name, it.quantity) })
        val gear = q.exportGear().executeAsList().groupBy({ it.trip_id }) {
            Gear(it.name, it.kind ?: "Other", it.quantity_needed, it.day, bringing[it.id].orEmpty())
        }
        return Export(
            exportedAt = exportedAt.toString(),
            you = You(me.name, me.email, me.auth_provider),
            settings = Prefs(
                boulderGrades = s.gradeDisplay.boulders?.name ?: "As entered",
                routeGrades = s.gradeDisplay.routes?.name ?: "As entered",
                theme = s.theme.name,
                language = s.language.name,
                wifiOnly = s.wifiOnly,
                climbStyle = s.style.name,
            ),
            logbook = q.exportLog().executeAsList().map {
                Send(it.date, it.snapshot_name, grade(it.snapshot_grade_value, it.snapshot_grade_scale), it.snapshot_crag, it.style, it.attempts, it.trip)
            },
            trips = q.exportTrips().executeAsList().map {
                Trip(
                    it.name, it.crag, it.start_date, it.end_date, it.cover_file?.substringAfterLast('/'), it.saved_offline,
                    crew[it.id].orEmpty(), sectors[it.id].orEmpty(), days[it.id].orEmpty(), projects[it.id].orEmpty(), gear[it.id].orEmpty(),
                )
            },
        )
    }

    /** "7A (Font)" */
    private fun grade(value: String, scale: String) = "$value ($scale)"

    @Serializable
    internal data class Export(val app: String = "Cragpack", val exportedAt: String, val you: You, val settings: Prefs, val logbook: List<Send>, val trips: List<Trip>)

    @Serializable
    internal data class You(val name: String, val email: String?, val signIn: String)

    @Serializable
    internal data class Prefs(val boulderGrades: String, val routeGrades: String, val theme: String, val language: String, val wifiOnly: Boolean, val climbStyle: String)

    @Serializable
    internal data class Send(val date: String, val name: String, val grade: String, val crag: String, val style: String, val attempts: Long?, val trip: String?)

    @Serializable
    internal data class Trip(
        val name: String,
        val crag: String,
        val start: String,
        val end: String,
        val cover: String?,
        val savedOffline: String?,
        val crew: List<Climber>,
        val sectors: List<Sector>,
        val days: List<Day>,
        val projects: List<Project>,
        val gear: List<Gear>,
    )

    @Serializable
    internal data class Climber(val name: String, val role: String)

    @Serializable
    internal data class Sector(val name: String, val approach: String?)

    @Serializable
    internal data class Day(val date: String, val sector: String?, val rest: Boolean, val notes: String)

    @Serializable
    internal data class Project(
        val name: String,
        val style: String,
        val grade: String,
        val sector: String?,
        val location: Location?,
        val addedBy: String,
        val plannedOn: String?,
        val wantedBy: List<String>,
        val beta: List<Beta>,
    )

    @Serializable
    internal data class Location(val lat: Double, val lng: Double)

    /** [file]: its name in the app's files, when it's on this phone. [url]: YouTube. [text]: a note. */
    @Serializable
    internal data class Beta(val type: String, val addedBy: String, val addedAt: String, val file: String?, val url: String?, val text: String?, val durationSec: Long?)

    @Serializable
    internal data class Gear(val name: String, val kind: String, val needed: Long, val day: String?, val bringing: List<Bringing>)

    @Serializable
    internal data class Bringing(val name: String, val quantity: Long)

    private companion object {
        val format = Json { prettyPrint = true; encodeDefaults = true }
    }
}
