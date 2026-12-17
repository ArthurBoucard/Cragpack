package app.cragpack.domain.grade

import app.cragpack.domain.grade.GradeScale.Font
import app.cragpack.domain.grade.GradeScale.French
import app.cragpack.domain.grade.GradeScale.V
import app.cragpack.domain.grade.GradeScale.YDS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GradeTest {
    @Test
    fun bandIsFirstDigitForFontAndFrench() {
        (Grade.all(Font) + Grade.all(French)).forEach {
            assertEquals(it.value.first().digitToInt(), it.band, "band of ${it.value}")
        }
    }

    @Test
    fun vTakesItsFontEquivalentsBand() {
        Grade.all(V).filter { it.value != "VB" }.forEach {
            assertEquals(Grade(Font, it.valueIn(Font)).band, it.band, "band of ${it.value}")
        }
        assertEquals(3, Grade(V, "VB").band) // design rule: VB counts as band 3
    }

    @Test
    fun ydsTakesItsFrenchEquivalentsBandAndSortsWithFrench() {
        Grade.all(YDS).forEach {
            val french = Grade(French, it.valueIn(French))
            assertEquals(french.band, it.band, "band of ${it.value}")
            assertEquals(french.sortIndex, it.sortIndex, "index of ${it.value}")
        }
        assertTrue(Grade.all(YDS).zipWithNext().all { (a, b) -> a.sortIndex <= b.sortIndex })
    }

    @Test
    fun eachDisciplineShowsInItsOwnScale() {
        val v = GradeDisplay(boulders = V)
        assertEquals("7A", Grade(V, "V6").display(GradeDisplay(boulders = Font)))
        assertEquals("V7", Grade(Font, "7A+").display(v))
        assertEquals("7A+", Grade(Font, "7A+").display(GradeDisplay()))
        assertEquals("6c+", Grade(French, "6c+").display(v))
        assertEquals("5.12a", Grade(French, "7a+").display(GradeDisplay(routes = YDS)))
        assertEquals("7a+", Grade(YDS, "5.12a").display(GradeDisplay(routes = French)))
        assertEquals("V6", Grade(V, "V6").display(GradeDisplay(routes = French)))
        assertFailsWith<IllegalArgumentException> { GradeDisplay(boulders = YDS) }
    }

    @Test
    fun newGradesArePickedInTheShownScale() {
        assertEquals(Font, GradeDisplay().entryScale(boulder = true))
        assertEquals(French, GradeDisplay().entryScale(boulder = false))
        assertEquals(YDS, GradeDisplay(boulders = V, routes = YDS).entryScale(boulder = false))
    }

    @Test
    fun fontAndVSortTogether() {
        assertEquals(Grade(Font, "7A").sortIndex, Grade(V, "V6").sortIndex)
        assertTrue(Grade(Font, "7A+").sortIndex > Grade(V, "V6").sortIndex)
        assertTrue(Grade.all(French).zipWithNext().all { (a, b) -> a.sortIndex < b.sortIndex })
    }

    @Test
    fun lowGradesHaveMinusAndPlus() {
        assertEquals(
            listOf("1", "1+", "2-", "2", "2+", "3-", "3", "3+", "4-", "4", "4+", "5-", "5", "5+", "6A"),
            Grade.all(Font).take(15).map { it.value },
        )
        assertEquals(listOf("VB", "V0-", "V0", "V0+", "V1"), Grade.all(V).take(5).map { it.value })
        assertEquals("V0-", Grade(Font, "4-").valueIn(V))
        assertTrue(Grade.all(Font).zipWithNext().all { (a, b) -> a.sortIndex < b.sortIndex })
        assertTrue(Grade.all(V).zipWithNext().all { (a, b) -> a.sortIndex < b.sortIndex })
    }

    @Test
    fun rejectsUnknownGrades() {
        assertNull(Grade.of(Font, "7D"))
        assertNull(Grade.of(Font, "7a")) // French spelling isn't a Font grade
    }

    @Test
    fun anUnknownStoredGradeStillShows() {
        val old = Grade(Font, "5C") // not in the table: the crash on Projects (Phase 5 review)
        assertEquals("5C", old.display(GradeDisplay(boulders = V)))
        assertEquals(5, old.band)
        assertEquals(1, Grade(V, "V18").band) // no Font equivalent to take a band from: the first digit
        assertEquals(old, listOf(Grade(Font, "4"), old).sortedWith(Grade.easiestFirst).first())
    }
}
