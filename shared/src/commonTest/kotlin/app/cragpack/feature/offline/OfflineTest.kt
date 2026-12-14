package app.cragpack.feature.offline

import app.cragpack.data.TripOffline
import app.cragpack.designsystem.component.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class OfflineTest {
    private val half = TripOffline(saving = true, files = 2, savedFiles = 1, bytes = 100, savedBytes = 50, objectivesMissing = 1)

    @Test
    fun theTripPillSaysWhereSavingOfflineIs() {
        val synced = SyncStatus.Synced
        assertEquals(synced, synced.inTrip(TripOffline(), 3, null), "not saved offline: just sync")
        assertEquals(SyncStatus.Pending(2), SyncStatus.Pending(2).inTrip(half, 3, null), "edits waiting come first")
        assertEquals(SyncStatus.Saving(50), synced.inTrip(half, 3, null))
        assertEquals(SyncStatus.Paused, synced.inTrip(half.copy(paused = true), 3, null))
        assertEquals(SyncStatus.Paused, synced.inTrip(half, 3, SaveHold.Wifi), "held reads as paused (design 18)")
        assertEquals(SyncStatus.Saved(3, 3), synced.inTrip(half.copy(savedFiles = 2, savedBytes = 100, objectivesMissing = 0), 3, null))
    }
}
