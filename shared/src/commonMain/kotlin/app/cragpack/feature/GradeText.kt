package app.cragpack.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.cragpack.designsystem.component.GradePicker
import app.cragpack.domain.grade.Grade
import app.cragpack.domain.grade.GradeDisplay
import app.cragpack.domain.grade.GradeScale
import app.cragpack.domain.objective.ClimbStyle

/** The Settings "Boulder grades" and "Route grades" choices (D7), provided once at the root of the app. */
val LocalGradeDisplay = staticCompositionLocalOf { GradeDisplay() }

/** A grade as this phone shows it. Stored grades never change (D7); only the text does. */
@Composable
@ReadOnlyComposable
fun Grade.text(): String = display(LocalGradeDisplay.current)

/** The scale new grades are picked in: the one this phone shows the style's discipline in (French and Font when as entered). */
@Composable
@ReadOnlyComposable
fun ClimbStyle.entryScale(): GradeScale = LocalGradeDisplay.current.entryScale(this == ClimbStyle.Boulder)

/** The grade picker for a [style]: every grade of its entry scale, with [grade] ringed. Used by both climb forms. */
@Composable
fun StyleGradePicker(style: ClimbStyle, grade: Grade?, onGrade: (Grade) -> Unit, modifier: Modifier = Modifier) {
    val scale = style.entryScale()
    GradePicker(Grade.all(scale).map { it.value to it.band }, grade?.valueIn(scale), { onGrade(Grade(scale, it)) }, modifier)
}

/** Switching between boulder and route clears the grade; Sport ↔ Trad keeps it. */
fun Grade?.keptFor(style: ClimbStyle): Grade? = this?.takeIf { it.isBoulder == (style == ClimbStyle.Boulder) }
