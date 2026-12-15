package app.cragpack.feature.tripsettings

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import app.cragpack.feature.text
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.component.ErrorRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import app.cragpack.feature.explainFailure
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.MediaFiles
import kotlinx.coroutines.CancellationException
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtConfirmDialog
import app.cragpack.designsystem.component.CtFieldButton
import app.cragpack.designsystem.component.CtIcon
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtTextField
import app.cragpack.designsystem.component.DateRangeSheet
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDayShort
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

class TripSettingsViewModel(private val graph: AppGraph, private val tripId: String) : ViewModel() {
    val today = graph.today()
    /** Live trip for the cover, dates and crew size; null while loading or once deleted. */
    val detail = graph.trips.observeTrip(tripId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What I may do here: organisers reset the link, the trip's creator deletes it, anyone in a shared trip can leave. */
    val rights = combine(graph.account.observeSignedIn(), graph.trips.observeCrew(tripId), detail) { signedIn, crew, detail ->
        val organiser = crew.any { it.person.id == graph.myId && it.organiser }
        Rights(resetLink = signedIn && organiser, delete = detail?.trip?.ownerId == graph.myId, leave = signedIn && crew.size > 1)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Rights())

    data class Rights(val resetLink: Boolean = false, val delete: Boolean = false, val leave: Boolean = false)

    var leaveError by mutableStateOf<String?>(null)

    /** True once left: the trip is gone from this phone and the screen closes. */
    var left by mutableStateOf(false)

    fun leave() = viewModelScope.launch {
        try {
            graph.crew.leave(tripId)
            left = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            leaveError = explainFailure(e, Res.string.error_action_leave)
        }
    }
    var linkMessage by mutableStateOf<String?>(null)

    fun resetLink() = viewModelScope.launch {
        linkMessage = try {
            text(Res.string.new_link_made, graph.invites.reset(tripId).substringAfter("://"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            explainFailure(e, Res.string.error_action_reset_link)
        }
    }

    // The text fields own their text while typing; each change is saved (screen 29: "changes save automatically").
    var name by mutableStateOf("")
    var crag by mutableStateOf("")

    init {
        viewModelScope.launch {
            graph.trips.observeTrip(tripId).first()?.trip?.let { name = it.name; crag = it.crag }
        }
    }

    fun editName(value: String) {
        name = value
        // A blank name isn't saved: the last real name stays until a new one is typed.
        if (value.isNotBlank()) write { graph.trips.rename(tripId, value, crag) }
    }

    fun editCrag(value: String) {
        crag = value
        if (name.isNotBlank()) write { graph.trips.rename(tripId, name, value) }
    }

    fun changeDates(start: LocalDate, end: LocalDate) = write { graph.trips.changeDates(tripId, start, end) }

    fun setCover(file: PlatformFile) = viewModelScope.launch(Dispatchers.IO) {
        // ponytail: a cover that can't be read is dropped silently (the original stays in the gallery); beta shows why.
        runCatching { MediaFiles.import(file, MediaFiles.Kind.Photo) }.onSuccess {
            graph.trips.setCover(tripId, it.id, it.mime, it.bytes, it.localPath)
        }
    }

    suspend fun delete() = withContext(Dispatchers.IO) { graph.trips.delete(tripId) }

    // One write at a time, in order: typing "Font" must never save "Fon" last.
    private val writes = Dispatchers.IO.limitedParallelism(1)
    private fun write(block: () -> Unit) = viewModelScope.launch(writes) { block() }
}

/**
 * Trip settings (29) and Confirm delete (30).
 * Leave trip: anyone in a shared trip (the trip leaves this phone). Reset: organisers. Delete trip: its creator.
 */
@Composable
fun TripSettingsScreen(vm: TripSettingsViewModel, onBack: () -> Unit, onDeleted: () -> Unit) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val rights by vm.rights.collectAsStateWithLifecycle()
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.left) { if (vm.left) onDeleted() }
    var datesOpen by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cover = rememberFilePickerLauncher(FileKitType.Image) { file -> if (file != null) vm.setCover(file) }
    val d = detail ?: run { CtScreen {}; return }
    val trip = d.trip

    CtScreen(
        overlay = {
            DateRangeSheet(
                visible = datesOpen, start = trip.start, end = trip.end, today = vm.today,
                onDone = { s, e -> vm.changeDates(s, e); datesOpen = false },
                onDismiss = { datesOpen = false },
            )
            CtConfirmDialog(
                visible = confirmLeave,
                title = stringResource(Res.string.leave_q, trip.name),
                text = stringResource(Res.string.leave_text),
                confirmLabel = stringResource(Res.string.leave),
                onConfirm = { confirmLeave = false; vm.leave() },
                onDismiss = { confirmLeave = false },
            )
            CtConfirmDialog(
                visible = confirmReset,
                title = stringResource(Res.string.reset_link_q),
                text = stringResource(Res.string.reset_link_text),
                confirmLabel = stringResource(Res.string.reset),
                onConfirm = { confirmReset = false; vm.resetLink() },
                onDismiss = { confirmReset = false },
            )
            CtConfirmDialog(
                visible = confirmDelete,
                title = stringResource(Res.string.delete_q, trip.name),
                text = if (d.crew.size > 1) stringResource(Res.string.delete_trip_crew, d.crew.size)
                else stringResource(Res.string.delete_trip_solo),
                confirmLabel = stringResource(Res.string.delete),
                onConfirm = { confirmDelete = false; scope.launch { vm.delete(); onDeleted() } },
                onDismiss = { confirmDelete = false },
            )
        },
    ) { bottom ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = SizeTokens.edge),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TopBar(
                leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                center = { CtText(stringResource(Res.string.trip_settings), style = CragpackTheme.type.title) },
            )
            ListRow(
                stringResource(Res.string.cover),
                leading = { PhotoSurface(Modifier.size(54.dp), RoundedCornerShape(RadiusTokens.sm), imagePath = trip.coverPath?.let(MediaFiles::absolute), seed = trip.id) },
                trailing = { CtButton(stringResource(Res.string.change), { cover.launch() }, style = CtButtonStyle.Ghost, icon = LucideIcon.Image) },
            )
            val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
            CtTextField(vm.name, vm::editName, stringResource(Res.string.field_name), placeholder = stringResource(Res.string.trip_name_hint), keyboardOptions = words)
            CtTextField(vm.crag, vm::editCrag, stringResource(Res.string.field_crag), placeholder = stringResource(Res.string.trip_crag_hint), keyboardOptions = words)
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                CtFieldButton(stringResource(Res.string.field_start), formatDayShort(trip.start), "", { datesOpen = true }, Modifier.weight(1f))
                CtFieldButton(stringResource(Res.string.field_end), formatDayShort(trip.end), "", { datesOpen = true }, Modifier.weight(1f))
            }
            if (rights.resetLink) {
                ListRow(
                    stringResource(Res.string.trips_invite_link),
                    leading = { Box(Modifier.size(SizeTokens.tapSm), contentAlignment = Alignment.Center) { CtIcon(LucideIcon.Link, null) } },
                    trailing = { CtButton(stringResource(Res.string.reset), { confirmReset = true }, style = CtButtonStyle.Ghost, icon = LucideIcon.RefreshCw) },
                )
                vm.linkMessage?.let { CtText(it, Modifier.padding(horizontal = 8.dp), color = CragpackTheme.colors.ink2) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                if (rights.leave) {
                    CtButton(stringResource(Res.string.leave_trip), { confirmLeave = true }, Modifier.weight(1f), style = CtButtonStyle.Ghost, icon = LucideIcon.LogOut)
                }
                if (rights.delete) {
                    CtButton(stringResource(Res.string.delete_trip), { confirmDelete = true }, Modifier.weight(1f), style = CtButtonStyle.Danger, icon = LucideIcon.Trash2)
                }
            }
            vm.leaveError?.let { ErrorRow(it) }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}
