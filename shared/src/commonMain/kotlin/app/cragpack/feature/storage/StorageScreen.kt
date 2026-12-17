package app.cragpack.feature.storage

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.StoredDay
import app.cragpack.data.StoredTrip
import app.cragpack.designsystem.component.ActionRow
import app.cragpack.designsystem.component.BigNumber
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtConfirmDialog
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDayShort
import app.cragpack.domain.settings.formatBytes
import app.cragpack.domain.trip.betaKeptUntil
import app.cragpack.feature.LocalSyncStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Remove asks about: a whole trip ([day] null) or one of its days. */
data class Removal(val trip: StoredTrip, val day: StoredDay?) {
    @Composable
    fun label(): String = day?.let { it.date?.let(::formatDayShort) ?: stringResource(Res.string.not_planned) } ?: trip.name
}

class StorageViewModel(private val graph: AppGraph) : ViewModel() {
    val trips = graph.media.observeStorage().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Removing can't be undone only once the server no longer keeps the files (a week after the trip, D14):
     * then it asks first. Before that a removed file just downloads again.
     */
    fun lostForGood(r: Removal): Boolean {
        val gone = r.day?.gone ?: r.trip.days.sumOf { it.gone }
        return gone > 0 || graph.today() > betaKeptUntil(r.trip.end)
    }

    fun remove(r: Removal) = viewModelScope.launch { graph.media.removeOffline(r.trip.tripId, r.day?.dayId) }
}

/**
 * Settings → Storage (27's "storage used", no design): each trip's beta files on this phone, per day, with
 * Remove. Files of mine not uploaded yet always stay. Covers stay too (a few hundred KB each).
 */
@Composable
fun StorageScreen(vm: StorageViewModel, onBack: () -> Unit) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf<Removal?>(null) }
    fun remove(r: Removal) = if (vm.lostForGood(r)) asking = r else vm.remove(r).let { }
    CtScreen(
        overlay = {
            val r = asking
            CtConfirmDialog(
                r != null, stringResource(Res.string.remove_from_phone_q, r?.label().orEmpty()),
                stringResource(Res.string.remove_gone_for_good), stringResource(Res.string.remove),
                onConfirm = { r?.let(vm::remove); asking = null },
                onDismiss = { asking = null },
            )
        },
    ) { bottom ->
        LazyColumn(
            contentPadding = PaddingValues(start = SizeTokens.edge, end = SizeTokens.edge, bottom = bottom.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
        ) {
            item {
                TopBar(
                    leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                )
            }
            item { CtText(stringResource(Res.string.storage), Modifier.padding(top = 24.dp, bottom = 8.dp, start = 4.dp), style = CragpackTheme.type.h1) }
            val list = trips ?: return@LazyColumn
            if (list.isEmpty()) {
                item { EmptyState(stringResource(Res.string.nothing_saved), Modifier.fillMaxWidth().height(240.dp), text = stringResource(Res.string.nothing_saved_text)) }
                return@LazyColumn
            }
            item {
                val (value, unit) = formatBytes(list.sumOf { it.bytes }).split(" ")
                BigNumber(value, stringResource(Res.string.beta_on_phone, unit), xl = true)
            }
            list.forEach { trip ->
                item(key = trip.tripId) { SectionHeader(trip.name, Modifier.padding(top = 18.dp), note = formatBytes(trip.bytes)) }
                items(trip.days, key = { trip.tripId + "/" + it.dayId }) { day ->
                    val removable = day.files - day.unsent
                    ListRow(
                        Removal(trip, day).label(),
                        meta = listOfNotNull(formatBytes(day.bytes), stringResource(Res.string.to_upload, day.unsent).takeIf { day.unsent > 0 }).joinToString(" · "),
                        trailing = {
                            if (removable > 0) CtButton(stringResource(Res.string.remove), { remove(Removal(trip, day)) }, style = CtButtonStyle.Ghost, size = CtButtonSize.Sm)
                        },
                    )
                }
                if (trip.days.size > 1 && trip.days.any { it.files > it.unsent }) item(key = trip.tripId + "/all") {
                    ActionRow(stringResource(Res.string.remove_whole_trip), LucideIcon.Trash2, { remove(Removal(trip, null)) })
                }
            }
        }
    }
}
