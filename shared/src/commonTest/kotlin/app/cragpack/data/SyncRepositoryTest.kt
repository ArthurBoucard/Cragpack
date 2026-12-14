package app.cragpack.data

import app.cragpack.domain.grade.Grade
import app.cragpack.domain.grade.GradeScale
import app.cragpack.domain.log.LogStyle
import app.cragpack.domain.objective.BetaType
import app.cragpack.domain.objective.ClimbStyle
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

class SyncRepositoryTest {
    private val lea = "00000000-0000-4000-8000-00000000000a"
    private val tom = "00000000-0000-4000-8000-00000000000b"

    /** New rows (upserts) per server table, in the order they arrived. */
    private val pushed = mutableMapOf<String, MutableList<JsonObject>>()

    /** Field edits (PATCH): "table?filter" to the fields sent. */
    private val edited = mutableListOf<Pair<String, JsonObject>>()
    private var pull = """{"trips":[],"cursor":"2026-11-20T10:00:00+00:00"}"""
    private var refuseEdits = false

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        val body = when {
            path.endsWith("/token") -> """{"access_token":"a","refresh_token":"r","expires_at":${Clock.System.now().epochSeconds + 3600},
                "user":{"id":"$lea","email":"lea@example.com","user_metadata":{"name":"Léa"}}}"""
            path.endsWith("/rpc/sync_pull") -> pull
            request.method == HttpMethod.Patch && refuseEdits ->
                return@MockEngine respond("""{"code":"42501","message":"new row violates row-level security policy"}""", HttpStatusCode.Forbidden)
            request.method == HttpMethod.Patch -> {
                edited += "${path.substringAfterLast('/')}?${request.url.encodedQuery}" to
                    Json.parseToJsonElement((request.body as TextContent).text).jsonObject
                ""
            }
            else -> {
                val rows = Json.parseToJsonElement((request.body as TextContent).text).jsonArray.map { it.jsonObject }
                pushed.getOrPut(path.substringAfterLast('/')) { mutableListOf() } += rows
                ""
            }
        }
        respond(body, HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
    }
    private val graph = AppGraph(testDriver(), Clock.System, Supabase(HttpClient(engine), "https://x.supabase.co", "key"))

    private suspend fun signedInWithATrip(): String {
        val trip = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-18"))
        graph.account.signIn("lea@example.com", "secret")
        return trip
    }

    @Test
    fun firstSyncUploadsWhatWasMadeOnThePhone() = runTest {
        val trip = signedInWithATrip()

        graph.sync.syncNow()

        assertEquals("Font Easter", pushed.getValue("trip").single().str("name"))
        assertEquals(lea, pushed.getValue("trip").single().str("owner_id"))
        assertEquals(listOf(trip to lea), pushed.getValue("trip_member").map { it.str("trip_id") to it.str("user_id") })
        assertEquals(2, pushed.getValue("day").size)
        assertEquals("Léa", pushed.getValue("profile").single().str("name"))
        // Parents before children: the server's access rules need the trip first.
        assertEquals(listOf("profile", "trip", "trip_member", "day"), pushed.keys.toList())
        assertEquals(SyncState(signedIn = true, pending = 0), graph.sync.observe().first())
    }

    @Test
    fun aMediaRowGoesUpOnlyOnceItsFileIsUploaded() = runTest {
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade.of(GradeScale.Font, "7A")!!, null)
        graph.objectives.addMedia(objective, BetaType.Photo, "m1", "image/jpeg", 400_000, "media/m1.jpg")
        graph.sync.syncNow()

        assertEquals(null, pushed["media"], "the file isn't up yet")
        assertEquals("m1", pushed.getValue("beta_item").single().str("media_id"))
        assertEquals(1, graph.sync.observe().first().pending, "the photo still waits")

        // What MediaRepository does once Storage has the file.
        graph.db.mediaQueries.uploaded("m1")
        graph.db.mediaQueries.queuePush("m1")
        graph.sync.syncNow()

