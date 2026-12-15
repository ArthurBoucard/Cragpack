package app.cragpack.feature.logbook

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.feature.label
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.LogbookEntry
import app.cragpack.designsystem.component.BigNumber
import app.cragpack.designsystem.component.CtCard
import app.cragpack.designsystem.component.CtChip
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.component.GradeChip
import app.cragpack.designsystem.component.GradeChipSize
import app.cragpack.designsystem.component.GradePyramid
import app.cragpack.designsystem.component.GradeTag
import app.cragpack.designsystem.component.ListRow
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDay
import app.cragpack.feature.LocalGradeDisplay
import app.cragpack.feature.text
import app.cragpack.domain.log.hardest
import app.cragpack.domain.log.mostlyBoulders
import app.cragpack.domain.log.pyramid
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class LogbookViewModel(graph: AppGraph) : ViewModel() {
    val today = graph.today()
    /** null while loading. */
    val entries = graph.logs.observeLogbook().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}


/** My logbook (26): every send across trips and outside them. */
@Composable
fun LogbookScreen(vm: LogbookViewModel, onBack: () -> Unit, onLogSend: () -> Unit, onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val all by vm.entries.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var thisYear by rememberSaveable { mutableStateOf(false) }
    CtScreen(dock = { CtaDock(stringResource(Res.string.log_a_send), LucideIcon.Plus, onLogSend) }) { bottom ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = SizeTokens.edge, end = SizeTokens.edge, bottom = bottom.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
        ) {
            item {
                TopBar(
                    leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                    trailing = { CtIconButton(LucideIcon.Settings, stringResource(Res.string.settings), onSettings) },
                )
            }
            item { CtText(stringResource(Res.string.logbook_title), Modifier.padding(top = 24.dp, start = 4.dp, end = 4.dp), style = CragpackTheme.type.h1) }
            val list = all ?: return@LazyColumn
            item {
                Row(Modifier.padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Res.string.kind_all, Res.string.kind_boulder, Res.string.kind_route).map { stringResource(it) }.forEachIndexed { i, k -> CtChip(k, selected = i == kind, onClick = { kind = i }) }
                    CtChip("${vm.today.year}", selected = thisYear, onClick = { thisYear = !thisYear })
                }
            }
            // ponytail: the logbook lists sends only; attempts show in each trip's log.
            val sends = list.filter { e ->
                e.style.isSend &&
                    (kind == 0 || (kind == 1) == e.grade.isBoulder) &&
                    (!thisYear || e.date.year == vm.today.year)
            }
            if (sends.isEmpty()) {
                item { EmptyState(stringResource(Res.string.logbook_none), Modifier.fillMaxWidth().height(240.dp)) }
                return@LazyColumn
            }
            item { Stats(sends) }
            items(sends, key = { it.id }) { e -> Entry(e, vm.today, onOpen) }
        }
    }
}

@Composable
/** The count covers every send; hardest and the pyramid cover the discipline with more of them ("All" can mix both). */
private fun Stats(sends: List<LogbookEntry>) = CtCard(Modifier.fillMaxWidth()) {
    val boulders = mostlyBoulders(sends.map { it.grade })
    val grades = sends.map { it.grade }.filter { it.isBoulder == boulders }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BigNumber("${sends.size}", pluralStringResource(Res.plurals.send_word, sends.size), Modifier.weight(1f), xl = true)
            hardest(grades)?.let { g ->
                CtText(stringResource(Res.string.hardest), Modifier.padding(end = 8.dp), color = CragpackTheme.colors.ink2)
                GradeTag(g.text(), g.band)
            }
        }
        GradePyramid(pyramid(grades, LocalGradeDisplay.current.entryScale(boulders)).map { Triple(it.label, it.band, it.count) })
    }
}

@Composable
private fun Entry(e: LogbookEntry, today: kotlinx.datetime.LocalDate, onOpen: (String) -> Unit) {
    // A deleted trip falls back to its crag (snapshot, D2).
    val where = when {
        e.trip != null -> e.trip
        e.onTrip -> e.crag.ifBlank { stringResource(Res.string.deleted_trip) }
        else -> e.crag.ifBlank { stringResource(Res.string.outside_trip) }
    }
    ListRow(
        e.name,
        meta = "$where · ${formatDay(e.date, today)}",
        onClick = e.objectiveId?.let { { onOpen(it) } },
        leading = { GradeChip(e.grade.text(), e.grade.band, size = GradeChipSize.Sm) },
        trailing = {
            CtText(
                e.style.label(),
                Modifier.padding(end = 10.dp),
                style = CragpackTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
                color = CragpackTheme.colors.accentInk,
            )
        },
    )
}
