package app.cragpack.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cragpack.data.db.CragpackDb
import app.cragpack.domain.grade.Grade
import app.cragpack.domain.grade.GradeScale
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.withContext

/**
 * One trip's Save offline (tech spec §4): its beta files and how many are on this phone. [saving] = the switch is on.
 * [objectivesMissing] = objectives with a file still to fetch, for "14/18 saved".
 */
data class TripOffline(
    val saving: Boolean = false,
    val paused: Boolean = false,
    val files: Int = 0,
    val savedFiles: Int = 0,
    val bytes: Long = 0,
    val savedBytes: Long = 0,
    val objectivesMissing: Int = 0,
    val skipped: Int = 0,
) {
    val done: Boolean get() = savedFiles >= files
    val fraction: Float get() = if (bytes == 0L) 1f else savedBytes.toFloat() / bytes
}

/** One day of a trip in Settings → Storage ([date] null = not planned): its beta files on this phone. */
data class StoredDay(val dayId: String, val date: LocalDate?, val files: Int, val bytes: Long, val unsent: Int, val gone: Int)

/** A trip's beta files on this phone, per day. */
data class StoredTrip(val tripId: String, val name: String, val end: LocalDate, val days: List<StoredDay>) {
    val bytes: Long get() = days.sumOf { it.bytes }
}

/** A row of Saving offline (11). */
data class OfflineObjective(val id: String, val name: String, val grade: Grade, val files: Int, val savedFiles: Int)

/**
 * Moves beta files between this phone and Storage (tech spec §4): my queued uploads first, then the files this
 * phone should have (covers, tapped tiles). The platform's transfer worker runs it (Transfers.kt); it decides
 * when, honouring Wi-Fi only. A file goes up before its media row, which then syncs like any other row.
 */
