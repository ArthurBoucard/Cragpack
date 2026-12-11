package app.cragpack.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

/** The Kotlin port must draw the same contours as the canvas mocks' JS (expected values come from the JS). */
class ContoursTest {
    @Test
    fun hashAndRandomMatchTheJs() {
        assertEquals(-331881266, fnv1a("trip:font-easter")) // 3963086030 unsigned
        val r = mulberry32(fnv1a("trip:font-easter"))
        assertEquals(0.6882994058541954, r())
        assertEquals(0.4504561461508274, r())
        assertEquals(0.4114998634904623, r())
    }

    @Test
    fun ringsMatchTheJs() {
        val rings = contourRings("trip:font-easter", 390f, 300f, 1f)
        assertEquals(16, rings.size)
        assertEquals(91, rings[0].size)
        fun near(expected: Double, actual: Float) = assertEquals(expected, actual.toDouble(), 0.01)
        near(272.4657, rings[0][0].x); near(139.5958, rings[0][0].y)
        near(219.9418, rings[0][37].x); near(148.1297, rings[0][37].y)
        near(600.5692, rings[15][0].x); near(139.5958, rings[15][0].y)
        near(-35.6478, rings[15][37].x); near(262.2069, rings[15][37].y)
    }
}
