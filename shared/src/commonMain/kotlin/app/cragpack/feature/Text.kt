package app.cragpack.feature

import androidx.compose.runtime.Composable
import app.cragpack.domain.gear.GearKind
import app.cragpack.domain.log.LogStyle
import app.cragpack.domain.objective.ClimbStyle
import app.cragpack.domain.trip.Person
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.rememberResourceEnvironment
import org.jetbrains.compose.resources.stringResource

/*
 * Text outside composition (ViewModels, toasts, share text) must be in the language the screens are in, which can
 * differ from the phone's (Settings → Language). App() keeps [environment] current; getString without it would use
 * the phone's language.
 */
private var environment: ResourceEnvironment? = null

/** Called by App() inside the app's locale. */
@Composable
fun ProvideTextEnvironment() {
    environment = rememberResourceEnvironment()
}

suspend fun text(res: StringResource, vararg args: Any): String =
    environment?.let { getString(it, res, *args) } ?: getString(res, *args)

suspend fun text(res: PluralStringResource, count: Int, vararg args: Any): String =
    environment?.let { getPluralString(it, res, count, *args) } ?: getPluralString(res, count, *args)

val ClimbStyle.res: StringResource get() = when (this) {
    ClimbStyle.Boulder -> Res.string.style_boulder
    ClimbStyle.Sport -> Res.string.style_sport
    ClimbStyle.Trad -> Res.string.style_trad
}

val LogStyle.res: StringResource get() = when (this) {
    LogStyle.Attempt -> Res.string.log_attempt
    LogStyle.Sent -> Res.string.log_sent
    LogStyle.Flash -> Res.string.log_flash
}

@Composable fun ClimbStyle.label() = stringResource(res)
@Composable fun LogStyle.label() = stringResource(res)

/** For lists and filters: you have no name until you create an account. */
@Composable fun Person.label() = name.ifBlank { stringResource(Res.string.you) }

/** The tile label on Add gear ("Draws", so it fits on 360dp). */
@Composable fun GearKind.label() = stringResource(
    when (this) {
        GearKind.CrashPad -> Res.string.gear_crash_pad
        GearKind.Brush -> Res.string.gear_brush
        GearKind.Chalk -> Res.string.gear_chalk
        GearKind.Tape -> Res.string.gear_tape
        GearKind.Rope -> Res.string.gear_rope
        GearKind.Quickdraws -> Res.string.gear_draws
        GearKind.Cams -> Res.string.gear_cams
        GearKind.Helmet -> Res.string.gear_helmet
        GearKind.FirstAid -> Res.string.gear_first_aid
        GearKind.Guidebook -> Res.string.gear_guidebook
        GearKind.Other -> Res.string.gear_other
    },
)

/** The name a new item of this kind gets unless the climber types one ("Crash pads"); blank for Other. */
@Composable fun GearKind.defaultName() = when (this) {
    GearKind.CrashPad -> stringResource(Res.string.gear_crash_pad_name)
    GearKind.Brush -> stringResource(Res.string.gear_brush_name)
    GearKind.Chalk -> stringResource(Res.string.gear_chalk_name)
    GearKind.Tape -> stringResource(Res.string.gear_tape_name)
    GearKind.Rope -> stringResource(Res.string.gear_rope_name)
    GearKind.Quickdraws -> stringResource(Res.string.gear_draws_name)
    GearKind.Cams -> stringResource(Res.string.gear_cams_name)
    GearKind.Helmet -> stringResource(Res.string.gear_helmet_name)
    GearKind.FirstAid -> stringResource(Res.string.gear_first_aid_name)
    GearKind.Guidebook -> stringResource(Res.string.gear_guidebook_name)
    GearKind.Other -> ""
}
