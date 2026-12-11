package app.cragpack.domain.gear

/**
 * The quick-add kinds on Add gear, each with its icon; [Other] is free-form. Stored by enum name; a kind
 * this app doesn't know (a newer app's) or none (an older app's) reads as [Other], so it still shows.
 * Personal gear (harness, shoes) is left out on purpose.
 */
enum class GearKind(val label: String, val defaultName: String) {
    CrashPad("Crash pad", "Crash pads"),
    Brush("Brush", "Brushes"),
    Chalk("Chalk", "Chalk"),
    Tape("Tape", "Tape"),
    Rope("Rope", "Rope"),
    Quickdraws("Draws", "Quickdraws"),
    Cams("Cams", "Cams"),
    Helmet("Helmet", "Helmets"),
    FirstAid("First aid", "First-aid kit"),
    Guidebook("Guidebook", "Guidebook"),
    Other("Other", "");

    companion object {
        fun of(name: String?): GearKind = entries.firstOrNull { it.name == name } ?: Other
    }
}
