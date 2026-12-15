package app.cragpack.feature.trips

import androidx.compose.foundation.layout.heightIn
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import kotlinx.datetime.LocalDate
import androidx.compose.foundation.layout.Box
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.component.ErrorRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalClipboardManager
import app.cragpack.domain.invite.INVITE_HOST
import app.cragpack.domain.invite.inviteToken
import app.cragpack.designsystem.component.CtTextField
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtBottomSheet
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.MediaFiles
import app.cragpack.designsystem.component.Avatar
import app.cragpack.designsystem.component.AvatarSize
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.NowBadge
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDateRange
import app.cragpack.domain.format.formatMonth
import app.cragpack.domain.trip.Person
import app.cragpack.domain.trip.TripTiming
import app.cragpack.domain.trip.homeOrder
import app.cragpack.domain.trip.timing
import app.cragpack.data.TripOffline
import app.cragpack.feature.offline.OfflineTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn

data class TripCardUi(
    val id: String,
    val name: String,
    val crag: String,
    val start: LocalDate,
    val end: LocalDate,
    val timing: TripTiming,
    val crew: List<Person>,
    /** Absolute path of the cover photo, or null for the striped placeholder. */
    val cover: String?,
    /** Past trips: "Oct · 31 sends" */
    val sends: Int,
    val offline: TripOffline = TripOffline(),
)

