package app.cragpack.feature.recap

import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.domain.format.weekdayName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.data.MediaFiles
import app.cragpack.domain.trip.Trip
import app.cragpack.designsystem.component.BigNumber
import app.cragpack.designsystem.component.ClimberStat
import app.cragpack.designsystem.component.CtCard
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtSegmented
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.DayBar
import app.cragpack.designsystem.component.GradePyramid
import app.cragpack.designsystem.component.LightStatusBarIcons
import app.cragpack.designsystem.component.PhotoSurface
import app.cragpack.designsystem.component.RecapSheet
import app.cragpack.designsystem.component.SendsPerDay
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.log.pyramid
import app.cragpack.feature.LocalGradeDisplay
import app.cragpack.feature.text
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DayOfWeek

data class RecapUi(val trip: Trip, val crewSize: Int, val recap: Recap)

class RecapViewModel(private val graph: AppGraph, private val tripId: String) : ViewModel() {
    val myId get() = graph.myId

    /** null while loading, or if the trip is gone. */
    val state = combine(
        graph.trips.observeTrip(tripId),
        graph.logs.observeTripLog(tripId),
        graph.plan.observeDays(tripId),
    ) { detail, log, days ->
        detail?.let { RecapUi(it.trip, it.crew.size, recap(log, days, it.crew)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val signedIn = graph.account.observeSignedIn().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun isSignedIn() = graph.account.isSignedIn()

    /** Share card's Copy link: the public link, now showing [png]. */
    suspend fun link(png: ByteArray): String = graph.invites.recapLink(tripId, png)
}

/**
 * Trip recap (08). The pyramid and hardest grades cover one discipline: the one with more sends, or the one picked
 * on the Boulders / Routes switch a mixed trip shows. Dock: Share recap opens the share card (28) on that discipline.
 */
@Composable
fun RecapScreen(vm: RecapViewModel, onBack: () -> Unit, onShare: (boulders: Boolean) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var picked by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val boulders = picked ?: ui?.recap?.mostlyBoulders ?: false
    CtScreen(statusBarStrip = false, dock = { CtaDock(stringResource(Res.string.share_recap), LucideIcon.Share, { onShare(boulders) }, enabled = ui != null) }) { bottom ->
        val (trip, crewSize, r) = ui ?: return@CtScreen
        LightStatusBarIcons()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap * 2)) {
            PhotoSurface(
                Modifier.fillMaxWidth(),
                RoundedCornerShape(bottomStart = RadiusTokens.lg, bottomEnd = RadiusTokens.lg),
                imagePath = trip.coverPath?.let(MediaFiles::absolute),
                seed = trip.id,
            ) {
                Column(Modifier.padding(start = SizeTokens.edge, end = SizeTokens.edge, bottom = SizeTokens.edge)) {
                    TopBar(leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) })
                    Spacer(Modifier.height(120.dp))
                    CtText(trip.name, style = CragpackTheme.type.titleXl, maxLines = 2)
                    CtText(
                        "${pluralStringResource(Res.plurals.days_count, trip.days, trip.days)} · ${pluralStringResource(Res.plurals.climbers_count, crewSize, crewSize)}",
                        Modifier.padding(top = 8.dp),
                    )
                }
            }
            Column(Modifier.padding(horizontal = SizeTokens.edge), verticalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                RecapSheet {
                    Row(verticalAlignment = Alignment.Bottom) {
                        BigNumber("${r.sends}", pluralStringResource(Res.plurals.send_word, r.sends), Modifier.weight(1f), xl = true)
                        CtText(pluralStringResource(Res.plurals.flashes_count, r.flashes, r.flashes), Modifier.padding(bottom = 6.dp))
                    }
                    if (r.mixed) CtSegmented(listOf(stringResource(Res.string.boulders), stringResource(Res.string.routes)), if (boulders) 0 else 1, { picked = it == 0 })
                    GradePyramid(r.pyramid(boulders))
                }
                CtCard(Modifier.fillMaxWidth()) {
                    SendsPerDay(
                        r.days.map { DayBar(weekdayName(it.date), it.sends, it.isRest) },
                        Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
                r.climbers.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(SizeTokens.gap)) {
                        row.forEach { c ->
                            ClimberStat(
                                c.person.name, c.person.colorIndex, c.sends,
                                c.hardest(boulders)?.let { it.text() to it.band },
                                me = c.person.id == vm.myId,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}

/** The pyramid of one discipline's sends, labelled in the scale this phone shows it in. */
@Composable
internal fun Recap.pyramid(boulders: Boolean, maxRows: Int = Int.MAX_VALUE): List<Triple<String, Int, Int>> =
    pyramid(sentGrades.filter { it.isBoulder == boulders }, LocalGradeDisplay.current.entryScale(boulders), maxRows)
        .map { Triple(it.label, it.band, it.count) }


