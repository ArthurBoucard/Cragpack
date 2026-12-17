package app.cragpack.feature.plan

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.Objective
import app.cragpack.data.PlanDay
import app.cragpack.designsystem.component.AvatarSize
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.CtBottomSheet
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.component.CtIcon
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtRadioRow
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.DayTab
import app.cragpack.designsystem.component.DayTabs
import app.cragpack.designsystem.component.GradeChip
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.dropSlot
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.component.TrayPick
import app.cragpack.designsystem.component.TrayPanel
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.IconTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatWeekday
import app.cragpack.domain.format.weekdayName
import app.cragpack.feature.text
import app.cragpack.feature.wishlist.SentMark
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableColumn

data class PlanUi(val days: List<PlanDay>, val byDay: Map<String, List<Objective>>, val unplanned: List<Objective>)

class PlanViewModel(private val graph: AppGraph, tripId: String) : ViewModel() {
    val today = graph.today()

    /** null while loading. */
    val state = combine(
        graph.plan.observeDays(tripId),
        graph.plan.observePlan(tripId),
        graph.objectives.observeWishlist(tripId),
    ) { days, plan, wishlist ->
        val byId = wishlist.associateBy { it.id }
        val planned = plan.mapNotNull { p -> byId[p.objectiveId]?.let { p.dayId to it } }
        PlanUi(
            days,
            planned.groupBy({ it.first }, { it.second }),
            wishlist.filter { o -> plan.none { it.objectiveId == o.id } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The selected day tab; null = today's day, or the first. */
    var selectedDay by mutableStateOf<String?>(null)

    /** The objective whose "Plan for" sheet is open. */
    var moving by mutableStateOf<Objective?>(null)

    fun selected(days: List<PlanDay>): PlanDay? =
        days.firstOrNull { it.id == selectedDay } ?: days.firstOrNull { it.date == today } ?: days.firstOrNull()

    /** Adds to the end of [dayId], or moves there from another day. */
    fun add(objectiveId: String, dayId: String) = write { graph.plan.place(objectiveId, dayId, Int.MAX_VALUE) }

    fun reorder(objectiveId: String, dayId: String, to: Int) = write { graph.plan.place(objectiveId, dayId, to) }

    fun unplan(objectiveId: String) = write { graph.plan.unplan(objectiveId) }

    private fun write(block: () -> Unit) = viewModelScope.launch(Dispatchers.IO) { block() }
}

@Composable
internal fun dayLabel(d: PlanDay) = formatWeekday(d.date) to when {
    d.isRest -> stringResource(Res.string.rest)
    d.sector != null -> d.sector.name
    else -> "–"
}

/** The Plan tab (04). Draw [PlanMoveSheet] in the screen overlay. */
@Composable
fun PlanTab(vm: PlanViewModel, bottom: PaddingValues, onBack: () -> Unit, onEditDay: (String) -> Unit, onOpen: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val state = ui ?: return
    val day = vm.selected(state.days) ?: return
    val items = state.byDay[day.id].orEmpty()
    val bottomPad = bottom.calculateBottomPadding()
    val density = LocalDensity.current
    var trayHeight by remember { mutableStateOf(0.dp) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = SizeTokens.edge)) {
                TopBar(
                    leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                    trailing = { CtIconButton(LucideIcon.NotebookPen, stringResource(Res.string.edit_day), { onEditDay(day.id) }) },
                )
                CtText(stringResource(Res.string.plan_title), Modifier.padding(top = 24.dp, start = 4.dp, end = 4.dp, bottom = 14.dp), style = CragpackTheme.type.h1)
            }
            DayTabs(
                state.days.map { d ->
                    DayTab(weekdayName(d.date), "${d.date.day}", if (d.isRest) stringResource(Res.string.rest) else d.sector?.name, today = d.date == vm.today)
                },
                state.days.indexOf(day),
                { vm.selectedDay = state.days[it].id },
            )
            Column(Modifier.padding(start = SizeTokens.edge, end = SizeTokens.edge, top = 22.dp)) {
                // The day's sector as the section; Edit day (top right) sets it. Rule 2: dashed = not done yet.
                val sector = day.sector
                val title = if (day.isRest) stringResource(Res.string.rest_day) else sector?.name
                if (title == null) {
                    EmptyState(stringResource(Res.string.plan_no_sector), Modifier.fillMaxWidth()) { CtButton(stringResource(Res.string.edit_day), { onEditDay(day.id) }, icon = LucideIcon.NotebookPen) }
                } else {
                    SectionHeader(title, count = items.size.takeIf { it > 0 })
                }
                val line = if (day.isRest) sector?.name else sector?.approach
                if (!line.isNullOrBlank()) CtText(line, Modifier.padding(top = 10.dp), color = CragpackTheme.colors.ink2)
                if (day.notes.isNotBlank()) CtText(day.notes, Modifier.padding(top = 10.dp))
                if (items.isEmpty()) {
                    CtText(
                        stringResource(if (state.unplanned.isEmpty()) Res.string.plan_empty_add_projects else Res.string.plan_empty_tap),
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp),
                        color = CragpackTheme.colors.ink2,
                        textAlign = TextAlign.Center,
                    )
                }
                // The list updates at once while the database catches up, so a dropped row doesn't jump back.
                var local by remember(items) { mutableStateOf(items) }
                ReorderableColumn(
                    local,
                    onSettle = { from, to ->
                        val moved = local[from]
                        local = local.toMutableList().apply { add(to, removeAt(from)) }
                        vm.reorder(moved.id, day.id, to)
                    },
                ) { index, o, dragging ->
                    key(o.id) {
                        // The lifted row's offset from its own place, to draw the slot it will drop into.
                        var place by remember { mutableFloatStateOf(0f) }
                        var shown by remember { mutableFloatStateOf(0f) }
                        var height by remember { mutableFloatStateOf(1f) }
                        // ponytail: assumes rows of equal height (plan rows have no meta line); measure each row if that changes.
                        val slot = { ((shown - place) / height).roundToInt().coerceIn(-index, local.lastIndex - index) * height }
                        ReorderableItem(
                            Modifier
                                .onGloballyPositioned { place = it.positionInRoot().y; height = it.size.height.toFloat().coerceAtLeast(1f) }
                                .then(if (dragging) Modifier.dropSlot(slot) else Modifier),
                        ) {
                            ListRow(
                                o.name,
                                Modifier.onGloballyPositioned { shown = it.positionInRoot().y },
                                onClick = { onOpen(o.id) },
                                onLongClick = { vm.moving = o },
                                lifted = dragging,
                                leading = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(32.dp, SizeTokens.tapSm).draggableHandle(), contentAlignment = Alignment.CenterStart) {
                                            CtIcon(LucideIcon.GripVertical, stringResource(Res.string.plan_reorder, o.name), size = IconTokens.sizeSm, tint = CragpackTheme.colors.ink2)
                                        }
                                        GradeChip(o.grade.text(), o.grade.band)
                                    }
                                },
                                trailing = {
                                    if (o.sent) SentMark()
                                    else if (o.wanters.isNotEmpty()) AvatarStack(o.wanters.map { it.name to it.colorIndex }, size = AvatarSize.Sm)
                                },
                                meta = null,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(bottomPad + if (state.unplanned.isEmpty()) 0.dp else trayHeight))
            }
        }
        if (state.unplanned.isNotEmpty()) {
            TrayPanel(stringResource(Res.string.plan_unplanned), state.unplanned.size, Modifier.align(Alignment.BottomStart).padding(start = SizeTokens.edge, end = SizeTokens.edge, bottom = bottomPad)
                .onSizeChanged { trayHeight = with(density) { it.height.toDp() } }) {
                items(state.unplanned, key = { it.id }) { o -> TrayPick(o.name, o.grade.text(), o.grade.band, { vm.add(o.id, day.id) }) }
            }
        }
    }
}

/** Long-press on a planned objective: move it to another day, or take it off the plan. */
@Composable
fun BoxScope.PlanMoveSheet(vm: PlanViewModel) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val o = vm.moving
    val days = ui?.days.orEmpty()
    val current = ui?.byDay?.entries?.firstOrNull { (_, list) -> list.any { it.id == o?.id } }?.key
    CtBottomSheet(visible = o != null, title = o?.name.orEmpty(), onDismiss = { vm.moving = null }) {
        if (o == null) return@CtBottomSheet
        days.forEach { d ->
            val (date, sector) = dayLabel(d)
            CtRadioRow("$date · $sector", selected = d.id == current, onClick = { vm.add(o.id, d.id); vm.moving = null })
        }
        CtRadioRow(stringResource(Res.string.not_planned), selected = current == null, onClick = { vm.unplan(o.id); vm.moving = null })
    }
}
