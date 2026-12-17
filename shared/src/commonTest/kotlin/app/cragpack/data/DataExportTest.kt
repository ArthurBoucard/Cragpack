package app.cragpack.data

import app.cragpack.domain.gear.GearKind
import app.cragpack.domain.grade.Grade
import app.cragpack.domain.grade.GradeScale
import app.cragpack.domain.log.LogStyle
import app.cragpack.domain.objective.ClimbStyle
import app.cragpack.domain.settings.Theme
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Instant

class DataExportTest {
    private val graph = AppGraph(testDriver())

    @Test
    fun aTripWithEverythingInItComesOutNestedAndReadable() {
        val trip = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-19"))
        val cuvier = graph.objectives.addSector(trip, "Bas Cuvier")
        val joker = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade(GradeScale.Font, "7A"), cuvier)
        graph.objectives.setStarred(joker, true)
        graph.objectives.addNote(joker, "Left heel first")
        graph.objectives.addYoutube(joker, "https://youtu.be/dQw4w9WgXcQ")
        graph.gear.add(trip, "Crash pads", needed = 3, dayId = null, iBringIt = true, kind = GearKind.CrashPad)
        graph.logs.log(joker, LogStyle.Flash)
        graph.settings.setTheme(Theme.Sunlight)

        val json = graph.export.json(Instant.parse("2026-04-20T18:00:00Z"))
        val export = Json.decodeFromString(DataExport.Export.serializer(), json)

        assertEquals("Sunlight", export.settings.theme)
        assertEquals(listOf("La Joker"), export.logbook.map { it.name })
        assertEquals("flash", export.logbook.single().style)
        assertEquals("Font Easter", export.logbook.single().trip)
        val t = export.trips.single()
        assertEquals(listOf("2026-04-17", "2026-04-18", "2026-04-19"), t.days.map { it.date })
        assertEquals(listOf("Bas Cuvier"), t.sectors.map { it.name })
        val p = t.projects.single()
        assertEquals("7A (Font)", p.grade)
        assertEquals("Bas Cuvier", p.sector)
        assertEquals(1, p.wantedBy.size)
        assertEquals(listOf("note", "youtube"), p.beta.map { it.type }.sorted())
        assertEquals("Left heel first", p.beta.single { it.type == "note" }.text)
        assertEquals(3, t.gear.single().needed)
        assertEquals(null, t.cover)
        assertEquals(null, t.savedOffline)
        assertEquals(3, t.gear.single().bringing.single().quantity)
        assertEquals("cragpack-export-2026-04-20.json", graph.export.fileName(LocalDate.parse("2026-04-20")))
    }

    @Test
    fun theSignInSessionNeverLeavesThePhone() {
        graph.db.settingQueries.put("auth_access", "secret-access-token")
        graph.db.settingQueries.put("auth_refresh", "secret-refresh-token")
        val json = graph.export.json(Instant.parse("2026-04-20T18:00:00Z"))
        assertFalse("secret" in json)
    }

    @Test
    fun deletedThingsStayOut() {
        val trip = graph.trips.create("Gone", "Nowhere", LocalDate.parse("2026-05-01"), LocalDate.parse("2026-05-01"))
        val kept = graph.trips.create("Kept", "Albarracín", LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-02"))
        val o = graph.objectives.add(kept, "Deleted one", ClimbStyle.Boulder, Grade(GradeScale.Font, "6A"), null)
        graph.objectives.delete(o)
        graph.trips.delete(trip)
        val export = Json.decodeFromString(DataExport.Export.serializer(), graph.export.json(Instant.parse("2026-06-03T00:00:00Z")))
        assertEquals(listOf("Kept"), export.trips.map { it.name })
        assertEquals(emptyList(), export.trips.single().projects)
    }
}
