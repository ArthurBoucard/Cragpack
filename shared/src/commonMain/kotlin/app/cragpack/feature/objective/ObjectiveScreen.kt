package app.cragpack.feature.objective

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.feature.label
import app.cragpack.feature.res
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

    fun today() = graph.today()

    /** Files can't be added once the server no longer keeps them: says why ([keptLine]) instead (links and notes still go). */
    fun canAddFiles(keptLine: String?): Boolean {
        val until = keptUntil.value ?: return true
        if (graph.today() <= until) return true
        refused = keptLine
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
        toast = if (undo.added == null) text(Res.string.log_toast_removed, text(style.res).lowercase(), name) else text(Res.string.log_toast, text(style.res), name)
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
            refused = text(
                when (e.why) {
                    MediaFiles.Why.UnreadableVideo -> Res.string.refused_unreadable_video
                    MediaFiles.Why.TooLong -> Res.string.refused_too_long
                    MediaFiles.Why.NotCompressed -> Res.string.refused_not_compressed
                    MediaFiles.Why.UnreadableImage -> Res.string.refused_unreadable_image
                    MediaFiles.Why.TooBig -> Res.string.refused_too_big
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            refused = text(Res.string.refused_other)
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
    val keptLine = keptUntil?.let { until ->
        stringResource(if (vm.today() <= until) Res.string.beta_kept_until else Res.string.beta_no_longer_kept, formatDayShort(until))
    }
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
                listOf(
                    if (attempts > 0) stringResource(Res.string.log_attempt_n, attempts) else LogStyle.Attempt.label(),
                    LogStyle.Sent.label(),
                    LogStyle.Flash.label(),
                ),
                on = when { LogStyle.Flash in mine -> 2; LogStyle.Sent in mine -> 1; else -> null },
                onClick = { vm.log(LogStyle.entries[it]) },
            )
        },
        overlay = {
            CtToast(vm.toast, stringResource(Res.string.undo), vm::undoLog) { vm.toast = null }
            CtBottomSheet(sheet == Sheet.AddBeta, stringResource(Res.string.add_beta), { sheet = null }) {
                CtTextField(
                    link, { link = it }, stringResource(Res.string.youtube_link), placeholder = "youtu.be/…", mono = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailing = {
                        CtButton(stringResource(Res.string.add), { vm.addYoutube(link); link = ""; sheet = null }, style = CtButtonStyle.Accent, size = CtButtonSize.Sm, enabled = isYoutubeLink(link))
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                    CtOption(stringResource(Res.string.beta_video), LucideIcon.Video, { sheet = null; if (vm.canAddFiles(keptLine)) videos.launch() }, Modifier.weight(1f))
                    CtOption(stringResource(Res.string.beta_photo), LucideIcon.Image, { sheet = null; pickingType = BetaType.Photo; if (vm.canAddFiles(keptLine)) images.launch() }, Modifier.weight(1f))
                    CtOption(stringResource(Res.string.beta_topo), LucideIcon.FileText, { sheet = null; pickingType = BetaType.Topo; if (vm.canAddFiles(keptLine)) images.launch() }, Modifier.weight(1f))
                    CtOption(stringResource(Res.string.beta_note), LucideIcon.NotebookPen, { editingNote = null; note = ""; sheet = Sheet.Note }, Modifier.weight(1f))
                }
                keptLine?.let { CtText(it, color = CragpackTheme.colors.ink2) }
            }
            val editing = editingNote
            CtBottomSheet(sheet == Sheet.Note, stringResource(if (editing == null) Res.string.add_note else Res.string.edit_note), { sheet = null }) {
                CtTextField(note, { note = it }, stringResource(Res.string.beta_note), placeholder = stringResource(Res.string.note_hint), area = true)
                if (editing == null) {
                    CtButton(stringResource(Res.string.add_note), { vm.addNote(note); note = ""; sheet = null }, size = CtButtonSize.Wide, enabled = note.isNotBlank())
                } else {
                    CtButton(stringResource(Res.string.save_note), { vm.editNote(editing, note); note = ""; sheet = null }, size = CtButtonSize.Wide, enabled = note.isNotBlank())
                    CtButton(stringResource(Res.string.delete_note), { sheet = Sheet.DeleteNote }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide)
                }
            }
            // A note has no Undo, so deleting it asks first (design rule 11).
            CtConfirmDialog(
                sheet == Sheet.DeleteNote && editing != null, stringResource(Res.string.delete_note_q), stringResource(Res.string.gone_for_everyone), stringResource(Res.string.delete),
                onConfirm = { editing?.let(vm::deleteBeta); note = ""; sheet = null },
                onDismiss = { sheet = Sheet.Note },
            )
            CtBottomSheet(sheet == Sheet.More, ui?.objective?.name.orEmpty(), { sheet = null }) {
                CtButton(stringResource(Res.string.edit), { sheet = null; onEdit() }, style = CtButtonStyle.Ghost, size = CtButtonSize.Wide)
                CtButton(stringResource(Res.string.delete_project), { sheet = null; vm.delete(); onBack() }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide)
            }
            MediaViewer(mediaItems, viewing, onDismiss = { viewing = null }, onDelete = { deleting = it })
            // After the viewer so it shows on top of it. No Undo here either, so it asks first.
            val d = deleting
            CtConfirmDialog(
                d != null,
                stringResource(
                    when (media.firstOrNull { it.id == d?.id }?.type) {
                        BetaType.Youtube -> Res.string.delete_youtube_q
                        BetaType.Video -> Res.string.delete_video_q
                        BetaType.Topo -> Res.string.delete_topo_q
                        else -> Res.string.delete_photo_q
                    },
                ),
                stringResource(Res.string.gone_for_everyone_media), stringResource(Res.string.delete),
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
                        leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                        center = { SyncStatusPill(LocalSyncStatus.current) },
                        trailing = { CtIconButton(LucideIcon.EllipsisVertical, stringResource(Res.string.more), { sheet = Sheet.More }) },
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
            SectionHeader(stringResource(Res.string.beta_title), Modifier.padding(horizontal = SizeTokens.edge), count = media.size.takeIf { it > 0 })
            LazyRow(contentPadding = PaddingValues(horizontal = SizeTokens.edge), horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                item { AddBetaThumb({ sheet = Sheet.AddBeta }) }
                items(media, key = { it.id }) { b ->
                    val i = viewable.indexOf(b)
                    if (i >= 0) {
                        val item = mediaItems[i]
                        BetaThumb(
                            if (b.file == BetaFile.Queued && waitsForWifi) stringResource(Res.string.needs_wifi) else item.label,
                            onClick = { viewing = i },
                            imagePath = item.image,
                            icon = if (b.type == BetaType.Video || b.type == BetaType.Youtube) LucideIcon.Play else null,
                            onlineOnly = b.type == BetaType.Youtube,
                        )
                    } else {
                        val (label, icon) = when (b.file) {
                            BetaFile.OnServer -> stringResource(Res.string.tap_to_download) to LucideIcon.Download
                            BetaFile.Wanted -> if (waitsForWifi) stringResource(Res.string.needs_wifi) to LucideIcon.Wifi else stringResource(Res.string.downloading) to LucideIcon.RefreshCw // ↓ is only the Download action (rule 4)
                            BetaFile.Removed -> stringResource(Res.string.removed_from_server) to LucideIcon.CloudOff
                            else -> stringResource(Res.string.uploading) to LucideIcon.RefreshCw
                        }
                        BetaThumb(label, onClick = if (b.file == BetaFile.OnServer) ({ b.mediaId?.let(vm::download) }) else null, icon = icon)
                    }
                }
                vm.compressing?.let { p -> item { BetaThumb(stringResource(Res.string.compressing, (p * 100).toInt()), onClick = null, icon = LucideIcon.Video) } }
            }
            vm.refused?.let { NoticeRow(it, Modifier.padding(horizontal = SizeTokens.edge), actionLabel = stringResource(Res.string.ok), onAction = { vm.refused = null }) }
            val failed = media.count { it.file == BetaFile.Failed }
            if (failed > 0) NoticeRow(
                pluralStringResource(Res.plurals.uploads_failed, failed, failed),
                Modifier.padding(horizontal = SizeTokens.edge),
                actionLabel = stringResource(Res.string.retry),
                onAction = vm::retryUploads,
            )
            }
            val notes = detail.beta.filter { it.type == BetaType.Note }
            if (notes.isNotEmpty()) Column(Modifier.padding(horizontal = SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionHeader(stringResource(Res.string.notes_title), Modifier.padding(bottom = 4.dp))
                notes.forEach { n ->
                    val edit = if (n.author.id == vm.myId) ({ editingNote = n.id; note = n.text.orEmpty(); sheet = Sheet.Note }) else null
                    NoteRow(n.author.name, n.author.colorIndex, n.text.orEmpty(), onClick = edit)
                }
            }
            Column(Modifier.padding(horizontal = SizeTokens.edge)) {
                SectionHeader(stringResource(Res.string.crew_title))
                LabelRow(stringResource(Res.string.label_want)) {
                    People(o.wanters.map { it.name to it.colorIndex }, Modifier.weight(1f))
                    StarToggle(o.starred, { vm.setStarred(!o.starred) }, stringResource(if (o.starred) Res.string.dont_want_it else Res.string.want_it))
                }
                // Each climber's best: a flash beats a sent.
                val senders = logs.filter { it.style.isSend }.groupBy { it.person.id }.values.map { l -> l.maxBy { it.style.ordinal } }
                LabelRow(stringResource(Res.string.label_sent)) {
                    People(senders.map { it.person.name to it.person.colorIndex }, Modifier.weight(1f), tick = senders.singleOrNull()?.style?.label())
                }
            }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}

/** A beta item as the media viewer and the strip show it. [frame] is a video's first frame; [mine] makes it deletable. */
@Composable
private fun Beta.toMediaItem(frame: String?, mine: Boolean): MediaItem {
    val path = localPath?.let(MediaFiles::absolute)
    val by = author.name.ifBlank { null }
    return when (type) {
        BetaType.Video -> MediaItem(id, durationSec?.let { stringResource(Res.string.beta_video_length, "${it / 60}:${(it % 60).toString().padStart(2, '0')}") } ?: stringResource(Res.string.beta_video), frame, video = path, author = by, authorColor = author.colorIndex, deletable = mine)
        BetaType.Youtube -> {
            val u = url.orEmpty()
            MediaItem(id, stringResource(Res.string.beta_youtube), youtubeThumbnail(u), link = if (u.startsWith("http")) u else "https://$u", author = by, authorColor = author.colorIndex, deletable = mine)
        }
        else -> MediaItem(id, stringResource(if (type == BetaType.Topo) Res.string.beta_topo else Res.string.beta_photo), path, author = by, authorColor = author.colorIndex, deletable = mine)
    }
}

/** Who wants it or sent it, or "Nobody yet"; [tick] labels a single sender's style (Flash). */
@Composable
private fun People(people: List<Pair<String, Int>>, modifier: Modifier, tick: String? = null) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (people.isEmpty()) CtText(stringResource(Res.string.nobody_yet), color = CragpackTheme.colors.ink2, maxLines = 1)
        else AvatarStack(people)
        if (tick != null) {
            CtIcon(LucideIcon.Check, null, size = 18.dp, tint = CragpackTheme.colors.accentInk)
            CtText(tick, style = CragpackTheme.type.body.copy(fontWeight = FontWeight.Bold), color = CragpackTheme.colors.accentInk)
        }
    }
