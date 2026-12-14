package app.cragpack.domain.trip

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * [coverPath] is the cover photo on this phone, relative to the app's files folder (null = striped placeholder).
 * [ownerId] made the trip: only they can delete it (decided 2026-12-11).
 */
data class Trip(
    val id: String,
    val name: String,
    val crag: String,
    val start: LocalDate,
    val end: LocalDate,
    val coverPath: String? = null,
    val ownerId: String = "",
) {
    val days: Int get() = start.daysUntil(end) + 1

    /**
     * Beta photos and videos stay on the server through this day, a week after the trip; the daily purge
     * removes them after it (supabase/006_media.sql). Covers, notes and YouTube links stay.
     */
    val betaKeptUntil: LocalDate get() = betaKeptUntil(end)

    /** The last week the server keeps beta files: the trip is over, save it offline now or lose them. */
    fun betaLeavingSoon(today: LocalDate): Boolean = today > end && today <= betaKeptUntil
}

/** The last day the server keeps beta files of a trip ending on [end]: a week later (D14). */
fun betaKeptUntil(end: LocalDate): LocalDate = end.plus(7, DateTimeUnit.DAY)

/** A climber shown as an avatar. [colorIndex] is the join order (1..5 then repeat). Blank [name] = no name yet. */
data class Person(val id: String, val name: String, val colorIndex: Int) {
    /** For lists and filters: you have no name until you create an account. */
    val label: String get() = name.ifBlank { "You" }
}

/**
 * A climber in one trip's crew. Organisers reset the invite link and manage the crew (tech spec §5).
 * [offline]: their phone's copy of the trip's beta, null when it holds none or they don't save it offline.
 */
data class CrewMember(val person: Person, val organiser: Boolean, val offline: OfflineCopy? = null)

/** How much of a trip's beta a climber's phone holds (0..1], and why it isn't all of it. */
data class OfflineCopy(val fraction: Float, val state: State) {
    enum class State {
        /** Still fetching, or waiting for Wi-Fi or space. */
        Saving,
        Paused,
        /** Everything they kept is there; they removed some days. */
        Partial,
    }
}

sealed interface TripTiming {
    /** On the trip today: day [day] of [days]. */
    data class Now(val day: Int, val days: Int) : TripTiming
    data class Upcoming(val inDays: Int) : TripTiming
    data object Past : TripTiming
}

fun Trip.timing(today: LocalDate): TripTiming = when {
    today < start -> TripTiming.Upcoming(today.daysUntil(start))
    today > end -> TripTiming.Past
    else -> TripTiming.Now(day = start.daysUntil(today) + 1, days = days)
}

/** Trips home order: trips on now, then upcoming (soonest first), then past (most recent first). */
fun homeOrder(today: LocalDate): Comparator<Trip> = compareBy<Trip> {
    when (it.timing(today)) {
        is TripTiming.Now -> 0
        is TripTiming.Upcoming -> 1
        TripTiming.Past -> 2
    }
}.thenBy { if (it.timing(today) == TripTiming.Past) -it.end.toEpochDays() else it.start.toEpochDays() }
