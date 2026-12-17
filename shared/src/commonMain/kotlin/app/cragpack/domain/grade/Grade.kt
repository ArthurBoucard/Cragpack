package app.cragpack.domain.grade

/** Font and V grade boulders; French and YDS grade routes (sport and trad). */
enum class GradeScale(val isBoulder: Boolean) { Font(true), V(true), French(false), YDS(false) }

/** User setting: the scale each discipline is shown in, null = as entered. Never changes what is stored (D7). */
data class GradeDisplay(val boulders: GradeScale? = null, val routes: GradeScale? = null) {
    init {
        require(boulders?.isBoulder != false && routes?.isBoulder != true) { "Wrong discipline: $boulders / $routes" }
    }

    /** The scale new grades of a discipline are picked in: the one shown, else Font or French. */
    fun entryScale(boulder: Boolean): GradeScale = if (boulder) boulders ?: GradeScale.Font else routes ?: GradeScale.French
}

/** [order]: position in its own scale's table, which breaks [index] ties (YDS 5.11b and 5.11c are both 6c+). */
internal class GradeRow(val band: Int, val index: Int, val order: Int, val equivalent: String?)

/** A grade stored exactly as entered: scale + value (D7). Use [Grade.of] for untrusted input. */
data class Grade(val scale: GradeScale, val value: String) {
    // A stored grade this version doesn't know (from an older grade table, or a newer app) still shows, as entered:
    // its band is its first digit and it sorts easiest. Throwing here took down every screen that lists it.
    private val row: GradeRow = table(scale)[value]
        ?: GradeRow(band = value.firstOrNull(Char::isDigit)?.digitToInt()?.coerceIn(1, 9) ?: 1, index = -1, order = -1, equivalent = null)

    /** Colour band 1..9: the first digit; V and YDS take their Font / French equivalent's band (D8). */
    val band: Int get() = row.band

    /** Sort order within one discipline. Font and V share boulder indexes; French and YDS share route indexes. */
    val sortIndex: Int get() = row.index

    val isBoulder: Boolean get() = scale.isBoulder

    /** This grade's text in [target], a scale of its own discipline; another discipline's scale leaves it as entered. */
    fun valueIn(target: GradeScale): String =
        if (target == scale || target.isBoulder != isBoulder) value else row.equivalent ?: value

    fun display(setting: GradeDisplay): String = valueIn((if (isBoulder) setting.boulders else setting.routes) ?: scale)

    companion object {
        /** Easiest first, within one discipline. */
        val easiestFirst: Comparator<Grade> = compareBy<Grade>({ it.sortIndex }, { it.row.order })

        fun of(scale: GradeScale, value: String): Grade? = if (value in table(scale)) Grade(scale, value) else null

        /** Every grade of a scale in sort order, for the grade picker. */
        fun all(scale: GradeScale): List<Grade> = table(scale).keys.map { Grade(scale, it) }

        private fun table(scale: GradeScale): Map<String, GradeRow> = when (scale) {
            GradeScale.Font -> GradeTable.font
            GradeScale.V -> GradeTable.v
            GradeScale.French -> GradeTable.french
            GradeScale.YDS -> GradeTable.yds
        }
    }
}