class TripsViewModel(private val graph: AppGraph) : ViewModel() {
    /** Your name for the avatar; blank (the generic person) without an account. */
    val myName = graph.account.observe().map { it?.name.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** null while loading. */
    val trips = combine(graph.trips.observeTrips(), graph.media.observeOffline()) { items, offline ->
        val today = graph.today()
        items.sortedWith(compareBy(homeOrder(today)) { it.trip }).map { (trip, crew, sends) ->
            TripCardUi(
                id = trip.id,
                name = trip.name,
                crag = trip.crag,
                start = trip.start,
                end = trip.end,
                timing = trip.timing(today),
                crew = crew,
                cover = trip.coverPath?.let(MediaFiles::absolute),
                sends = sends,
                offline = offline[trip.id] ?: TripOffline(),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun today() = graph.today()

    fun saveOffline(tripId: String) = viewModelScope.launch(Dispatchers.IO) { graph.media.saveOffline(tripId) }
}

/** Screens 15 (first launch) and 01. */
@Composable
fun TripsScreen(
    vm: TripsViewModel,
    onNewTrip: () -> Unit,
    onOpenTrip: (String) -> Unit,
    onRecap: (String) -> Unit,
    onLogbook: () -> Unit,
    onSettings: () -> Unit,
    onJoin: (token: String) -> Unit,
    onOffline: (tripId: String) -> Unit,
) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val myName by vm.myName.collectAsStateWithLifecycle()
    var pasting by rememberSaveable { mutableStateOf(false) }
    CtScreen(
        dock = { CtaDock(stringResource(Res.string.trips_new), LucideIcon.Plus, onNewTrip) },
        overlay = { PasteLinkSheet(pasting, onDismiss = { pasting = false }, onJoin = { pasting = false; onJoin(it) }) },
    ) { bottom ->
        LazyColumn(
            contentPadding = PaddingValues(start = SizeTokens.edge, end = SizeTokens.edge, bottom = bottom.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
        ) {
            item {
                TopBar(
                    leading = { Avatar(myName, 1, size = AvatarSize.Xl, onClick = onLogbook, spokenAs = stringResource(Res.string.logbook_title)) },
                    center = { SyncStatusPill(LocalSyncStatus.current) },
                    trailing = { CtIconButton(LucideIcon.EllipsisVertical, stringResource(Res.string.settings), onSettings) },
                )
            }
            item { CtText(stringResource(Res.string.trips_title), Modifier.padding(top = 24.dp, start = 4.dp, end = 4.dp), style = CragpackTheme.type.h1) }
            val list = trips
            when {
                list == null -> Unit
                list.isEmpty() -> item {
                    EmptyState(stringResource(Res.string.trips_none), Modifier.fillMaxWidth().height(320.dp)) {
                        CtButton(stringResource(Res.string.trips_paste_link), { pasting = true }, style = CtButtonStyle.Ghost, icon = LucideIcon.Link)
                    }
                }
                else -> {
                    // Already in home order: now, upcoming, past. Upcoming and Past get a section header.
                    val now = list.filter { it.timing is TripTiming.Now }
                    val upcoming = list.filter { it.timing is TripTiming.Upcoming }
                    val past = list.filter { it.timing == TripTiming.Past }
                    items(now, key = { it.id }) { trip -> NowCard(trip, trip.timing as TripTiming.Now) { onOpenTrip(trip.id) } }
                    if (upcoming.isNotEmpty()) item(key = "h-upcoming") { SectionHeader(stringResource(Res.string.trips_upcoming), Modifier.padding(top = 12.dp), count = upcoming.size) }
                    items(upcoming, key = { it.id }) { trip ->
                        UpcomingCard(trip, { onOpenTrip(trip.id) }, onDownload = { vm.saveOffline(trip.id); onOffline(trip.id) })
                    }
                    if (past.isNotEmpty()) item(key = "h-past") { SectionHeader(stringResource(Res.string.trips_past), Modifier.padding(top = 12.dp), count = past.size) }
                    items(past, key = { it.id }) { trip -> PastRow(trip, vm.today(), { onOpenTrip(trip.id) }, { onRecap(trip.id) }) }
                }
            }
            // Design gap: with trips already here, a link still needs somewhere to go until links open the app.
            if (!trips.isNullOrEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
                    CtButton(stringResource(Res.string.trips_join_with_link), { pasting = true }, style = CtButtonStyle.Ghost, size = CtButtonSize.Sm, icon = LucideIcon.Link)
                }
            }
        }
    }
}

@Composable
private fun NowCard(trip: TripCardUi, now: TripTiming.Now, onClick: () -> Unit) {
    PhotoCard(Modifier.heightIn(min = 236.dp), trip, onClick) {
        NowBadge(stringResource(Res.string.trips_now_day, now.day, now.days), Modifier.align(Alignment.TopStart).padding(16.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CtText(trip.name, style = CragpackTheme.type.h2, maxLines = 2)
            CtText(trip.place())
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarStack(trip.crew.map { it.name to it.colorIndex }, Modifier.weight(1f))
                if (trip.offline.saving) OfflineTag(trip.offline)
            }
        }
    }
}

@Composable
private fun UpcomingCard(trip: TripCardUi, onClick: () -> Unit, onDownload: () -> Unit) {
    PhotoCard(Modifier.heightIn(min = 112.dp), trip, onClick) {
        Row(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CtText(trip.name, style = CragpackTheme.type.h2)
                CtText(trip.place())
            }
            if (trip.offline.saving) OfflineTag(trip.offline) else CtButton(stringResource(Res.string.trips_download), onDownload, style = CtButtonStyle.Ghost, icon = LucideIcon.Download)
        }
    }
}

@Composable
private fun PastRow(trip: TripCardUi, today: LocalDate, onClick: () -> Unit, onRecap: () -> Unit) {
    ListRow(
        title = trip.name,
        meta = "${formatMonth(trip.start, today)} · ${pluralStringResource(Res.plurals.sends_count, trip.sends, trip.sends)}",
        onClick = onClick,
        leading = { PhotoSurface(Modifier.size(54.dp), RoundedCornerShape(RadiusTokens.sm), imagePath = trip.cover, seed = trip.id) },
        trailing = { CtButton(stringResource(Res.string.trips_recap), onRecap, style = CtButtonStyle.Ghost) },
    )
}

/** "Fontainebleau · 17–21 Apr" */
private fun TripCardUi.place() = listOf(crag, formatDateRange(start, end)).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun PhotoCard(modifier: Modifier, trip: TripCardUi, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    PhotoSurface(modifier.fillMaxWidth(), onClick = onClick, imagePath = trip.cover, seed = trip.id, content = content)

/** "Paste invite link": until links open the app on their own (they need the real domain), this is the way in. */
@Composable
private fun BoxScope.PasteLinkSheet(visible: Boolean, onDismiss: () -> Unit, onJoin: (token: String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(visible) {
        if (visible && text.isEmpty()) clipboard.getText()?.text?.takeIf { inviteToken(it) != null }?.let { text = it.trim() }
    }
    CtBottomSheet(visible, stringResource(Res.string.trips_join_title), onDismiss) {
        CtTextField(
            text, { text = it; wrong = false }, stringResource(Res.string.trips_invite_link),
            placeholder = "$INVITE_HOST/j/…",
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
        )
        if (wrong) ErrorRow(stringResource(Res.string.trips_not_invite))
        CtButton(stringResource(Res.string.trips_open_invite), {
            val token = inviteToken(text)
            if (token == null) wrong = true else { text = ""; onJoin(token) }
        }, size = CtButtonSize.Wide, style = CtButtonStyle.Accent, enabled = text.isNotBlank())
    }
}