        val row = pushed.getValue("media").single()
        assertEquals(listOf(trip, lea, "image/jpeg"), listOf(row.str("trip_id"), row.str("owner_id"), row.str("mime")))
        assertEquals(null, row["upload_state"], "device-only columns stay on the phone")
        assertEquals(0, graph.sync.observe().first().pending)
    }

    @Test
    fun aDeletedPhotoLeavesTheUploadQueue() = runTest {
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade.of(GradeScale.Font, "7A")!!, null)
        graph.objectives.addMedia(objective, BetaType.Photo, "m1", "image/jpeg", 400_000, "media/m1.jpg")
        val q = graph.db.mediaQueries
        assertEquals(listOf("m1"), q.selectUploads(lea, Long.MAX_VALUE).executeAsList().map { it.id })

        graph.objectives.deleteBeta(graph.objectives.observeObjective(objective).first()!!.beta.single().id)

        assertEquals(emptyList(), q.selectUploads(lea, Long.MAX_VALUE).executeAsList())
        assertEquals(0L, q.countUnsent(lea).executeAsOne())
    }

    @Test
    fun crewMediaFromThePullIsOnTheServerUntilFetched() = runTest {
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade.of(GradeScale.Font, "7A")!!, null)
        graph.sync.syncNow()
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00",
            "media":[{"id":"m2","trip_id":"$trip","owner_id":"$tom","mime":"video/mp4","size_bytes":9000000,"created_at":1,"updated_at":1,"deleted_at":null}],
            "beta_item":[{"id":"b2","objective_id":"$objective","trip_id":"$trip","type":"video","media_id":"m2","url":null,"text":null,
                "duration_sec":42,"created_by":"$tom","created_at":1,"updated_at":1,"deleted_at":null},
                {"id":"b3","objective_id":"$objective","trip_id":"$trip","type":"photo","media_id":"m3","url":null,"text":null,
                "duration_sec":null,"created_by":"$tom","created_at":2,"updated_at":2,"deleted_at":null}]}"""
        graph.sync.syncNow()

        val beta = graph.objectives.observeObjective(objective).first()!!.beta
        assertEquals(listOf(BetaFile.OnServer, BetaFile.Uploading), beta.map { it.file })
        assertEquals(0, graph.sync.observe().first().pending, "a crewmate's media is never mine to send")
        graph.media.download("m2")
        assertEquals(BetaFile.Wanted, graph.objectives.observeObjective(objective).first()!!.beta.first().file)
        assertEquals(listOf("m2"), graph.db.mediaQueries.selectDownloads().executeAsList().map { it.id })
    }

    @Test
    fun savingATripOfflineFetchesAllItsBetaUnlessPaused() = runTest {
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade.of(GradeScale.Font, "7A")!!, null)
        graph.sync.syncNow()
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00",
            "media":[{"id":"m2","trip_id":"$trip","owner_id":"$tom","mime":"video/mp4","size_bytes":9000000,"created_at":1,"updated_at":1,"deleted_at":null}],
            "beta_item":[{"id":"b2","objective_id":"$objective","trip_id":"$trip","type":"video","media_id":"m2","url":null,"text":null,
                "duration_sec":42,"created_by":"$tom","created_at":1,"updated_at":1,"deleted_at":null}]}"""
        graph.sync.syncNow()
        val q = graph.db.mediaQueries
        fun downloads() = q.selectDownloads().executeAsList().map { it.id }
        /** What my phone tells the crew about its copy (member_offline.state). */
        fun told(): String? {
            q.reportOffline(lea, 1)
            return graph.db.tripQueries.selectCrew(trip).executeAsList().single { it.user_id == lea }.state
        }
        assertEquals(emptyList(), downloads(), "not saved offline: fetched only when tapped")

        graph.media.saveOffline(trip)
        assertEquals(listOf("m2"), downloads())
        assertEquals(TripOffline(saving = true, files = 1, bytes = 9_000_000, objectivesMissing = 1), graph.media.observeOffline().first()[trip])
        assertEquals("saving", told())
        graph.media.pauseOffline(trip, true)
        assertEquals(emptyList(), downloads())
        assertEquals("paused", told())

        q.downloaded("m2", "media/m2.mp4", 9_000_000)
        val saved = graph.media.observeOffline().first().getValue(trip)
        assertEquals(listOf(true, 1f, 0), listOf(saved.done, saved.fraction, saved.objectivesMissing))
        assertEquals(listOf(1 to 1), graph.media.observeOfflineObjectives(trip).first().map { it.files to it.savedFiles })

        // Settings → Storage. The objective isn't planned, so its file sits on the "" day.
        graph.media.pauseOffline(trip, false)
        assertEquals(listOf(StoredDay("", null, 1, 9_000_000, 0, 0)), graph.media.observeStorage().first().single().days)
        assertEquals(listOf("m2"), q.selectRemovable(trip, "").executeAsList().map { it.media_id })
        q.skipDay(trip, "")
        q.forgetFile("m2")
        assertEquals(emptyList(), downloads(), "a removed day stays off")
        assertEquals(1, graph.media.observeOffline().first().getValue(trip).skipped, "so Download comes back")
        assertEquals("partial", told(), "nothing more is coming")
        graph.media.saveOffline(trip)
        assertEquals(listOf("m2"), downloads(), "until Download")
        assertEquals("saving", told())

        q.downloaded("m2", "media/m2.mp4", 9_000_000)
        assertEquals(emptyList(), q.selectOrphans().executeAsList())
        graph.objectives.deleteBeta("b2")
        assertEquals(listOf("m2"), q.selectOrphans().executeAsList().map { it.media_id })
    }

    @Test
    fun theCrewSeesHowMuchOfTheTripIHoldOffline() = runTest {
        val trip = signedInWithATrip()
        val q = graph.db.mediaQueries
        suspend fun mine() = graph.trips.observeCrew(trip).first().single { it.person.id == lea }.offline?.fraction
        q.reportOffline(lea, 1)
        assertEquals(null, mine(), "not saved offline")

        graph.media.saveOffline(trip)
        q.reportOffline(lea, 2)
        assertEquals(1f, mine(), "no beta yet: nothing to fetch")
        graph.sync.syncNow()
        assertEquals(listOf(trip to 0L), pushed.getValue("member_offline").map { it.str("trip_id") to it.getValue("total_bytes").jsonPrimitive.long })

        graph.media.removeOffline(trip)
        q.reportOffline(lea, 3)
        assertEquals(null, mine())
    }

    @Test
    fun theWorkerHearsAboutUploadsMadeAfterSigningIn() = runTest {
        val work = graph.media.observeWork() // startSync asks once, at launch, signed out
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade.of(GradeScale.Font, "7A")!!, null)
        graph.objectives.addMedia(objective, BetaType.Photo, "m1", "image/jpeg", 400_000, "media/m1.jpg")

        assertEquals(1L, work.first())
    }

    @Test
    fun failedUploadsBackOffThenGiveUp() {
        assertEquals(listOf(30_000L, 60_000L, 120_000L, 240_000L, null), (1..5).map(::retryDelay))
    }

    @Test
    fun anEditSendsOnlyTheFieldThatChanged() = runTest {
        val trip = signedInWithATrip()
        graph.sync.syncNow()
        pushed.clear()

        graph.trips.rename(trip, "Font Easter 2", "Fontainebleau")
        assertEquals(1, graph.sync.observe().first().pending)
        graph.sync.syncNow()

        assertEquals(emptyMap(), pushed)
        assertEquals("trip?id=eq.$trip", edited.single().first)
        assertEquals(setOf("name", "updated_at"), edited.single().second.keys)
        assertEquals(0, graph.sync.observe().first().pending)
    }

    @Test
    fun pulledChangesLandWithoutBeingSentBackAndKeepMyPendingEdits() = runTest {
        val trip = signedInWithATrip()
        graph.sync.syncNow()
        graph.trips.rename(trip, "Mine", "Fontainebleau") // not pushed yet
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00",
            "trip":[{"id":"$trip","trip_id":"$trip","name":"Theirs","crag":"Bleau","start_date":"2026-04-17","end_date":"2026-04-18",
                "cover_media_id":null,"owner_id":"$lea","created_at":1,"updated_at":9,"deleted_at":null}],
            "trip_member":[{"trip_id":"$trip","user_id":"$tom","role":"member","color_index":2,"joined_at":4102444800000,"updated_at":5,"deleted_at":null}],
            "profile":[{"id":"$tom","name":"Tom","updated_at":5},{"id":"$lea","name":"Someone else","updated_at":5}]}"""
        pushed.clear()

        graph.sync.syncNow()

        val item = graph.trips.observeTrips().first().single()
        assertEquals("Mine", item.trip.name) // my edit is newer: it goes up, theirs doesn't overwrite it
        assertEquals("Bleau", item.trip.crag) // their edit to another field lands
        assertEquals(listOf("Léa", "Tom"), item.crew.map { it.name })
        assertEquals(emptyMap(), pushed) // nothing pulled is echoed back…
        assertEquals(listOf("trip?id=eq.$trip" to "Mine"), edited.map { it.first to it.second.str("name") }) // …only my rename goes up
    }

    @Test
    fun theStatusPillHearsAboutEditsAsTheyHappen() = runTest {
        val trip = signedInWithATrip()
        graph.sync.syncNow()
        val seen = mutableListOf<Int>()

        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                graph.sync.observe().map { it.pending }.distinctUntilChanged().take(2).collectIndexed { i, n ->
                    seen += n
                    if (i == 0) graph.trips.rename(trip, "Font Easter 2", "Fontainebleau") // while someone is watching
                }
            }
        }

        assertEquals(listOf(0, 1), seen)
    }

    @Test
    fun aRefusedEditIsDroppedInsteadOfBlockingTheRest() = runTest {
        val trip = signedInWithATrip()
        graph.sync.syncNow()
        graph.trips.rename(trip, "Font Easter 2", "Fontainebleau")
        refuseEdits = true

        graph.sync.syncNow() // doesn't throw

        assertEquals(0, graph.sync.observe().first().pending)
    }

    @Test
    fun aTripILeftLeavesThePhoneButMySendsStay() = runTest {
        val trip = signedInWithATrip()
        val objective = graph.objectives.add(trip, "La Joker", ClimbStyle.Boulder, Grade(GradeScale.Font, "7A"), null)
        graph.logs.log(objective, LogStyle.Sent)
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00"}"""
        graph.sync.syncNow() // pulled once: the phone knows the server has it

        pull = """{"trips":[],"cursor":"2026-11-20T10:05:00+00:00"}"""
        graph.sync.syncNow()

        assertEquals(emptyList(), graph.trips.observeTrips().first())
        assertEquals(listOf("La Joker"), graph.logs.observeLogbook().first().map { it.name })
        assertEquals(0, graph.sync.observe().first().pending) // forgetting isn't an edit to send
    }

    @Test
    fun aTripNotYetUploadedIsKeptEvenThoughTheServerDoesntListIt() = runTest {
        signedInWithATrip()
        graph.sync.syncNow()
        graph.trips.create("Magic Wood", "Averstal", LocalDate.parse("2026-07-01"), LocalDate.parse("2026-07-05"))

        graph.sync.syncNow()

        assertEquals(2, graph.trips.observeTrips().first().size)
    }

    /** Planned on day 1 and synced; then I move it to day 2 offline while Tom moves it to day 3. */
    private suspend fun twoMovesAtOnce(): Pair<String, List<String>> {
        val trip = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-19"))
        graph.account.signIn("lea@example.com", "secret")
        val objective = graph.objectives.add(trip, "Carnage", ClimbStyle.Boulder, Grade(GradeScale.Font, "7B+"), null)
        val days = graph.plan.observeDays(trip).first().map { it.id }
        graph.plan.place(objective, days[0], 0)
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00"}"""
        graph.sync.syncNow()

        graph.plan.place(objective, days[1], 0) // mine, not pushed yet
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:05:00+00:00",
            "trip_member":[{"trip_id":"$trip","user_id":"$tom","role":"member","color_index":2,"joined_at":4102444800000,"updated_at":5,"deleted_at":null}],
            "profile":[{"id":"$tom","name":"Tom","updated_at":5}],
            "plan_item":[{"objective_id":"$objective","trip_id":"$trip","day_id":"${days[2]}","order_key":"a","updated_at":1795000000000,
                "deleted_at":null,"updated_by":"$tom"}]}"""
        pushed.clear()
        edited.clear()
        graph.sync.syncNow()
        return trip to days
    }

    @Test
    fun twoMovesToDifferentDaysWaitForAChoice() = runTest {
        val (trip, days) = twoMovesAtOnce()

        val conflict = graph.plan.observeConflicts(trip).first().single()
        assertEquals("Carnage", conflict.name)
        assertEquals(LocalDate.parse("2026-04-18"), conflict.mine.date)
        assertEquals(LocalDate.parse("2026-04-19"), conflict.theirs.date)
        assertEquals("Tom", conflict.theirs.by?.name)
        assertEquals(days[1], graph.plan.observePlan(trip).first().single().dayId) // still mine on this phone
        assertEquals(null, pushed["plan_item"]) // and mine waits for the choice
    }

    @Test
    fun keepMineSendsMyMove() = runTest {
        val (trip, days) = twoMovesAtOnce()

        graph.plan.keepMine(graph.plan.observeConflicts(trip).first().single().objectiveId)
        graph.sync.syncNow()

        assertEquals(emptyList(), graph.plan.observeConflicts(trip).first())
        assertEquals(days[1], pushed.getValue("plan_item").single().str("day_id"))
    }

    @Test
    fun acceptTheirsTakesTheirMoveAndDropsMine() = runTest {
        val (trip, days) = twoMovesAtOnce()

        graph.plan.acceptTheirs(graph.plan.observeConflicts(trip).first().single().objectiveId)

        assertEquals(days[2], graph.plan.observePlan(trip).first().single().dayId)
        assertEquals(0, graph.sync.observe().first().pending)
    }

    @Test
    fun aReorderWithinTheSameDayIsNoConflict() = runTest {
        val trip = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-18"))
        graph.account.signIn("lea@example.com", "secret")
        val objective = graph.objectives.add(trip, "Carnage", ClimbStyle.Boulder, Grade(GradeScale.Font, "7B+"), null)
        val days = graph.plan.observeDays(trip).first().map { it.id }
        graph.plan.place(objective, days[0], 0)
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00"}"""
        graph.sync.syncNow()
        graph.plan.place(objective, days[1], 0)
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:05:00+00:00",
            "plan_item":[{"objective_id":"$objective","trip_id":"$trip","day_id":"${days[0]}","order_key":"b","updated_at":1795000000000,
                "deleted_at":null,"updated_by":"$tom"}]}"""

        graph.sync.syncNow()

        assertEquals(emptyList(), graph.plan.observeConflicts(trip).first())
        assertEquals(days[1], pushed.getValue("plan_item").last().str("day_id")) // mine goes up and wins
    }

    /** A plan item coming down: on [day], moved by [by]. */
    private fun planRow(trip: String, objective: String, day: String, by: String, cursor: String) =
        """{"trips":["$trip"],"cursor":"$cursor","plan_item":[{"objective_id":"$objective","trip_id":"$trip","day_id":"$day",
            "order_key":"z","updated_at":1795000000000,"deleted_at":null,"updated_by":"$by"}]}"""

    private suspend fun plannedAndSynced(): Triple<String, String, List<String>> {
        val trip = graph.trips.create("Font Easter", "Fontainebleau", LocalDate.parse("2026-04-17"), LocalDate.parse("2026-04-19"))
        graph.account.signIn("lea@example.com", "secret")
        val objective = graph.objectives.add(trip, "Carnage", ClimbStyle.Boulder, Grade(GradeScale.Font, "7B+"), null)
        val days = graph.plan.observeDays(trip).first().map { it.id }
        graph.plan.place(objective, days[0], 0)
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00"}"""
        graph.sync.syncNow()
        return Triple(trip, objective, days)
    }

    @Test
    fun theirMoveBeatsMyReorderWithinTheOldDay() = runTest {
        val (trip, objective, days) = plannedAndSynced()
        val other = graph.objectives.add(trip, "Other", ClimbStyle.Boulder, Grade(GradeScale.Font, "6A"), null)
        graph.plan.place(other, days[0], 0)
        graph.sync.syncNow()
        graph.plan.place(objective, days[0], 0) // I only reorder it within day 1
        pull = planRow(trip, objective, days[2], tom, "2026-11-20T10:05:00+00:00") // Tom moved it to day 3
        pushed.clear()

        graph.sync.syncNow()

        assertEquals(days[2], graph.plan.observePlan(trip).first().single { it.objectiveId == objective }.dayId)
        assertEquals(null, pushed["plan_item"]) // my reorder doesn't undo his move
        assertEquals(emptyList(), graph.plan.observeConflicts(trip).first())
    }

    @Test
    fun aConflictTheServerMovedPastIsDropped() = runTest {
        val (trip, objective, days) = plannedAndSynced()
        graph.plan.place(objective, days[1], 0) // mine: day 2
        pull = planRow(trip, objective, days[2], tom, "2026-11-20T10:05:00+00:00") // his: day 3
        graph.sync.syncNow()
        assertEquals(1, graph.plan.observeConflicts(trip).first().size)

        pull = planRow(trip, objective, days[0], tom, "2026-11-20T10:06:00+00:00") // he puts it back on day 1
        graph.sync.syncNow()

        assertEquals(emptyList(), graph.plan.observeConflicts(trip).first())
        assertEquals(days[1], pushed.getValue("plan_item").last().str("day_id")) // and mine goes up
    }

    @Test
    fun myOwnEarlierMoveComingBackIsNoConflict() = runTest {
        val (trip, objective, days) = plannedAndSynced()
        graph.plan.place(objective, days[2], 0)
        pull = planRow(trip, objective, days[1], lea, "2026-11-20T10:05:00+00:00") // my day-2 move, echoed in the overlap

        graph.sync.syncNow()

        assertEquals(emptyList(), graph.plan.observeConflicts(trip).first())
    }

    @Test
    fun aPulledRowThisAppCantReadIsSkippedInsteadOfCrashingTheScreens() = runTest {
        val trip = signedInWithATrip()
        graph.sync.syncNow()
        fun objective(id: String, scale: String, grade: String) = """{"id":"$id","trip_id":"$trip","name":"$id","style":"boulder",
            "grade_scale":"$scale","grade_value":"$grade","sector_id":null,"lat":null,"lng":null,"created_by":"$tom",
            "created_at":1,"updated_at":1,"deleted_at":null}"""
        val (good, badScale, badGrade) = listOf("00000000-0000-4000-8000-0000000000c1", "00000000-0000-4000-8000-0000000000c2", "00000000-0000-4000-8000-0000000000c3")
        pull = """{"trips":["$trip"],"cursor":"2026-11-20T10:00:00+00:00",
            "objective":[${objective(good, "Font", "7B+")},${objective(badScale, "font", "7B+")},${objective(badGrade, "Font", "9Z")}]}"""

        graph.sync.syncNow()

        assertEquals(listOf(good), graph.objectives.observeWishlist(trip).first().map { it.id })
    }

    @Test
    fun anUnplanSentAsAFieldEditStillSettlesThePlanBase() = runTest {
        val (trip, objective, _) = plannedAndSynced()
        graph.trips.changeDates(trip, LocalDate.parse("2026-04-18"), LocalDate.parse("2026-04-19")) // day 1 goes: unplanned by UPDATE

        graph.sync.syncNow()

        assertEquals(null, graph.db.syncQueries.selectPlanBase(objective).executeAsOneOrNull()) // a later move measures from the server's day
    }

    private fun JsonObject.str(key: String) = getValue(key).toString().trim('"')
}
