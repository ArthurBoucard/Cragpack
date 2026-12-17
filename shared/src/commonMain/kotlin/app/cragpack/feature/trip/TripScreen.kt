package app.cragpack.feature.trip

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.feature.plan.ConflictSheet
import app.cragpack.feature.plan.ConflictViewModel
import androidx.compose.ui.Alignment
import app.cragpack.designsystem.component.CtIconButtonStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.MediaFiles
import app.cragpack.data.PlannedDay
import app.cragpack.data.TripDetail
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.LightStatusBarIcons
import app.cragpack.designsystem.component.NowBadge
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.NoticeRow
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.component.SegmentedProgress
import app.cragpack.designsystem.component.StatTile
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TabDock
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDateRange
import app.cragpack.domain.format.formatDayShort
import app.cragpack.domain.trip.TripTiming
import app.cragpack.domain.trip.timing
import app.cragpack.feature.gear.GearSheets
import app.cragpack.feature.gear.GearTab
import app.cragpack.feature.gear.GearViewModel
import app.cragpack.feature.plan.PlanMoveSheet
import app.cragpack.feature.plan.PlanTab
import app.cragpack.feature.plan.PlanViewModel
import app.cragpack.feature.triplog.TripLogTab
import app.cragpack.feature.triplog.TripLogViewModel
import app.cragpack.feature.wishlist.WishlistFilterSheet
import app.cragpack.feature.wishlist.WishlistTab
import app.cragpack.feature.wishlist.WishlistViewModel
import androidx.compose.runtime.CompositionLocalProvider
import app.cragpack.data.TripOffline
import app.cragpack.domain.settings.formatBytes
import app.cragpack.feature.offline.SaveHold
import app.cragpack.feature.offline.everyFewSeconds
import app.cragpack.feature.offline.inTrip
import app.cragpack.feature.offline.saveHold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** [betaLeavingSoon]: the trip is over and the server deletes its beta files at the end of the week. */
data class TripUi(
    val detail: TripDetail,
    val timing: TripTiming,
    val today: PlannedDay?,
    val betaLeavingSoon: Boolean = false,
    val offline: TripOffline = TripOffline(),
    val hold: SaveHold? = null,
)

class TripViewModel(private val graph: AppGraph, private val tripId: String) : ViewModel() {
    private val todayDate = graph.today()