class MediaRepository internal constructor(
    private val db: CragpackDb,
    private val supabase: Supabase?,
    private val account: AccountRepository,
    private val me: StateFlow<String>,
    private val now: () -> Long,
) {
    private val q = db.mediaQueries
    private val io = Dispatchers.IO

    /** How many transfers wait (due uploads and files to fetch): the worker is started whenever this grows. Follows sign-in. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeWork(): Flow<Long> = combine(
        me.flatMapLatest { q.countUploadsDue(it, now()).asFlow().mapToOne(io) },
        q.selectDownloads().asFlow().mapToList(io).map { it.size.toLong() },
    ) { up, down -> up + down }.distinctUntilChanged()

    /** Save offline per trip id, for every live trip. */
    fun observeOffline(): Flow<Map<String, TripOffline>> = q.selectOffline().asFlow().mapToList(io).map { rows ->
        rows.associate {
            it.trip_id to TripOffline(
                it.saving, it.paused != 0L, it.files.toInt(), it.saved_files.toInt(), it.bytes.toLong(), it.saved_bytes.toLong(), it.objectives_missing.toInt(), it.skipped.toInt(),
            )
        }
    }

    /** Keeps my offline status for the crew (member_offline, Crew 07) in step with this phone, while the app runs. */
    internal suspend fun reportOffline() = q.selectOffline().asFlow().collect { withContext(io) { q.reportOffline(me.value, now()) } }

    fun observeOfflineObjectives(tripId: String): Flow<List<OfflineObjective>> =
        q.selectOfflineObjectives(tripId).asFlow().mapToList(io).map { rows ->
            rows.map { OfflineObjective(it.id, it.name, Grade(GradeScale.valueOf(it.grade_scale), it.grade_value), it.files.toInt(), it.saved_files.toInt()) }
        }

    fun observeStorage(): Flow<List<StoredTrip>> = q.selectStorage().asFlow().mapToList(io).map { rows ->
        rows.groupBy { it.trip_id }.map { (tripId, days) ->
            StoredTrip(
                tripId, days.first().trip_name, LocalDate.parse(days.first().end_date),
                days.map {
                    StoredDay(it.day_id, it.date?.let(LocalDate::parse), it.files.toInt(), it.bytes?.toLong() ?: 0, it.unsent?.toInt() ?: 0, it.gone?.toInt() ?: 0)
                },
            )
        }
    }

    /**
     * Removes a trip's files from this phone, or one day's ([dayId], '' = not planned). Files of mine not on the
     * server yet stay. A trip saved offline stops saving, or skips that day until its Download is tapped again.
     */
    suspend fun removeOffline(tripId: String, dayId: String? = null) = withContext(io) {
        if (dayId == null) q.stopOffline(tripId) else q.skipDay(tripId, dayId)
        q.selectRemovable(tripId, dayId).executeAsList().forEach {
            q.forgetFile(it.media_id)
            MediaFiles.delete(it.local_path)
        }
    }

    /**
     * Deletes the files nothing uses any more: a deleted photo, a trip left, a cover picked then abandoned.
     * Run once at launch, before anything can be imported (an import writes its file just before its row). A file
     * with no media row at all is an abandoned import; one with a row may be a download landing right now, so
     * only its row says when it goes (selectOrphans).
     */
    internal suspend fun cleanUp() = withContext(io) {
        q.selectOrphans().executeAsList().forEach {
            q.forgetFile(it.media_id)
            MediaFiles.delete(it.local_path)
        }
        val known = q.selectMediaIds().executeAsList().toSet()
        MediaFiles.listMedia().filter { it.substringBefore('.') !in known }.forEach { MediaFiles.delete("media/$it") }
    }

    /** Turns Save offline on for a trip: its files download in the background. */
    fun saveOffline(tripId: String) = q.saveOffline(tripId)

    fun pauseOffline(tripId: String, paused: Boolean) = q.pauseOffline(if (paused) 1 else 0, tripId)

    /** When the next upload waiting on a backoff may go; null when none waits. */
    internal fun nextRetryAt(): Long? = q.selectNextRetry(me.value).executeAsOne().min

    /** The error row's Retry: every failed upload goes back in the queue. */
    fun retryFailed() = q.retryFailed(me.value)

    /** A tile tapped while its file isn't on this phone: fetch it next. */
    fun download(mediaId: String) = q.want(mediaId)

    /**
     * One pass over everything due. [Pass.moved]: something moved, so the worker looks again. A failed upload
     * waits for its backoff; [Pass.downloadFailed] asks for another try a minute later. A file the phone has no
     * room for is skipped: Saving offline shows the phone as full until there's room (or Retry all).
     */
    internal suspend fun transferOnce(): Pass {
        val api = supabase ?: return Pass()
        val token = account.accessToken() ?: return Pass()
        var moved = false
        var failed = false
        for (u in withContext(io) { q.selectUploads(me.value, now()).executeAsList() }) {
            moved = upload(api, token, u.id, u.trip_id, u.mime, u.local_path, u.attempts) || moved
        }
        for (d in withContext(io) { q.selectDownloads().executeAsList() }) {
            if (d.size_bytes > freeBytes() - KEEP_FREE) continue
            if (fetch(api, token, d.id, d.trip_id, d.mime)) moved = true else failed = true
        }
        return Pass(moved, failed)
    }

    internal data class Pass(val moved: Boolean = false, val downloadFailed: Boolean = false)

    private suspend fun upload(api: Supabase, token: String, id: String, tripId: String, mime: String, localPath: String, attempts: Long): Boolean =
        try {
            api.uploadFile(BUCKET, "$tripId/$id.${extension(mime)}", MediaFiles.read(localPath), mime, token)
            withContext(io) {
                db.transaction {
                    q.uploaded(id)
                    q.queuePush(id) // now the row may go up: the server checks its file is there
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val refused = (e as? SupabaseException)?.refused == true
            val wait = if (refused) null else retryDelay(attempts.toInt() + 1)
            withContext(io) {
                q.uploadFailed(
                    state = if (wait == null) "failed" else "queued",
                    attempts = attempts + 1,
                    retryAt = wait?.let { now() + it },
                    error = e.message,
                    id = id,
                )
            }
            false
        }

    private suspend fun fetch(api: Supabase, token: String, id: String, tripId: String, mime: String): Boolean = try {
        val bytes = api.downloadFile(BUCKET, "$tripId/$id.${extension(mime)}", token)
        val path = MediaFiles.pathFor(id, mime)
        MediaFiles.write(path, bytes)
        withContext(io) { q.downloaded(id, path, bytes.size.toLong()) }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false // offline, or not on the server (yet, or any more): the next pass tries again
    }

    companion object {
        private const val BUCKET = "media"

        /** Room left on the phone after a download, so saving offline never fills it to the last byte. */
        const val KEEP_FREE = 200L * 1024 * 1024
    }
}

/**
 * How long a failed upload waits before try [attempt] + 1: 30 s, then 1, 2 and 4 minutes.
 * Null after the 5th failure: it shows as failed, with Retry on the boulder.
 */
internal fun retryDelay(attempt: Int): Long? = if (attempt >= 5) null else 30_000L shl (attempt - 1)
