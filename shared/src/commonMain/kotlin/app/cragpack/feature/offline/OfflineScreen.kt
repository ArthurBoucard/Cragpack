package app.cragpack.feature.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.MediaRepository
import app.cragpack.data.OfflineObjective
import app.cragpack.data.TripOffline
import app.cragpack.data.freeBytes
import app.cragpack.data.onUnmeteredNetwork
import app.cragpack.data.scheduleTransfers
import app.cragpack.designsystem.component.BigNumber
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtSwitchRow
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.GradeTag
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.NoticeRow
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.component.SegmentedProgress
import app.cragpack.designsystem.component.StatusTag
import app.cragpack.designsystem.component.SyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.settings.formatBytes
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.feature.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Why a trip's files can't download right now, when they can't. */
sealed interface SaveHold {
    data object Wifi : SaveHold
    /** [needed] more bytes must be freed for the rest to fit. */
    data class StorageFull(val needed: Long) : SaveHold
}

/**
 * Checked again every few seconds while a screen shows it: the network and free space change under us.
 * ponytail: polling, not network and storage callbacks; the worker itself waits on the platform's constraints.
 */
internal fun AppGraph.saveHold(offline: TripOffline): SaveHold? {
    if (offline.done) return null
    if (settings.current().wifiOnly && !onUnmeteredNetwork()) return SaveHold.Wifi
    val needed = (offline.bytes - offline.savedBytes) - (freeBytes() - MediaRepository.KEEP_FREE)
    return if (needed > 0) SaveHold.StorageFull(needed) else null
}

internal val everyFewSeconds: Flow<Unit> = flow { while (true) { emit(Unit); delay(5_000) } }

/**
 * What the pill says inside a trip saved offline (design rule 5): edits waiting to sync come first, then
 * Paused (by the user, or held for Wi-Fi or space: design 18), Saving N% while files are coming, else how many
 * objectives have all their files.
 */
internal fun SyncStatus.inTrip(offline: TripOffline?, objectives: Int, hold: SaveHold?): SyncStatus = when {
    this is SyncStatus.Pending || this == SyncStatus.OnThisPhone || offline?.saving != true -> this
    offline.paused || (!offline.done && hold != null) -> SyncStatus.Paused
    !offline.done -> SyncStatus.Saving((offline.fraction * 100).toInt())
    else -> SyncStatus.Saved(objectives - offline.objectivesMissing, objectives)
}

data class OfflineUi(val offline: TripOffline, val objectives: List<OfflineObjective>, val wifiOnly: Boolean, val hold: SaveHold?)

class OfflineViewModel(private val graph: AppGraph, private val tripId: String) : ViewModel() {
    private var wasFull = false

