package app.cragpack.domain.gear

/**
 * The quick-add kinds on Add gear, each with its icon; [Other] is free-form. Stored by enum name; a kind
 * this app doesn't know (a newer app's) or none (an older app's) reads as [Other], so it still shows.
 * Their labels and default names are in feature/Text.kt.
 * Personal gear (harness, shoes) is left out on purpose.
 */
enum class GearKind {
    CrashPad, Brush, Chalk, Tape, Rope, Quickdraws, Cams, Helmet, FirstAid, Guidebook, Other;

    companion object {
        fun of(name: String?): GearKind = entries.firstOrNull { it.name == name } ?: Other
    }
}
