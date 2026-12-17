package app.cragpack.feature.gear

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.feature.label
import app.cragpack.feature.defaultName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.GearItem
import app.cragpack.data.PlanDay
import app.cragpack.designsystem.component.AvatarSize
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.ChipRow
import app.cragpack.designsystem.component.CtSegmented
import app.cragpack.designsystem.component.CtBottomSheet
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtChip
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtIconButtonStyle
import app.cragpack.designsystem.component.CtOption
import app.cragpack.designsystem.component.CtStepperRow
import app.cragpack.designsystem.component.CtSwitchRow
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtTextField
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.component.GearTag
import app.cragpack.designsystem.component.pegboard
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatWeekday
import app.cragpack.domain.gear.GearKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GearUi(val items: List<GearItem>, val days: List<PlanDay>) {
    /** Filter chips: only days that have gear of their own, by date. */
    val filterDays: List<PlanDay> get() = days.filter { d -> items.any { it.dayId == d.id } }
}

/**
 * What a filter shows: everything for the whole trip (null), or one day's own items plus the
 * whole-trip ones, i.e. everything to pack that day.
 */
internal fun GearUi.shown(dayId: String?): List<GearItem> =
    if (dayId == null) items else items.filter { it.dayId == null || it.dayId == dayId }

/** "11/12 covered by 5 climbers": pieces, like the tags; extra pieces don't cover another item. */
internal data class Coverage(val covered: Int, val needed: Int, val climbers: Int)

internal fun coverage(items: List<GearItem>) = Coverage(
    covered = items.sumOf { minOf(it.claimed, it.needed) },
    needed = items.sumOf { it.needed },
    climbers = items.flatMap { it.bringers }.map { it.person.id }.distinct().size,
)

@Composable
private fun Coverage.text() =
    if (climbers == 0) stringResource(Res.string.gear_covered, covered, needed)
    else pluralStringResource(Res.plurals.gear_covered_by, climbers, covered, needed, climbers)

sealed interface GearSheet {
    data object Add : GearSheet
    data class Item(val id: String) : GearSheet
}

class GearViewModel(private val graph: AppGraph, private val tripId: String) : ViewModel() {
    /** null while loading. */
    val state = combine(graph.gear.observeGear(tripId), graph.plan.observeDays(tripId), ::GearUi)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The day filter; null = whole trip. */
    var dayFilter by mutableStateOf<String?>(null)
    var sheet by mutableStateOf<GearSheet?>(null)

    fun add(kind: GearKind, name: String, needed: Int, dayId: String?, iBringIt: Boolean) =
        write { graph.gear.add(tripId, name, needed, dayId, iBringIt, kind) }
    fun changeMine(id: String, delta: Int) = write { graph.gear.changeMine(id, delta) }
    fun changeNeeded(id: String, delta: Int) = write { graph.gear.changeNeeded(id, delta) }
    fun delete(id: String) = write { graph.gear.delete(id) }

    private fun write(block: () -> Unit) = viewModelScope.launch(Dispatchers.IO) { block() }
}

