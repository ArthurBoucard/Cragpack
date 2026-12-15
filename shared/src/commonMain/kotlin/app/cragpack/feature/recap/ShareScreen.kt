package app.cragpack.feature.recap

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cragpack.data.MediaFiles
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.ErrorRow
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.ShareCard
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatMonthYear
import app.cragpack.domain.log.hardest
import app.cragpack.feature.SavedImage
import app.cragpack.feature.account.AccountPromptSheet
import app.cragpack.feature.account.AccountReason
import app.cragpack.feature.explainFailure
import app.cragpack.feature.rememberSaveImage
import app.cragpack.feature.rememberShareImage
import app.cragpack.feature.text
import app.cragpack.feature.toPng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Share card (28): the recap image exactly as it's shared. Save image needs no account; Copy link does (tech spec §2):
 * without one it opens the account prompt, and once signed in (here, or back from Create account) the link is copied.
 * Dock: Share opens the phone's share menu. The actions wait for the cover photo, so the image never lacks it.
 * [boulders]: the discipline the recap showed, for the card's pyramid and hardest grade.
 */
@Composable
fun ShareScreen(vm: RecapViewModel, boulders: Boolean, onClose: () -> Unit, onCreateAccount: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val card = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val share = rememberShareImage()
    val save = rememberSaveImage()
    val clipboard = LocalClipboardManager.current
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val cover = ui?.trip?.coverPath
    var photoDone by remember(cover) { mutableStateOf(false) }
    val ready = ui != null && (cover == null || photoDone)
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) } // "Saved" or "Copied", for 2 s on its button
    var error by remember { mutableStateOf<String?>(null) }
    var prompt by rememberSaveable { mutableStateOf(false) }
    var wantsLink by rememberSaveable { mutableStateOf(false) } // asked for a link before having an account
    LaunchedEffect(done) { if (done != null) { delay(2_000); done = null } }

    /** One action on the card's image at a time; [action] returns what to say on the button, [failure] what went wrong. */
    fun act(failure: suspend (Exception) -> String, action: suspend (png: ByteArray) -> String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withFrameNanos { } // the card has been drawn (and recorded) since it last changed
                val png = card.toImageBitmap().let { withContext(Dispatchers.Default) { it.toPng() } }
                done = action(png)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = failure(e)
            } finally {
                busy = false
            }
        }
    }
    fun copyLink() = act({ explainFailure(it, Res.string.error_action_recap_link) }) { png ->
        clipboard.setText(AnnotatedString(vm.link(png)))
        "Copied"
    }
    LaunchedEffect(signedIn, ready, busy) {
        if (signedIn == true && wantsLink && ready && !busy) {
            wantsLink = false
            copyLink()
        }
    }
    // Back from Create account without one: forget the link, or a later sign-in would copy one nobody asked for now.
    // Not while the prompt is up (the app was only in the background), and read now: the flow may not have caught up.
    LifecycleStartEffect(Unit) {
        if (!prompt && !vm.isSignedIn()) wantsLink = false
        onStopOrDispose {}
    }
    CtScreen(
        dock = {
            CtaDock(stringResource(Res.string.share), LucideIcon.Share, {
                act({ text(Res.string.share_failed) }) { png -> share(png); null }
            }, enabled = ready && !busy)
        },
        overlay = {
            AccountPromptSheet(
                AccountReason.Share.takeIf { prompt },
                onDismiss = { prompt = false; wantsLink = false },
                onEmail = { prompt = false; onCreateAccount() },
                onSignedIn = { prompt = false },
            )
        },
    ) { bottom ->
        val (trip, _, r) = ui ?: return@CtScreen
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = SizeTokens.edge),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TopBar(
                leading = { CtIconButton(LucideIcon.X, stringResource(Res.string.close), onClose) },
                center = { CtText(stringResource(Res.string.share), style = CragpackTheme.type.title) },
            )
            val shape = RoundedCornerShape(RadiusTokens.lg)
            CardImage(card, Modifier.fillMaxWidth().clip(shape).border(1.dp, CragpackTheme.colors.line, shape)) {
                ShareCard(
                    title = trip.name,
                    subtitle = "${formatMonthYear(trip.start)} · ${pluralStringResource(Res.plurals.days_count, trip.days, trip.days)}",
                    imagePath = trip.coverPath?.let(MediaFiles::absolute),
                    seed = trip.id,
                    sends = r.sends,
                    hardest = hardest(r.sentGrades.filter { it.isBoulder == boulders })?.let { it.text() to it.band },
                    pyramid = r.pyramid(boulders, maxRows = 3),
                    crew = r.climbers.map { it.person.name to it.person.colorIndex },
                    onPhotoDone = { photoDone = true },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                CtButton(stringResource(if (done == "Saved") Res.string.saved else Res.string.save_image), {
                    act({ text(Res.string.save_failed) }) { png ->
                        when (save(png)) {
                            SavedImage.Saved -> "Saved"
                            SavedImage.Shared -> null
                            SavedImage.Denied -> { error = text(Res.string.photos_denied); null }
                        }
                    }
                }, Modifier.weight(1f), style = CtButtonStyle.Ghost, icon = LucideIcon.Download, enabled = ready && !busy)
                CtButton(stringResource(if (done == "Copied") Res.string.copied else Res.string.copy_link), {
                    if (signedIn == true) copyLink() else { wantsLink = true; prompt = true }
                }, Modifier.weight(1f), style = CtButtonStyle.Ghost, icon = LucideIcon.Link, enabled = ready && !busy && signedIn != null)
            }
            error?.let { ErrorRow(it) }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}

/**
 * Lays [content] out at 360×450 with density 3, 1080×1350 px whatever the phone, records it into [layer]
 * (the shared image), and shows it scaled down to the width it's given.
 */
@Composable
private fun CardImage(layer: GraphicsLayer, modifier: Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.aspectRatio(360f / 450f)) {
        val scale = constraints.maxWidth / 1080f
        CompositionLocalProvider(LocalDensity provides Density(3f)) {
            Box(
                Modifier.requiredSize(360.dp, 450.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    },
            ) { content() }
        }
    }
}
