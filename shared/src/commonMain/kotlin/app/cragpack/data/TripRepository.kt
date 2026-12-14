package app.cragpack.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cragpack.data.db.CragpackDb
import app.cragpack.domain.trip.CrewMember
import app.cragpack.domain.trip.OfflineCopy
import app.cragpack.domain.trip.Person
import app.cragpack.domain.trip.Trip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

data class TripListItem(val trip: Trip, val crew: List<Person>, val sends: Int)

data class TripStats(
    val objectives: Int,
    val sent: Int,
    val unplanned: Int,
    val gear: Int,
    val gearCovered: Int,
    /** The name of the one item still short, when exactly one is. */
    val gearShortName: String?,
    val beta: Int,
)

/** What a given date looks like in the plan: a sector, a rest day, or nothing planned yet. */
data class PlannedDay(val isRest: Boolean, val sector: String?, val planned: Int)

data class TripDetail(val trip: Trip, val crew: List<Person>, val stats: TripStats)

class TripRepository internal constructor(
    private val db: CragpackDb,
    private val me: StateFlow<String>,
    private val now: () -> Long,
) {
    private val myId get() = me.value
    private val io = Dispatchers.IO

    fun observeTrips(): Flow<List<TripListItem>> = combine(
        db.tripQueries.selectAll(::toTrip).asFlow().mapToList(io),
        observeCrews(),
        db.tripQueries.selectSendCounts().asFlow().mapToList(io).map { rows -> rows.associate { it.trip_id to it.sends.toInt() } },
    ) { trips, crews, sends ->
        trips.map { TripListItem(it, crews[it.id].orEmpty(), sends[it.id] ?: 0) }
    }

    fun observeTrip(id: String): Flow<TripDetail?> = combine(
        db.tripQueries.selectById(id, ::toTrip).asFlow().mapToOneOrNull(io),
        observeCrews(),
        db.tripQueries.selectStats(id) { objectives, sent, unplanned, gear, covered, shortName, beta ->
            TripStats(objectives.toInt(), sent.toInt(), unplanned.toInt(), gear.toInt(), covered.toInt(), shortName, beta.toInt())
        }.asFlow().mapToOne(io),
    ) { trip, crews, stats -> trip?.let { TripDetail(it, crews[id].orEmpty(), stats) } }

    fun observeCrew(tripId: String): Flow<List<CrewMember>> =
        db.tripQueries.selectCrew(tripId) { id, name, color, role, saved, total, state ->
            // Holding nothing (just started, or every day removed) reads as not saved.
            val held = if (saved == null || total == null) null else if (total == 0L) 1f else (saved.toFloat() / total).takeIf { saved > 0 }
            val why = OfflineCopy.State.entries.firstOrNull { it.name.equals(state, ignoreCase = true) } ?: OfflineCopy.State.Saving
            CrewMember(Person(id, name, color.toInt()), role == "organiser", held?.let { OfflineCopy(it, why) })
        }
            .asFlow().mapToList(io)

    fun observeDay(tripId: String, date: LocalDate): Flow<PlannedDay?> =
        db.tripQueries.selectDayOn(tripId, date.toString()) { isRest, sector, planned -> PlannedDay(isRest != 0L, sector, planned.toInt()) }
            .asFlow().mapToOneOrNull(io)

    /** Creates the trip with you as organiser and one day per date. Returns the new trip id. */
    fun create(name: String, crag: String, start: LocalDate, end: LocalDate): String {
        require(name.isNotBlank()) { "A trip needs a name" }
        require(end >= start) { "A trip can't end before it starts" }
        val id = newId()
        val t = now()
        db.transaction {
            db.tripQueries.insert(id, name.trim(), crag.trim(), start.toString(), end.toString(), myId, t, t)
            db.tripQueries.insertMember(id, myId, "organiser", 1, t, t)
            datesOf(start, end).forEach { db.tripQueries.insertDay(newId(), id, it.toString(), t, t) }
        }
        return id
    }

    fun rename(id: String, name: String, crag: String) {
        require(name.isNotBlank()) { "A trip needs a name" }
        db.tripQueries.updateInfo(name.trim(), crag.trim(), now(), id)
    }

    /**
     * New dates: missing days are added; days that fall outside are removed, their objectives go back
     * to the unplanned tray and their gear becomes whole-trip gear, so nothing silently disappears.
     */
    fun changeDates(id: String, start: LocalDate, end: LocalDate) {
        require(end >= start) { "A trip can't end before it starts" }
        val t = now()
        db.transaction {
            db.tripQueries.updateDates(start.toString(), end.toString(), t, id)
            val existing = db.tripQueries.selectDayDates(id).executeAsList()
            existing.filter { LocalDate.parse(it.date) !in start..end }.forEach { day ->
                db.objectiveQueries.unplanDay(t, day.id)
                db.gearQueries.clearDay(t, day.id)
                db.tripQueries.deleteDay(t, day.id)
            }
            val kept = existing.map { it.date }.toSet()
            datesOf(start, end).filter { it.toString() !in kept }.forEach { db.tripQueries.insertDay(newId(), id, it.toString(), t, t) }
        }
    }

    /** Records a cover photo already copied to [localPath] by [MediaFiles]. */
    fun setCover(id: String, mediaId: String, mime: String, bytes: Long, localPath: String) {
        val t = now()
        db.transaction {
            db.mediaQueries.insertMedia(mediaId, id, myId, mime, bytes, t, t)
            db.mediaQueries.insertMediaCache(mediaId, localPath, bytes)
            db.tripQueries.setCover(mediaId, t, id)
        }
    }

    /** Gone for everyone; each climber's sends stay in their logbook (D2, screen 30). */
    fun delete(id: String) = db.tripQueries.deleteTrip(now(), id)

    private fun datesOf(start: LocalDate, end: LocalDate) =
        generateSequence(start) { it.plus(DatePeriod(days = 1)) }.takeWhile { it <= end }

    private fun observeCrews(): Flow<Map<String, List<Person>>> =
        db.tripQueries.selectMembers().asFlow().mapToList(io).map { rows ->
            rows.groupBy({ it.trip_id }, { Person(it.user_id, it.name, it.color_index.toInt()) })
        }

    private fun toTrip(id: String, name: String, crag: String, start: String, end: String, coverPath: String?, ownerId: String) =
        Trip(id, name, crag, LocalDate.parse(start), LocalDate.parse(end), coverPath, ownerId)
}
