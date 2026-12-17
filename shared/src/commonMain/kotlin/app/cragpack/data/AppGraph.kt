package app.cragpack.data

import app.cash.sqldelight.db.SqlDriver
import app.cragpack.data.db.CragpackDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import app.cragpack.domain.invite.inviteToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Everything the app needs, built once per process by the platform entry point.
 * ponytail: hand-wired; add a DI library when wiring by hand gets painful.
 */
class AppGraph internal constructor(driver: SqlDriver, private val clock: Clock, supabase: Supabase?) {
    constructor(driver: SqlDriver) : this(driver, Clock.System, Supabase.fromConfig())

    val db = CragpackDb(driver)

    init {
        (outboxTriggers() + planBaseTriggers()).forEach { driver.execute(null, it, 0) }
    }

    /**
     * The person using this phone. Created on first launch, no account needed (D4). It becomes the
     * account's id on sign-in and a fresh local id on sign-out, so read it when you need it.
     */
    private val me = MutableStateFlow(
        db.userQueries.selectMe().executeAsOneOrNull()?.id
            ?: newId().also { val now = nowMillis(); db.userQueries.insertMe(it, now, now) },
    )
    val myId: String get() = me.value

    val trips = TripRepository(db, me, ::nowMillis)
    val objectives = ObjectiveRepository(db, me, ::nowMillis)
    val logs = LogRepository(db, me, ::nowMillis, ::today)
    val plan = PlanRepository(db, ::nowMillis)
    val gear = GearRepository(db, me, ::nowMillis)
    val settings = SettingsRepository(db)
    val account = AccountRepository(db, supabase, me, ::nowMillis)
    val sync = SyncRepository(db, driver, supabase, account, me)
    val invites = InviteRepository(supabase, account, sync)
    val crew = CrewRepository(supabase, account, sync)
    val media = MediaRepository(db, supabase, account, me, ::nowMillis)
    val export = DataExport(db, settings)

    /**
     * An invite link the phone opened the app with (Android App Links), waiting for the UI to show Join.
     * ponytail: iOS needs Universal Links (an associated domain, so the real domain and a paid Apple account);
     * until then iOS joins through Paste invite link.
     */
    val openedInvite = MutableStateFlow<String?>(null)

    fun openLink(url: String?) {
        url?.let(::inviteToken)?.let { openedInvite.value = it }
    }

    /**
     * Called once by the platform entry point: syncing runs for as long as the app process does, and the
     * transfer worker is started whenever there are files to move.
     */
    fun startSync() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sync.start(scope)
        scope.launch { media.reportOffline() }
        scope.launch {
            media.cleanUp()
            // Only when there's more to do (or the rule changed): the count also drops as the worker gets through it.
            var last: Triple<Boolean, Long, Boolean>? = null
            combine(account.observeSignedIn(), media.observeWork(), settings.observe().map { it.wifiOnly }.distinctUntilChanged(), ::Triple)
                .collect { now ->
                    val (signedIn, work, wifi) = now
                    val before = last
                    last = now
                    val restart = before != null && before.third != wifi
                    val more = before == null || work > before.second || signedIn != before.first
                    if (signedIn && work > 0 && (more || restart)) scheduleTransfers(this@AppGraph, wifi, restart = restart)
                }
        }
    }

    /** Moves files until nothing more does, then books the next retry (an upload's backoff, or a failed download a minute on). The platform's worker calls it. */
    suspend fun runTransfers() {
        val wifiOnly = settings.current().wifiOnly
        if (wifiOnly && !onUnmeteredNetwork()) return // the platform runs it again on Wi-Fi
        var pass = media.transferOnce()
        while (pass.moved) pass = media.transferOnce()
        val downloadRetry = if (pass.downloadFailed) nowMillis() + 60_000 else null
        listOfNotNull(media.nextRetryAt(), downloadRetry).minOrNull()
            ?.let { scheduleTransfers(this, wifiOnly, delayMs = maxOf(1_000, it - nowMillis())) }
    }

    fun today(): LocalDate = clock.todayIn(TimeZone.currentSystemDefault())

    /** Settings → Export my data: the file's name and its JSON. */
    fun exportFile(): Pair<String, ByteArray> = export.fileName(today()) to export.json(clock.now()).encodeToByteArray()

    private fun nowMillis() = clock.now().toEpochMilliseconds()
}

@OptIn(ExperimentalUuidApi::class)
internal fun newId(): String = Uuid.random().toString()
