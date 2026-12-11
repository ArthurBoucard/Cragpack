package app.cragpack.data

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaFilesTest {
    @Test
    fun imagesShrinkToTheirLongerSideAndNeverGrow() {
        assertEquals(2048 to 1536, fitWithin(4032, 3024, 2048))
        assertEquals(1536 to 2048, fitWithin(3024, 4032, 2048)) // portrait
        assertEquals(800 to 600, fitWithin(800, 600, 2048))
        assertEquals(3072 to 1, fitWithin(9000, 2, 3072)) // a sliver keeps a pixel
    }
}
