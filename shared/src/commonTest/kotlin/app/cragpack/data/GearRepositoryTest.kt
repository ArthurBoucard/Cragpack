package app.cragpack.data

import app.cragpack.feature.gear.Coverage
import app.cragpack.domain.gear.GearKind
import app.cragpack.feature.gear.GearUi
import app.cragpack.feature.gear.coverage
import app.cragpack.feature.gear.shown
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GearRepositoryTest {
    private val graph = AppGraph(testDriver())
    private val gear = graph.gear
    private val tripId = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-21"))

    private suspend fun items() = gear.observeGear(tripId).first()
    private suspend fun stats() = graph.trips.observeTrip(tripId).first()!!.stats

    @Test
    fun kindIsKeptAndAnUnknownOneReadsAsOther() = runTest {
        gear.add(tripId, "Crash pads", 3, null, false, GearKind.CrashPad)
        gear.add(tripId, "Stove", 1, null, false)
        assertEquals(listOf(GearKind.CrashPad, GearKind.Other), items().map { it.kind })
        assertEquals(GearKind.Other, GearKind.of("Hangboard")) // a newer app's kind
        assertEquals(GearKind.Other, GearKind.of(null)) // an older app's item
    }

    @Test
    fun bringOneFillsTheGapAndClaimsMayGoOver() = runTest {
        val pads = gear.add(tripId, " Crash pads ", needed = 2, dayId = null, iBringIt = false)
        assertEquals(2, items().single().missing)
        assertEquals(0, stats().gearCovered)
        assertEquals("Crash pads", stats().gearShortName)

        gear.changeMine(pads, +1)
        gear.changeMine(pads, +1)
        assertEquals(2, items().single().mine)
        assertEquals(2, stats().gearCovered) // counted in pieces, like the board
        assertEquals(null, stats().gearShortName)

        gear.changeMine(pads, +1) // bringing extra is fine (tech spec §3)
        assertEquals(3, items().single().claimed)
        assertEquals(0, items().single().missing)
        assertEquals(2, stats().gearCovered) // extra doesn't cover anything else
        assertEquals(Coverage(covered = 2, needed = 2, climbers = 1), coverage(items()))
    }

    @Test
    fun iBringItClaimsEverythingAndZeroWithdraws() = runTest {
        val rope = gear.add(tripId, "Rope 70 m", needed = 1, dayId = null, iBringIt = true)
        assertEquals(1, items().single().mine)

        gear.changeMine(rope, -1)
        gear.changeMine(rope, -1) // never below 0
        val item = items().single()
        assertEquals(0, item.mine)
        assertEquals(emptyList(), item.bringers)
        assertEquals(1, item.missing)
    }

    @Test
    fun neededAndDeleteUpdateTheTripCounts() = runTest {
        val tape = gear.add(tripId, "Tape", needed = 1, dayId = null, iBringIt = true)
        gear.changeNeeded(tape, +2)
        gear.changeNeeded(tape, -5) // never below 1
        gear.changeNeeded(tape, +2)
        assertEquals(3, stats().gear)
        assertEquals(1, stats().gearCovered)
        gear.delete(tape)
        assertEquals(emptyList(), items())
        assertEquals(0, stats().gear)
    }

    @Test
    fun theShortItemIsNamedOnlyWhenItIsTheOnlyOne() = runTest {
        gear.add(tripId, "Pads", 2, null, false)
        assertEquals("Pads", stats().gearShortName)
        gear.add(tripId, "Brush", 1, null, false)
        assertEquals(null, stats().gearShortName)
    }

    @Test
    fun aDayFilterShowsThatDayPlusWholeTripGear() = runTest {
        val (sun, wed) = graph.plan.observeDays(tripId).first().let { it[1] to it[4] }
        gear.add(tripId, "Pads", 3, null, false)
        gear.add(tripId, "Brush", 1, sun.id, false)
        gear.add(tripId, "Stove", 1, wed.id, false)
        val ui = GearUi(items(), graph.plan.observeDays(tripId).first())

        assertEquals(listOf(sun.id, wed.id), ui.filterDays.map { it.id })
        assertEquals(listOf("Pads", "Brush"), ui.shown(sun.id).map { it.name })
        assertEquals(3, ui.shown(null).size)
    }

    @Test
    fun rejectsBadInput() {
        assertFailsWith<IllegalArgumentException> { gear.add(tripId, " ", 1, null, false) }
        assertFailsWith<IllegalArgumentException> { gear.add(tripId, "x", 0, null, false) }
    }
}