/** The Gear tab (06). Draw [GearSheets] in the screen overlay. */
@Composable
fun GearTab(vm: GearViewModel, bottom: PaddingValues, onBack: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottom.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
    ) {
        val edge = Modifier.padding(horizontal = SizeTokens.edge)
        item {
            TopBar(
                modifier = edge,
                leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                center = { SyncStatusPill(LocalSyncStatus.current) },
                trailing = { CtIconButton(LucideIcon.Plus, stringResource(Res.string.add_gear), { vm.sheet = GearSheet.Add }, style = CtIconButtonStyle.Accent) },
            )
        }
        item { CtText(stringResource(Res.string.gear_title), edge.padding(top = 24.dp, start = 4.dp, end = 4.dp), style = CragpackTheme.type.h1) }
        val state = ui ?: return@LazyColumn
        if (state.items.isEmpty()) {
            item {
                EmptyState(stringResource(Res.string.gear_none), edge.fillMaxWidth().padding(top = 8.dp).height(320.dp)) {
                    CtButton(stringResource(Res.string.add_gear), { vm.sheet = GearSheet.Add }, icon = LucideIcon.Plus)
                }
            }
            return@LazyColumn
        }
        // A deleted day's items are gone: fall back to the whole trip.
        val filter = vm.dayFilter?.takeIf { id -> state.filterDays.any { it.id == id } }
        item { CtText(coverage(state.shown(filter)).text(), edge.padding(top = 6.dp, start = 4.dp), color = CragpackTheme.colors.ink2) }
        if (state.filterDays.isNotEmpty()) {
            item {
                DayPicker(state.filterDays, filter, { vm.dayFilter = it }, edge.padding(top = 6.dp, bottom = 4.dp))
            }
        }
        // The board: tags two by two on the pegboard, edge to edge.
        item {
            Column(
                Modifier.fillMaxWidth().pegboard().padding(SizeTokens.edge),
                verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
            ) {
                state.shown(filter).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                        pair.forEach { g -> Tag(g, { vm.sheet = GearSheet.Item(g.id) }, { vm.changeMine(g.id, +1) }, Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Rule 3: dashed while something is missing, with the one-tap "Bring 1"; then who brings it. */
@Composable
private fun Tag(g: GearItem, onClick: () -> Unit, onBringOne: () -> Unit, modifier: Modifier) =
    GearTag(g.name, g.kind.icon, g.claimed, g.needed, onClick, modifier) {
        if (g.missing > 0) CtButton(stringResource(Res.string.gear_bring_one), onBringOne, style = CtButtonStyle.Accent, size = CtButtonSize.Sm)
        else AvatarStack(g.bringers.map { it.person.name to it.person.colorIndex }, size = AvatarSize.Sm)
    }

internal val GearKind.icon: LucideIcon get() = when (this) {
    GearKind.CrashPad -> LucideIcon.Crashpad
    GearKind.Brush -> LucideIcon.Brush
    GearKind.Chalk -> LucideIcon.ChalkBag
    GearKind.Tape -> LucideIcon.Tape
    GearKind.Rope -> LucideIcon.Rope
    GearKind.Quickdraws -> LucideIcon.Quickdraw
    GearKind.Cams -> LucideIcon.Cam
    GearKind.Helmet -> LucideIcon.Helmet
    GearKind.FirstAid -> LucideIcon.BriefcaseMedical
    GearKind.Guidebook -> LucideIcon.BookOpen
    GearKind.Other -> LucideIcon.Tag
}

/** "Whole trip" (null) or one day: a segmented control, or chips that wrap once there are more than 3 days. */
@Composable
private fun DayPicker(days: List<PlanDay>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    if (days.size <= 3) {
        CtSegmented(
            listOf(stringResource(Res.string.gear_whole_trip)) + days.map { formatWeekday(it.date) },
            days.indexOfFirst { it.id == selected } + 1,
            { i -> onSelect(days.getOrNull(i - 1)?.id) },
            modifier,
        )
    } else {
        ChipRow(modifier) {
            CtChip(stringResource(Res.string.gear_whole_trip), selected = selected == null, onClick = { onSelect(null) })
            days.forEach { d -> CtChip(formatWeekday(d.date), selected = selected == d.id, onClick = { onSelect(d.id) }) }
        }
    }
}

/** Add gear (23) and the row sheet: what you bring, how many are needed, delete. */
@Composable
fun BoxScope.GearSheets(vm: GearViewModel) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val sheet = vm.sheet
    val close = { vm.sheet = null }

    // Add gear (23): pick a kind, its name comes along; Other is named by hand.
    var kind by rememberSaveable(sheet == GearSheet.Add) { mutableStateOf<GearKind?>(null) }
    var name by rememberSaveable(sheet == GearSheet.Add) { mutableStateOf("") }
    var needed by rememberSaveable(sheet == GearSheet.Add) { mutableIntStateOf(1) }
    var forDay by rememberSaveable(sheet == GearSheet.Add) { mutableStateOf(vm.dayFilter) }
    var iBringIt by rememberSaveable(sheet == GearSheet.Add) { mutableStateOf(true) }
    val defaults = GearKind.entries.associateWith { it.defaultName() }
    CtBottomSheet(sheet == GearSheet.Add, stringResource(Res.string.add_gear), close) {
        GearKind.entries.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    CtOption(
                        k.label(), k.icon,
                        {
                            // A name the user typed stays; a kind's own default follows the pick.
                            if (name.isBlank() || name == defaults[kind]) name = defaults.getValue(k)
                            kind = k
                        },
                        Modifier.weight(1f), selected = kind == k, todo = k == GearKind.Other,
                    )
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        CtTextField(
            name, { name = it }, stringResource(Res.string.field_name), placeholder = stringResource(Res.string.gear_name_hint),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        )
        CtStepperRow(stringResource(Res.string.gear_needed), needed, { needed = (needed + it).coerceIn(1, 99) }, range = 1..99)
        DayPicker(ui?.days.orEmpty(), forDay, { forDay = it })
        CtSwitchRow(stringResource(Res.string.gear_i_bring_them), iBringIt, { iBringIt = it })
        CtButton(
            if (name.isBlank()) stringResource(Res.string.gear_add) else stringResource(Res.string.gear_add_n, needed, name.trim()),
            { vm.add(kind ?: GearKind.Other, name, needed, forDay, iBringIt); close() },
            style = CtButtonStyle.Accent, size = CtButtonSize.Wide, icon = LucideIcon.Plus, enabled = name.isNotBlank(),
        )
    }

    // Row sheet: reads the live item, so steppers show each change at once.
    val item = (sheet as? GearSheet.Item)?.let { s -> ui?.items?.firstOrNull { it.id == s.id } }
    CtBottomSheet(item != null, item?.name.orEmpty(), close) {
        if (item == null) return@CtBottomSheet
        CtText(item.date?.let { stringResource(Res.string.gear_for_day, formatWeekday(it)) } ?: stringResource(Res.string.gear_for_whole_trip), Modifier.padding(start = 4.dp), color = CragpackTheme.colors.ink2)
        CtStepperRow(stringResource(Res.string.gear_i_bring), item.mine, { vm.changeMine(item.id, it) })
        CtStepperRow(stringResource(Res.string.gear_needed), item.needed, { vm.changeNeeded(item.id, it) }, range = 1..99)
        CtButton(stringResource(Res.string.gear_delete_item), { vm.delete(item.id); close() }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide)
    }
}