    /** null while loading. */
    val state = combine(
        graph.trips.observeTrip(tripId),
        graph.trips.observeDay(tripId, todayDate),
        graph.media.observeOffline().map { it[tripId] ?: TripOffline() },
        everyFewSeconds,
    ) { detail, day, offline, _ ->
        detail?.let { TripUi(it, it.trip.timing(todayDate), day, it.trip.betaLeavingSoon(todayDate), offline, graph.saveHold(offline)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The Beta tile's Download: Save offline goes on, and its screen opens. */
    fun saveOffline() = viewModelScope.launch(Dispatchers.IO) { graph.media.saveOffline(tripId) }
}


/** Inside a trip: the 5-tab dock. Screen 02 is the Trip tab. */
@Composable
fun TripScreen(
    vm: TripViewModel,
    wishlist: WishlistViewModel,
    log: TripLogViewModel,
    plan: PlanViewModel,
    gear: GearViewModel,
    conflicts: ConflictViewModel,
    onBack: () -> Unit,
    onAddObjective: () -> Unit,
    onOpenObjective: (String) -> Unit,
    onEditDay: (String) -> Unit,
    onSettings: () -> Unit,
    onCrew: () -> Unit,
    onInvite: () -> Unit,
    onOffline: () -> Unit,
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val status = LocalSyncStatus.current.let { s -> ui?.let { s.inTrip(it.offline, it.detail.stats.objectives, it.hold) } ?: s }
    CompositionLocalProvider(LocalSyncStatus provides status) { CtScreen(
        statusBarStrip = tab != 0,
        dock = {
            val tabs = listOf(
                stringResource(Res.string.tab_trip) to LucideIcon.Crag,
                stringResource(Res.string.tab_projects) to LucideIcon.Star,
                stringResource(Res.string.tab_plan) to LucideIcon.Calendar,
                stringResource(Res.string.tab_gear) to LucideIcon.Quickdraw,
                stringResource(Res.string.tab_log) to LucideIcon.NotebookPen,
            )
            TabDock(tabs, tab, { tab = it })
        },
        overlay = {
            if (tab == 1) WishlistFilterSheet(wishlist)
            if (tab == 2) PlanMoveSheet(plan)
            if (tab == 3) GearSheets(gear)
            ConflictSheet(conflicts)
        },
    ) { bottom ->
        val state = ui ?: return@CtScreen
        when (tab) {
            0 -> {
                LightStatusBarIcons()
                Overview(
                    state, bottom.calculateBottomPadding(), onBack, onSettings, onCrew, onInvite, onTab = { tab = it },
                    onOffline = onOffline, onDownload = { vm.saveOffline(); onOffline() },
                )
            }
            1 -> WishlistTab(wishlist, bottom, onBack, onAddObjective, onOpenObjective)
            2 -> PlanTab(plan, bottom, onBack, onEditDay, onOpenObjective)
            3 -> GearTab(gear, bottom, onBack)
            4 -> TripLogTab(log, bottom, onBack, onOpenObjective)
        }
    } }
}

@Composable
private fun Overview(
    ui: TripUi,
    bottom: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onCrew: () -> Unit,
    onInvite: () -> Unit,
    onTab: (Int) -> Unit,
    onOffline: () -> Unit,
    onDownload: () -> Unit,
) {
    val (trip, crew, stats) = ui.detail
    val offline = ui.offline
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
        PhotoSurface(
            Modifier.fillMaxWidth(),
            RoundedCornerShape(bottomStart = RadiusTokens.lg, bottomEnd = RadiusTokens.lg),
            imagePath = trip.coverPath?.let(MediaFiles::absolute),
            seed = trip.id,
        ) {
            Column(Modifier.padding(start = SizeTokens.edge, end = SizeTokens.edge, bottom = SizeTokens.edge)) {
                TopBar(
                    leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                    trailing = { CtIconButton(LucideIcon.EllipsisVertical, stringResource(Res.string.trip_settings), onSettings) },
                )
                Spacer(Modifier.height(32.dp))
                if (ui.timing is TripTiming.Now) NowBadge(stringResource(Res.string.trips_now_day, ui.timing.day, ui.timing.days), Modifier.padding(bottom = 10.dp))
                CtText(trip.name, style = CragpackTheme.type.titleXl)
                val place = listOf(trip.crag, formatDateRange(trip.start, trip.end)).filter { it.isNotBlank() }.joinToString(" · ")
                CtText(place, Modifier.padding(top = 4.dp, bottom = 12.dp), color = CragpackTheme.colors.ink2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarStack(crew.map { it.name to it.colorIndex }, onClick = onCrew)
                    CtIconButton(LucideIcon.Plus, stringResource(Res.string.trip_invite), onInvite, style = CtIconButtonStyle.Todo)
                }
            }
        }
        Column(Modifier.padding(horizontal = SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
            SectionHeader(stringResource(Res.string.trip_sent), Modifier.padding(top = 6.dp))
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row {
                    CtText("${stats.sent}", style = CragpackTheme.type.bigXl, maxLines = 1)
                    CtText("/${stats.objectives}", style = CragpackTheme.type.bigXl, color = CragpackTheme.colors.ink2, maxLines = 1)
                }
                SegmentedProgress(if (stats.objectives == 0) 0f else stats.sent.toFloat() / stats.objectives, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                val today = ui.today
                val (label, value) = when (val t = ui.timing) {
                    is TripTiming.Now -> stringResource(Res.string.trip_today) to when {
                        today?.isRest == true -> stringResource(Res.string.rest)
                        else -> today?.sector ?: stringResource(Res.string.not_planned)
                    }
                    is TripTiming.Upcoming -> stringResource(Res.string.trip_starts_in) to pluralStringResource(Res.plurals.days_count, t.inDays, t.inDays)
                    TripTiming.Past -> stringResource(Res.string.tab_trip) to pluralStringResource(Res.plurals.days_count, trip.days, trip.days)
                }
                val planned = today?.takeIf { ui.timing is TripTiming.Now && !it.isRest && it.sector != null }?.planned
                StatTile(label, value, Modifier.weight(1f), line = planned?.let { stringResource(Res.string.trip_planned, it) }, onClick = { onTab(2) })
                StatTile(
                    stringResource(Res.string.trip_projects), "${stats.objectives}", Modifier.weight(1f),
                    line = when {
                        offline.saving && stats.objectives > 0 -> stringResource(Res.string.trip_saved_offline, stats.objectives - offline.objectivesMissing)
                        stats.objectives > 0 -> stringResource(Res.string.trip_unplanned, stats.unplanned)
                        else -> null
                    },
                    onClick = { onTab(1) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                val missing = stats.gear - stats.gearCovered
                StatTile(
                    stringResource(Res.string.trip_gear), if (stats.gear == 0) "0" else "${stats.gearCovered}/${stats.gear}", Modifier.weight(1f),
                    line = when {
                        stats.gear == 0 -> null
                        missing == 0 -> stringResource(Res.string.trip_all_covered)
                        else -> stringResource(Res.string.trip_missing, stats.gearShortName ?: "$missing")
                    },
                    todo = missing > 0,
                    onClick = { onTab(3) },
                )
                // Files to save: their size, and Download until the trip is saved offline (then the tile opens its progress),
                // or again while days removed in Storage are missing.
                val size = formatBytes(offline.bytes).split(" ")
                StatTile(
                    stringResource(Res.string.trip_beta), if (offline.files > 0) size[0] else "${stats.beta}", Modifier.weight(1f),
                    unit = size[1].takeIf { offline.files > 0 },
                    line = if (offline.files > 0) pluralStringResource(Res.plurals.trip_beta_files, offline.files, offline.files) else stringResource(Res.string.trip_beta_kinds),
                    onClick = onOffline.takeIf { offline.saving },
                    action = { if (!offline.saving || offline.skipped > 0) CtIconButton(LucideIcon.Download, stringResource(Res.string.trip_save_offline), onDownload) },
                )
            }
            if (ui.betaLeavingSoon && stats.beta > 0) {
                NoticeRow(stringResource(Res.string.trip_beta_leaving, formatDayShort(trip.betaKeptUntil)))
            }
            Spacer(Modifier.height(bottom))
        }
    }
}
