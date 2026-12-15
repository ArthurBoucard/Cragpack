package app.cragpack.feature.join

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import app.cragpack.designsystem.component.ErrorRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.designsystem.component.Avatar
import app.cragpack.designsystem.component.AvatarSize
import app.cragpack.designsystem.component.AvatarStack
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtIcon
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.CtSwitchRow
import app.cragpack.domain.settings.formatBytes
import app.cragpack.designsystem.component.LightStatusBarIcons
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.EmptyState
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.format.formatDateRange
import app.cragpack.domain.invite.InviteExpiredException
import app.cragpack.domain.invite.InvitePreview
import app.cragpack.feature.account.AccountPromptSheet
import app.cragpack.feature.explainFailure
import app.cragpack.feature.account.AccountReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface JoinState {
    data object Loading : JoinState
    data class Open(val preview: InvitePreview) : JoinState
    data object Expired : JoinState
    data object Unavailable : JoinState
}

class JoinViewModel(private val graph: AppGraph, private val token: String) : ViewModel() {
    var state by mutableStateOf<JoinState>(JoinState.Loading)
    var joining by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** "Save offline": on by default (docs/03, screen 10). */
    var saveOffline by mutableStateOf(true)

    /** The account prompt is up: join as soon as there's an account. */
    var askingForAccount by mutableStateOf(false)

    /** Set once joined: the screen moves on, to the trip or (when it isn't on the phone yet) to Trips home. */
    var joined by mutableStateOf<Joined?>(null)

    class Joined(val tripOnPhone: String?, val saving: Boolean)

    init {
        load()
        viewModelScope.launch {
            graph.account.observeSignedIn().collect { signedIn -> if (signedIn && askingForAccount) join() }
        }
    }

    /** The dock's Join trip: straight in with an account, through the account prompt without one (D4). */
    fun onJoin() = viewModelScope.launch {
        if (graph.account.observeSignedIn().first()) join() else askingForAccount = true
    }

    fun load() = viewModelScope.launch {
        state = JoinState.Loading
        state = try {
            JoinState.Open(graph.invites.preview(token))
        } catch (e: CancellationException) {
            throw e
        } catch (_: InviteExpiredException) {
            JoinState.Expired
        } catch (_: Exception) {
            JoinState.Unavailable
        }
    }

    private suspend fun join() {
        if (joining) return
        askingForAccount = false
        joining = true
        error = null
        try {
            val trip = graph.invites.join(token)
            if (saveOffline) withContext(Dispatchers.IO) { graph.media.saveOffline(trip) }
            joined = Joined(trip.takeIf { graph.trips.observeTrip(it).first() != null }, saveOffline)
        } catch (e: CancellationException) {
            throw e
        } catch (_: InviteExpiredException) {
            state = JoinState.Expired
        } catch (e: Exception) {
            error = explainFailure(e, Res.string.error_action_join)
        } finally {
            joining = false
        }
    }
}

/**
 * Join (10) and Invite expired (17). Opened from an invite link (pasted, or opened on Android). Joining needs
 * an account (D4): the prompt comes first, and the join carries on once signed in.
 * With Save offline on, joining goes on to Saving offline (11).
 */
@Composable
fun JoinScreen(vm: JoinViewModel, onJoined: (tripId: String, saving: Boolean) -> Unit, onTrips: () -> Unit, onCreateAccount: () -> Unit) {
    var prompt by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.askingForAccount) { prompt = vm.askingForAccount }
    LaunchedEffect(vm.joined) { vm.joined?.let { j -> j.tripOnPhone?.let { onJoined(it, j.saving) } ?: onTrips() } }
    when (val state = vm.state) {
        JoinState.Expired -> Expired(onTrips)
        else -> CtScreen(
            statusBarStrip = false,
            dock = (state as? JoinState.Open)?.let { { CtaDock(stringResource(Res.string.join_trip), LucideIcon.ArrowRight, { vm.onJoin() }, enabled = !vm.joining) } },
            overlay = {
                AccountPromptSheet(
                    AccountReason.Join.takeIf { prompt },
                    onDismiss = { vm.askingForAccount = false },
                    onEmail = { prompt = false; onCreateAccount() },
                    // Signed in with Google: the view model sees the account and joins (which closes the sheet).
                    onSignedIn = {},
                )
            },
        ) {
            when (state) {
                is JoinState.Open -> Invitation(state.preview, vm.error, vm.saveOffline) { vm.saveOffline = it }
                JoinState.Unavailable -> Message(stringResource(Res.string.join_unavailable), stringResource(Res.string.check_connection)) {
                    CtButton(stringResource(Res.string.try_again), { vm.load() }, style = CtButtonStyle.Ghost)
                }
                else -> Message(stringResource(Res.string.opening_invite))
            }
        }
    }
}

@Composable
private fun Invitation(p: InvitePreview, error: String?, saveOffline: Boolean, onSaveOffline: (Boolean) -> Unit) {
    LightStatusBarIcons()
    Column(verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
        PhotoSurface(Modifier.fillMaxWidth().fillMaxHeight(0.6f), RoundedCornerShape(bottomStart = RadiusTokens.lg, bottomEnd = RadiusTokens.lg)) {
            CtText("Cragpack", Modifier.statusBarsPadding().padding(SizeTokens.edge), style = CragpackTheme.type.title)
            Column(Modifier.align(Alignment.BottomStart).padding(SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val (inviter, color) = p.inviter
                    Avatar(inviter, color)
                    CtText(if (inviter.isBlank()) stringResource(Res.string.youre_invited) else stringResource(Res.string.invited_you, inviter))
                }
                CtText(p.name, Modifier.padding(top = 8.dp), style = CragpackTheme.type.titleXl)
                CtText(listOf(p.crag, formatDateRange(p.start, p.end)).filter { it.isNotBlank() }.joinToString(" · "))
                AvatarStack(p.crew, Modifier.padding(top = 8.dp), size = AvatarSize.Xl)
            }
        }
        CtSwitchRow(
            if (p.mediaBytes > 0) stringResource(Res.string.save_offline_size, formatBytes(p.mediaBytes)) else stringResource(Res.string.trip_save_offline), saveOffline, onSaveOffline, Modifier.padding(horizontal = SizeTokens.edge))
        error?.let { ErrorRow(it, Modifier.padding(horizontal = SizeTokens.edge)) }
    }
}

/** Invite expired (17): the link was reset, or the trip is gone. */
@Composable
private fun Expired(onTrips: () -> Unit) {
    CtScreen(dock = { CtaDock(stringResource(Res.string.go_to_my_trips), LucideIcon.ArrowRight, onTrips) }) {
        Message(stringResource(Res.string.link_expired), stringResource(Res.string.ask_new_link), icon = LucideIcon.Link)
    }
}

/** The wordmark, then a message in the middle (Invite expired and the in-between states). */
@Composable
private fun Message(title: String, text: String? = null, icon: LucideIcon? = null, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(SizeTokens.edge)) {
        CtText("Cragpack", style = CragpackTheme.type.title)
        // Card above the middle, clear of the dock, as in mock 17.
        Spacer(Modifier.weight(0.3f))
        EmptyState(title, Modifier.fillMaxWidth().weight(1f), text = text, icon = icon, action = action)
        Spacer(Modifier.weight(0.8f))
    }
}
