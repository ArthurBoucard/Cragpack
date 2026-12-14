package app.cragpack.feature.trip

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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** [betaLeavingSoon]: the trip is over and the server deletes its beta files at the end of the week. */
data class TripUi(val detail: TripDetail, val timing: TripTiming, val today: PlannedDay?, val betaLeavingSoon: Boolean = false)

class TripViewModel(graph: AppGraph, tripId: String) : ViewModel() {
    private val todayDate = graph.today()

    /** null while loading. */
    val state = combine(graph.trips.observeTrip(tripId), graph.trips.observeDay(tripId, todayDate)) { detail, day ->
        detail?.let { TripUi(it, it.trip.timing(todayDate), day, it.trip.betaLeavingSoon(todayDate)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val tabs = listOf(
    "Trip" to LucideIcon.Crag,
    "Projects" to LucideIcon.Star,
    "Plan" to LucideIcon.Calendar,
    "Gear" to LucideIcon.Quickdraw,
    "Log" to LucideIcon.NotebookPen,
)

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
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    CtScreen(
        statusBarStrip = tab != 0,
        dock = { TabDock(tabs, tab, { tab = it }) },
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
                Overview(state, bottom.calculateBottomPadding(), onBack, onSettings, onCrew, onInvite, onTab = { tab = it })
            }
            1 -> WishlistTab(wishlist, bottom, onBack, onAddObjective, onOpenObjective)
            2 -> PlanTab(plan, bottom, onBack, onEditDay, onOpenObjective)
            3 -> GearTab(gear, bottom, onBack)
            4 -> TripLogTab(log, bottom, onBack, onOpenObjective)
        }
    }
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
) {
    val (trip, crew, stats) = ui.detail
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
        PhotoSurface(
            Modifier.fillMaxWidth(),
            RoundedCornerShape(bottomStart = RadiusTokens.lg, bottomEnd = RadiusTokens.lg),
            imagePath = trip.coverPath?.let(MediaFiles::absolute),
            seed = trip.id,
        ) {
            Column(Modifier.padding(start = SizeTokens.edge, end = SizeTokens.edge, bottom = SizeTokens.edge)) {
                TopBar(
                    leading = { CtIconButton(LucideIcon.ChevronLeft, "Back", onBack) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                    trailing = { CtIconButton(LucideIcon.EllipsisVertical, "Trip settings", onSettings) },
                )
                Spacer(Modifier.height(32.dp))
                if (ui.timing is TripTiming.Now) NowBadge("Now · day ${ui.timing.day}/${ui.timing.days}", Modifier.padding(bottom = 10.dp))
                CtText(trip.name, style = CragpackTheme.type.titleXl)
                val place = listOf(trip.crag, formatDateRange(trip.start, trip.end)).filter { it.isNotBlank() }.joinToString(" · ")
                CtText(place, Modifier.padding(top = 4.dp, bottom = 12.dp), color = CragpackTheme.colors.ink2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarStack(crew.map { it.name to it.colorIndex }, onClick = onCrew)
                    CtIconButton(LucideIcon.Plus, "Invite", onInvite, style = CtIconButtonStyle.Todo)
                }
            }
        }
        Column(Modifier.padding(horizontal = SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
            SectionHeader("Sent", Modifier.padding(top = 6.dp), note = "objectives with a send")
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
                    is TripTiming.Now -> "Today" to when {
                        today?.isRest == true -> "Rest"
                        else -> today?.sector ?: "Not planned"
                    }
                    is TripTiming.Upcoming -> "Starts in" to if (t.inDays == 1) "1 day" else "${t.inDays} days"
                    TripTiming.Past -> "Trip" to "${trip.days} days"
                }
                val planned = today?.takeIf { ui.timing is TripTiming.Now && !it.isRest && it.sector != null }?.planned
                StatTile(label, value, Modifier.weight(1f), line = planned?.let { "$it planned" }, onClick = { onTab(2) })
                StatTile(
                    "Projects", "${stats.objectives}", Modifier.weight(1f),
                    line = if (stats.objectives > 0) "${stats.unplanned} unplanned" else null,
                    onClick = { onTab(1) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                val missing = stats.gear - stats.gearCovered
                StatTile(
                    "Gear", if (stats.gear == 0) "0" else "${stats.gearCovered}/${stats.gear}", Modifier.weight(1f),
                    line = when {
                        stats.gear == 0 -> null
                        missing == 0 -> "All covered"
                        else -> stats.gearShortName?.let { "$it missing" } ?: "$missing missing"
                    },
                    todo = missing > 0,
                    onClick = { onTab(3) },
                )
                // ponytail: "saved offline", MB and the Download action arrive with the offline pack (Phase 3).
                StatTile("Beta", "${stats.beta}", Modifier.weight(1f), line = "videos, photos & notes")
            }
            if (ui.betaLeavingSoon && stats.beta > 0) {
                NoticeRow("Beta photos and videos leave the server after ${formatDayShort(trip.betaKeptUntil)}. Save the trip offline to keep them.")
            }
            Spacer(Modifier.height(bottom))
        }
    }
}
