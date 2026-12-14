package app.cragpack.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cragpack.data.db.CragpackDb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.withContext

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
    internal fun observeWork(): Flow<Long> =
        me.flatMapLatest { q.countTransfers(it, now()).asFlow().mapToOne(io) }.distinctUntilChanged()

    /** When the next upload waiting on a backoff may go; null when none waits. */
    internal fun nextRetryAt(): Long? = q.selectNextRetry(me.value).executeAsOne().min

    /** The error row's Retry: every failed upload goes back in the queue. */
    fun retryFailed() = q.retryFailed(me.value)

    /** A tile tapped while its file isn't on this phone: fetch it next. */
    fun download(mediaId: String) = q.want(mediaId)

    /**
     * One pass over everything due. Returns whether anything moved, so the worker knows to look again
     * (what failed waits: a backoff for uploads, the next pass for downloads).
     */
    internal suspend fun transferOnce(): Boolean {
        val api = supabase ?: return false
        val token = account.accessToken() ?: return false
        var moved = false
        for (u in withContext(io) { q.selectUploads(me.value, now()).executeAsList() }) {
            moved = upload(api, token, u.id, u.trip_id, u.mime, u.local_path, u.attempts) || moved
        }
        for (d in withContext(io) { q.selectDownloads().executeAsList() }) {
            moved = fetch(api, token, d.id, d.trip_id, d.mime) || moved
        }
        return moved
    }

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

    private companion object {
        const val BUCKET = "media"
    }
}

/**
 * How long a failed upload waits before try [attempt] + 1: 30 s, then 1, 2 and 4 minutes.
 * Null after the 5th failure: it shows as failed, with Retry on the boulder.
 */
internal fun retryDelay(attempt: Int): Long? = if (attempt >= 5) null else 30_000L shl (attempt - 1)
