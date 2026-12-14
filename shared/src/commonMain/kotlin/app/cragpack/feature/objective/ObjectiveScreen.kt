package app.cragpack.feature.objective

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.Beta
import app.cragpack.data.BetaFile
import app.cragpack.data.onUnmeteredNetwork
import app.cragpack.data.LogUndo
import app.cragpack.designsystem.component.CtIcon
import app.cragpack.designsystem.component.CtToast
import app.cragpack.designsystem.component.LogDock
import app.cragpack.domain.log.LogStyle
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.withContext
import app.cragpack.data.MediaFiles
import app.cragpack.data.isYoutubeLink
import app.cragpack.data.youtubeThumbnail
import app.cragpack.designsystem.component.AddBetaThumb
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.BetaThumb
import app.cragpack.designsystem.component.CtBottomSheet
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtConfirmDialog
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtOption
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtTextField
import app.cragpack.designsystem.component.GradeChip
import app.cragpack.designsystem.component.GradeChipSize
import app.cragpack.designsystem.component.MediaItem
import app.cragpack.designsystem.component.MediaViewer
import app.cragpack.designsystem.component.LightStatusBarIcons
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.component.LabelRow
import app.cragpack.designsystem.component.NoteRow
import app.cragpack.designsystem.component.StarToggle
import app.cragpack.feature.LocalSyncStatus
import app.cragpack.designsystem.component.SyncStatusPill
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.feature.text
import app.cragpack.domain.objective.BetaType
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import app.cragpack.domain.format.formatDayShort
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import app.cragpack.designsystem.component.NoticeRow

