package app.cragpack.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

class GradePickerTest {
    @Test
    fun gradesGroupByTheirNumber() {
        assertEquals(listOf("6", "6", "4", "V"), listOf("6A+", "6c", "4-", "VB").map(::numberOf))
        assertEquals(listOf("≤9", "≤9", "10", "11", "15"), listOf("5.0", "5.9", "5.10a", "5.11d", "5.15d").map(::numberOf))
    }
}