    val state = combine(
        graph.media.observeOffline().map { it[tripId] ?: TripOffline() },
        graph.media.observeOfflineObjectives(tripId),
        graph.settings.observe().map { it.wifiOnly },
        everyFewSeconds,
    ) { offline, objectives, wifiOnly, _ ->
        val hold = graph.saveHold(offline)
        // Back from freeing space: the worker skipped what didn't fit, so it goes again by itself.
        if (wasFull && hold !is SaveHold.StorageFull) retryAll()
        wasFull = hold is SaveHold.StorageFull
        OfflineUi(offline, objectives, wifiOnly, hold)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun pause(paused: Boolean) = viewModelScope.launch(Dispatchers.IO) { graph.media.pauseOffline(tripId, paused) }

    /** Brings back the days removed in Storage. */
    fun download() = viewModelScope.launch(Dispatchers.IO) { graph.media.saveOffline(tripId) }

    fun setWifiOnly(on: Boolean) = viewModelScope.launch(Dispatchers.IO) { graph.settings.setWifiOnly(on) }

    /** After freeing space: the worker skipped what didn't fit, so start it again. */
    fun retryAll() = scheduleTransfers(graph, graph.settings.current().wifiOnly, restart = true)
}

/** Saving offline (11) and its storage-full state (18). */
@Composable
fun OfflineScreen(vm: OfflineViewModel, onBack: () -> Unit, onFreeUp: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val state = ui ?: return
    val (offline, objectives, wifiOnly, hold) = state
    val objectivesSaved = objectives.count { it.savedFiles >= it.files }
    CompositionLocalProvider(LocalSyncStatus provides LocalSyncStatus.current.inTrip(offline, objectives.size, hold)) {
        CtScreen(
            dock = {
                when {
                    offline.done && offline.skipped > 0 -> CtaDock("Download", LucideIcon.Download, { vm.download() })
                    offline.done -> Unit
                    hold is SaveHold.StorageFull -> CtaDock("Retry all", LucideIcon.RefreshCw, vm::retryAll)
                    offline.paused -> CtaDock("Resume", LucideIcon.Play, { vm.pause(false) })
                    else -> CtaDock("Pause", LucideIcon.Pause, { vm.pause(true) })
                }
            },
        ) { bottom ->
            LazyColumn(
                contentPadding = PaddingValues(start = SizeTokens.edge, end = SizeTokens.edge, bottom = bottom.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
            ) {
                item {
                    TopBar(
                        leading = { CtIconButton(LucideIcon.ChevronLeft, "Back", onBack) },
                        center = { SyncStatusPill(LocalSyncStatus.current) },
                    )
                }
                item { CtText("Offline", Modifier.padding(top = 24.dp, bottom = 8.dp, start = 4.dp), style = CragpackTheme.type.h1) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BigNumber("${(offline.fraction * 100).toInt()}%", xl = true)
                        SegmentedProgress(offline.fraction, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        val (saved, unit) = formatBytes(offline.savedBytes).split(" ")
                        BigNumber(saved, "$unit of ${formatBytes(offline.bytes)}")
                        BigNumber("$objectivesSaved", "of ${objectives.size} ${if (objectives.size == 1) "objective" else "objectives"}")
                    }
                }
                when (hold) {
                    is SaveHold.StorageFull -> item {
                        NoticeRow("Phone storage full · ${formatBytes(hold.needed)} more needed", icon = LucideIcon.HardDrive, actionLabel = "Free up", onAction = onFreeUp)
                    }
                    SaveHold.Wifi -> if (!offline.paused) item { NoticeRow("Waiting for Wi-Fi", icon = LucideIcon.Wifi) }
                    null -> Unit
                }
                item { CtSwitchRow("Wi-Fi only", wifiOnly, { vm.setWifiOnly(it) }) }
                item { SectionHeader("Objectives", Modifier.padding(top = 12.dp), count = objectives.size) }
                items(objectives, key = { it.id }) { o ->
                    ListRow(
                        o.name,
                        meta = if (o.files == 0) "No files" else "${o.files} ${if (o.files == 1) "file" else "files"}",
                        leading = { GradeTag(o.grade.text(), o.grade.band) },
                        trailing = {
                            when {
                                o.savedFiles >= o.files -> StatusTag("Saved", dot = 1f)
                                o.savedFiles > 0 -> SegmentedProgress(o.savedFiles.toFloat() / o.files, Modifier.width(72.dp))
                                offline.done -> StatusTag("Not saved", dot = 0f, todo = true)
                                else -> CtText("Queued", color = CragpackTheme.colors.ink2, maxLines = 1)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** A trip's Save offline on its card: Saved, Saving N% (its ring filling up) or Paused (dashed). */
@Composable
fun OfflineTag(offline: TripOffline, modifier: Modifier = Modifier) = when {
    offline.done -> StatusTag("Saved", modifier, dot = if (offline.skipped > 0) 0.5f else 1f)
    offline.paused -> StatusTag("Paused", modifier, todo = true)
    else -> StatusTag("Saving ${(offline.fraction * 100).toInt()}%", modifier, dot = offline.fraction, saving = true)
}