class ObjectiveViewModel(private val graph: AppGraph, private val id: String) : ViewModel() {
    /** null while loading, and once deleted. */
    val state = graph.objectives.observeObjective(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val logs = graph.logs.observeForObjective(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val myId get() = graph.myId

    /** The last day the server keeps this trip's beta files (Trip.betaKeptUntil); null while loading. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val keptUntil = state.map { it?.objective?.tripId }.distinctUntilChanged()
        .flatMapLatest { trip -> trip?.let { graph.trips.observeTrip(it) } ?: flowOf(null) }
        .map { it?.trip?.betaKeptUntil }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The Add beta sheet's line about the server keeping files. */
    fun keptLine(until: LocalDate) =
        if (graph.today() <= until) "Photos and videos stay on the server until ${formatDayShort(until)}, a week after the trip."
        else "The server stopped keeping this trip's photos and videos after ${formatDayShort(until)}. YouTube links and notes still work."

    /** Files can't be added once the server no longer keeps them: says why instead (links and notes still go). */
    fun canAddFiles(): Boolean {
        val until = keptUntil.value ?: return true
        if (graph.today() <= until) return true
        refused = keptLine(until)
        return false
    }

    /** Each video's first frame (absolute path) by beta id, made the first time the video is shown. */
    val frames = state.map { detail ->
        detail?.beta.orEmpty().filter { it.type == BetaType.Video }
            .mapNotNull { b -> b.localPath?.let { MediaFiles.videoFrame(it) }?.let { b.id to it } }.toMap()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The Undo toast's message after a log action. */
    var toast by mutableStateOf<String?>(null)
    private var lastLog: LogUndo? = null

    fun log(style: LogStyle) = viewModelScope.launch {
        val name = state.value?.objective?.name.orEmpty()
        val undo = withContext(Dispatchers.IO) { graph.logs.log(id, style) }
        lastLog = undo
        toast = if (undo.added == null) "Removed ${style.label.lowercase()} · $name" else "${style.label} · $name"
    }

    fun undoLog() {
        val undo = lastLog ?: return
        lastLog = null
        toast = null
        viewModelScope.launch(Dispatchers.IO) { graph.logs.undo(undo) }
    }

    fun setStarred(on: Boolean) = write { setStarred(id, on) }
    fun delete() = write { delete(id) }
    fun addNote(text: String) = write { addNote(id, text) }
    fun editNote(betaId: String, text: String) = write { editNote(betaId, text) }
    fun deleteBeta(betaId: String) = write { deleteBeta(betaId) }
    fun addYoutube(url: String) = write { addYoutube(id, url) }
    fun download(mediaId: String) = viewModelScope.launch(Dispatchers.IO) { graph.media.download(mediaId) }
    fun retryUploads() = viewModelScope.launch(Dispatchers.IO) { graph.media.retryFailed() }

    /** Files wait for Wi-Fi now: the setting is on and this network is metered. */
    fun waitsForWifi() = graph.settings.current().wifiOnly && !onUnmeteredNetwork()

    /** A video being compressed (0..1): a tile at the end of the strip. */
    var compressing by mutableStateOf<Float?>(null)
        private set
    /** Why the last picked file couldn't be added; shown under the strip until dismissed. */
    var refused by mutableStateOf<String?>(null)

    /** ponytail: if the app is killed while a video compresses, it's dropped; pick it again. */
    fun addFile(file: PlatformFile, type: BetaType) = viewModelScope.launch(Dispatchers.IO) {
        val kind = when (type) {
            BetaType.Video -> MediaFiles.Kind.Video
            BetaType.Topo -> MediaFiles.Kind.Topo
            else -> MediaFiles.Kind.Photo
        }
        refused = null
        if (kind == MediaFiles.Kind.Video) compressing = 0f
        try {
            val it = MediaFiles.import(file, kind) { p -> compressing = p }
            graph.objectives.addMedia(id, type, it.id, it.mime, it.bytes, it.localPath, it.durationSec)
        } catch (e: MediaFiles.Refused) {
            refused = e.message
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            refused = "Couldn't add that file."
        } finally {
            compressing = null
        }
    }

    private fun write(block: app.cragpack.data.ObjectiveRepository.() -> Unit) =
        viewModelScope.launch(Dispatchers.IO) { graph.objectives.block() }
}

private enum class Sheet { AddBeta, Note, DeleteNote, More }

/** Boulder / route detail (05) and the Add beta sheet (20). */
@Composable
fun ObjectiveScreen(vm: ObjectiveViewModel, onBack: () -> Unit, onEdit: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val frames by vm.frames.collectAsStateWithLifecycle()
    val keptUntil by vm.keptUntil.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    /** The media viewer's page while it's open. */
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    /** The photo or video the Delete dialog asks about. */
    var deleting by remember { mutableStateOf<MediaItem?>(null) }
    var link by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    /** The note being edited in the Note sheet; null when adding one. */
    var editingNote by rememberSaveable { mutableStateOf<String?>(null) }
    val media = ui?.beta.orEmpty().filter { it.type != BetaType.Note }
    // The viewer shows what can be shown here: files on this phone, and YouTube (online only).
    val viewable = media.filter { it.localPath != null || it.type == BetaType.Youtube }
    val mediaItems = viewable.map { it.toMediaItem(frames[it.id], mine = it.author.id == vm.myId) }
    val waitsForWifi = remember(ui) { vm.waitsForWifi() }
    var pickingType by rememberSaveable { mutableStateOf(BetaType.Photo) }
    val images = rememberFilePickerLauncher(FileKitType.Image) { file -> if (file != null) vm.addFile(file, pickingType) }
    val videos = rememberFilePickerLauncher(FileKitType.Video) { file -> if (file != null) vm.addFile(file, BetaType.Video) }

    val mine = logs.filter { it.person.id == vm.myId }.map { it.style }
    val attempts = mine.count { it == LogStyle.Attempt }
    CtScreen(
        statusBarStrip = false,
        dock = {
            // Hidden under the media viewer, so nothing of it shows or reaches a screen reader there.
            if (ui != null && viewing == null) LogDock(
                listOf(if (attempts > 0) "Attempt · $attempts" else "Attempt", "Sent", "Flash"),
                on = when { LogStyle.Flash in mine -> 2; LogStyle.Sent in mine -> 1; else -> null },
                onClick = { vm.log(LogStyle.entries[it]) },
            )
        },
        overlay = {
            CtToast(vm.toast, "Undo", vm::undoLog) { vm.toast = null }
            CtBottomSheet(sheet == Sheet.AddBeta, "Add beta", { sheet = null }) {
                CtTextField(
                    link, { link = it }, "YouTube link · plays online only", placeholder = "youtu.be/…", mono = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailing = {
                        CtButton("Add", { vm.addYoutube(link); link = ""; sheet = null }, style = CtButtonStyle.Accent, size = CtButtonSize.Sm, enabled = isYoutubeLink(link))
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                    CtOption("Video", LucideIcon.Video, { sheet = null; if (vm.canAddFiles()) videos.launch() }, Modifier.weight(1f))
                    CtOption("Photo", LucideIcon.Image, { sheet = null; pickingType = BetaType.Photo; if (vm.canAddFiles()) images.launch() }, Modifier.weight(1f))
                    CtOption("Topo", LucideIcon.FileText, { sheet = null; pickingType = BetaType.Topo; if (vm.canAddFiles()) images.launch() }, Modifier.weight(1f))
                    CtOption("Note", LucideIcon.NotebookPen, { editingNote = null; note = ""; sheet = Sheet.Note }, Modifier.weight(1f))
                }
                keptUntil?.let { CtText(vm.keptLine(it), color = CragpackTheme.colors.ink2) }
            }
            val editing = editingNote
            CtBottomSheet(sheet == Sheet.Note, if (editing == null) "Add note" else "Edit note", { sheet = null }) {
                CtTextField(note, { note = it }, "Note", placeholder = "e.g. Left heel hook, then cross to the sloper.", area = true)
                if (editing == null) {
                    CtButton("Add note", { vm.addNote(note); note = ""; sheet = null }, size = CtButtonSize.Wide, enabled = note.isNotBlank())
                } else {
                    CtButton("Save note", { vm.editNote(editing, note); note = ""; sheet = null }, size = CtButtonSize.Wide, enabled = note.isNotBlank())
                    CtButton("Delete note", { sheet = Sheet.DeleteNote }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide)
                }
            }
            // A note has no Undo, so deleting it asks first (design rule 11).
            CtConfirmDialog(
                sheet == Sheet.DeleteNote && editing != null, "Delete this note?", "It's gone for everyone on the trip.", "Delete",
                onConfirm = { editing?.let(vm::deleteBeta); note = ""; sheet = null },
                onDismiss = { sheet = Sheet.Note },
            )
            CtBottomSheet(sheet == Sheet.More, ui?.objective?.name.orEmpty(), { sheet = null }) {
                CtButton("Edit", { sheet = null; onEdit() }, style = CtButtonStyle.Ghost, size = CtButtonSize.Wide)
                CtButton("Delete project", { sheet = null; vm.delete(); onBack() }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide)
            }
            MediaViewer(mediaItems, viewing, onDismiss = { viewing = null }, onDelete = { deleting = it })
            // After the viewer so it shows on top of it. No Undo here either, so it asks first.
            val d = deleting
            CtConfirmDialog(
                d != null, "Delete this ${if (d?.link != null) "YouTube link" else d?.label?.lowercase()}?", "It's gone for everyone on the trip.", "Delete",
                onConfirm = {
                    if (d != null) vm.deleteBeta(d.id)
                    if (media.size <= 1) viewing = null
                    deleting = null
                },
                onDismiss = { deleting = null },
            )
        },
    ) { bottom ->
        val detail = ui ?: return@CtScreen
        val o = detail.objective
        LightStatusBarIcons()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap * 2)) {
            PhotoSurface(
                Modifier.fillMaxWidth(),
                RoundedCornerShape(bottomStart = RadiusTokens.lg, bottomEnd = RadiusTokens.lg),
                seed = o.id,
            ) {
                Column(Modifier.padding(start = SizeTokens.edge, end = SizeTokens.edge, bottom = SizeTokens.edge)) {
                    TopBar(
                        leading = { CtIconButton(LucideIcon.ChevronLeft, "Back", onBack) },
                        center = { SyncStatusPill(LocalSyncStatus.current) },
                        trailing = { CtIconButton(LucideIcon.EllipsisVertical, "More", { sheet = Sheet.More }) },
                    )
                    // The compact banner (~222): no photo here, the beta strip below is the main content.
                    Spacer(Modifier.height(40.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        GradeChip(o.grade.text(), o.grade.band, size = GradeChipSize.Xl)
                        Column {
                            CtText(o.name, style = CragpackTheme.type.titleXl, maxLines = 2)
                            // ponytail: a Directions button joins this line once objectives can hold a location pin.
                            if (o.sector != null) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                CtIcon(LucideIcon.Crag, null, size = 16.dp, tint = CragpackTheme.colors.ink2)
                                CtText(o.sector.name, color = CragpackTheme.colors.ink2, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The count says how much of the strip is off screen.
            SectionHeader("Beta", Modifier.padding(horizontal = SizeTokens.edge), count = media.size.takeIf { it > 0 })
            LazyRow(contentPadding = PaddingValues(horizontal = SizeTokens.edge), horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                item { AddBetaThumb({ sheet = Sheet.AddBeta }) }
                items(media, key = { it.id }) { b ->
                    val i = viewable.indexOf(b)
                    if (i >= 0) {
                        val item = mediaItems[i]
                        BetaThumb(
                            if (b.file == BetaFile.Queued && waitsForWifi) "Needs Wi-Fi" else item.label,
                            onClick = { viewing = i },
                            imagePath = item.image,
                            icon = if (b.type == BetaType.Video || b.type == BetaType.Youtube) LucideIcon.Play else null,
                            onlineOnly = b.type == BetaType.Youtube,
                        )
                    } else {
                        val (label, icon) = when (b.file) {
                            BetaFile.OnServer -> "Tap to download" to LucideIcon.Download
                            BetaFile.Wanted -> if (waitsForWifi) "Needs Wi-Fi" to LucideIcon.Wifi else "Downloading…" to LucideIcon.RefreshCw // ↓ is only the Download action (rule 4)
                            BetaFile.Removed -> "Removed from the server" to LucideIcon.CloudOff
                            else -> "Uploading…" to LucideIcon.RefreshCw
                        }
                        BetaThumb(label, onClick = if (b.file == BetaFile.OnServer) ({ b.mediaId?.let(vm::download) }) else null, icon = icon)
                    }
                }
                vm.compressing?.let { p -> item { BetaThumb("Compressing ${(p * 100).toInt()}%", onClick = null, icon = LucideIcon.Video) } }
            }
            vm.refused?.let { NoticeRow(it, Modifier.padding(horizontal = SizeTokens.edge), actionLabel = "OK", onAction = { vm.refused = null }) }
            val failed = media.count { it.file == BetaFile.Failed }
            if (failed > 0) NoticeRow(
                if (failed == 1) "1 upload failed" else "$failed uploads failed",
                Modifier.padding(horizontal = SizeTokens.edge),
                actionLabel = "Retry",
                onAction = vm::retryUploads,
            )
            }
            val notes = detail.beta.filter { it.type == BetaType.Note }
            if (notes.isNotEmpty()) Column(Modifier.padding(horizontal = SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionHeader("Notes", Modifier.padding(bottom = 4.dp))
                notes.forEach { n ->
                    val edit = if (n.author.id == vm.myId) ({ editingNote = n.id; note = n.text.orEmpty(); sheet = Sheet.Note }) else null
                    NoteRow(n.author.name, n.author.colorIndex, n.text.orEmpty(), onClick = edit)
                }
            }
            Column(Modifier.padding(horizontal = SizeTokens.edge)) {
                SectionHeader("Crew")
                LabelRow("Want") {
                    People(o.wanters.map { it.name to it.colorIndex }, Modifier.weight(1f))
                    StarToggle(o.starred, { vm.setStarred(!o.starred) }, if (o.starred) "Don't want it" else "Want it")
                }
                // Each climber's best: a flash beats a sent.
                val senders = logs.filter { it.style.isSend }.groupBy { it.person.id }.values.map { l -> l.maxBy { it.style.ordinal } }
                LabelRow("Sent") {
                    People(senders.map { it.person.name to it.person.colorIndex }, Modifier.weight(1f), tick = senders.singleOrNull()?.style?.label)
                }
            }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}

/** A beta item as the media viewer and the strip show it. [frame] is a video's first frame; [mine] makes it deletable. */
private fun Beta.toMediaItem(frame: String?, mine: Boolean): MediaItem {
    val path = localPath?.let(MediaFiles::absolute)
    val by = author.name.ifBlank { null }
    return when (type) {
        BetaType.Video -> MediaItem(id, durationSec?.let { "Video · ${it / 60}:${(it % 60).toString().padStart(2, '0')}" } ?: "Video", frame, video = path, author = by, authorColor = author.colorIndex, deletable = mine)
        BetaType.Youtube -> {
            val u = url.orEmpty()
            MediaItem(id, "YouTube", youtubeThumbnail(u), link = if (u.startsWith("http")) u else "https://$u", author = by, authorColor = author.colorIndex, deletable = mine)
        }
        else -> MediaItem(id, if (type == BetaType.Topo) "Topo" else "Photo", path, author = by, authorColor = author.colorIndex, deletable = mine)
    }
}

/** Who wants it or sent it, or "Nobody yet"; [tick] labels a single sender's style (Flash). */
@Composable
private fun People(people: List<Pair<String, Int>>, modifier: Modifier, tick: String? = null) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (people.isEmpty()) CtText("Nobody yet", color = CragpackTheme.colors.ink2, maxLines = 1)
        else AvatarStack(people)
        if (tick != null) {
            CtIcon(LucideIcon.Check, null, size = 18.dp, tint = CragpackTheme.colors.accentInk)
            CtText(tick, style = CragpackTheme.type.body.copy(fontWeight = FontWeight.Bold), color = CragpackTheme.colors.accentInk)
        }
    }
