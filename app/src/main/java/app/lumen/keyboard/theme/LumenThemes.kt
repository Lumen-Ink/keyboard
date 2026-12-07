package app.lumen.keyboard.theme

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/*
 * Die Themes des Lumen Launchers als reine Daten (ARGB), siehe docs/THEMES.md. Werte aus dem Launcher.
 */

data class LumenColors(
    val id: String,
    /** Nur Weihnachten: ADVENT_1 … ADVENT_4, EVE, DAYS; sonst leer. */
    val stage: String,
    val name: String,
    val top: Int,
    val middle: Int,
    val bottom: Int,
    /** Fünf Plattenfarben (Sehen, Reden, Machen, Spielen, System) oder leer. */
    val slabs: List<Int> = emptyList(),
    val wordmark: String = "lumen",
    /** Nur vom Launcher: dunkler App-Stapel. null = die App entscheidet selbst. */
    val darkStack: Boolean? = null,
)

private fun argb(rgb: Long): Int = (0xFF000000L or rgb).toInt()

object LumenCatalog {
    /** Auswahl "Wie im Launcher". */
    const val LAUNCHER = "launcher"
    const val DEFAULT_OWN = "sunset"

    private val orange = argb(0xFF6A2B)
    private val lavender = argb(0xC9B8FF)
    private val lime = argb(0xE1FF52)
    private val sky = argb(0x86D3FF)
    private val cream = argb(0xF3EEE3)

    private fun plain(id: String, name: String, top: Int, middle: Int, bottom: Int) = LumenColors(id, "", name, top, middle, bottom)

    val colorThemes = listOf(
        plain("sunset", "Abendrot", orange, lavender, lime),
        plain("lagoon", "Lagune", sky, cream, orange),
        plain("citrus", "Zitrus", lime, sky, lavender),
        plain("pastel", "Pastell", lavender, cream, sky),
        plain("papaya", "Papaya", cream, orange, lavender),
        plain("meadow", "Wiese", lime, lavender, orange),
    )

    private fun season(id: String, name: String, top: Long, middle: Long, bottom: Long, slabs: List<Int>, wordmark: String) =
        LumenColors(id, "", name, argb(top), argb(middle), argb(bottom), slabs, wordmark)

    private val halloween = season(
        "halloween", "Halloween", 0xFF7A1A, 0xB99CFF, 0xC6F432,
        listOf(argb(0xFF7A1A), argb(0xB99CFF), argb(0xC6F432), argb(0xE8E8E8), cream), "buh!",
    )
    private val christmas = season(
        "christmas", "Weihnachten", 0xE5483F, 0xF6EFE2, 0x8FD19E,
        listOf(argb(0xFF6B5E), argb(0xF5C24C), argb(0x8FD19E), argb(0xBFE3F2), argb(0xF6EFE2)), "frohes fest",
    )
    private val ski = season(
        "ski", "Skiurlaub", 0xA9DDF5, 0xF6F8FA, 0xFF4B3E,
        listOf(argb(0x6FB6FF), argb(0xFF6B5E), argb(0xA9DDF5), argb(0xFFE45C), argb(0xF6F8FA)), "ab auf die piste",
    )
    private val newYear = season(
        "newyear", "Silvester", 0xF2C14E, 0xFF6FB5, 0x8FA6FF,
        listOf(argb(0xFF6FB5), argb(0x8FA6FF), argb(0xF2C14E), argb(0x7FE0C8), cream), "prosit",
    )
    private val easter = season(
        "easter", "Ostern", 0xFFE680, 0xFFC1DA, 0xA8E6C9,
        listOf(argb(0xFFC7A8), argb(0xD9C2FF), argb(0xA8E6C9), argb(0xB8E1FF), cream), "frohe ostern",
    )

    val seasons = listOf(halloween, christmas, ski, newYear, easter)

    /** Alle wählbaren Kennungen in Anzeigereihenfolge (ohne [LAUNCHER]). */
    val selectable: List<LumenColors> = colorThemes + seasons

    /** Der 4. Advent ist der letzte Sonntag vor dem 25. Dezember. */
    fun firstAdvent(year: Int): LocalDate =
        LocalDate.of(year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)).minusWeeks(3)

    /** Weihnachtsstufe an diesem Tag, null außerhalb der Weihnachtszeit. */
    fun christmasStage(date: LocalDate): LumenColors? {
        val first = firstAdvent(date.year)
        if (date.isBefore(first) || date.isAfter(LocalDate.of(date.year, 12, 26))) return null
        fun stage(stage: String, name: String, wordmark: String) = christmas.copy(stage = stage, name = name, wordmark = wordmark)
        val gold = argb(0xF5C24C)
        val red = argb(0xE5483F)
        val fir = argb(0x8FD19E)
        return when {
            !date.isBefore(LocalDate.of(date.year, 12, 25)) -> stage("DAYS", "Feiertage", "frohes fest").copy(top = fir, middle = gold, bottom = red)
            date.dayOfMonth == 24 && date.monthValue == 12 -> stage("EVE", "Heiligabend", "heiligabend").copy(top = gold, middle = red, bottom = fir)
            else -> {
                val week = ((date.toEpochDay() - first.toEpochDay()) / 7).toInt().coerceIn(0, 3) + 1
                stage("ADVENT_$week", "$week. Advent", "$week. advent")
            }
        }
    }

    /** Eigenes Theme zur Kennung; Weihnachten zeigt in der Weihnachtszeit die Stufe des Tages. */
    fun own(id: String?, date: LocalDate): LumenColors {
        val theme = selectable.firstOrNull { it.id == id } ?: colorThemes.first()
        return if (theme.id == christmas.id) christmasStage(date) ?: theme else theme
    }
}

/** Wie die Brücke gerade steht. */
enum class BridgeStatus {
    AVAILABLE,
    /** Launcher fehlt oder ist zu alt. */
    MISSING,
    /** Anders signiert, z. B. eine öffentliche Fassung: wird nicht gelesen. */
    UNTRUSTED,
}

/**
 * Welches Theme gilt. "Wie im Launcher": frisch gelesen, sonst zuletzt gelesen – aber nur, solange der
 * Launcher gleich signiert da ist. In allen anderen Fällen die eigene Auswahl.
 */
fun resolveTheme(
    selection: String,
    ownChoice: String,
    status: BridgeStatus,
    fresh: LumenColors?,
    cached: LumenColors?,
    date: LocalDate,
): LumenColors {
    if (selection != LumenCatalog.LAUNCHER) return LumenCatalog.own(selection, date)
    val fromLauncher = if (status == BridgeStatus.AVAILABLE) fresh ?: cached else null
    return fromLauncher ?: LumenCatalog.own(ownChoice, date)
}

/** Eine Zeile des Launchers (Spalte → Wert). null = unbekannte Version oder unvollständig. */
fun parseLauncherTheme(row: Map<String, String?>): LumenColors? {
    if (row["version"] != "1") return null
    val slabsText = row["slabs"].orEmpty()
    val slabs = if (slabsText.isEmpty()) emptyList() else slabsText.split(",").map { it.toIntOrNull() ?: return null }
    if (slabs.isNotEmpty() && slabs.size != 5) return null
    return LumenColors(
        id = row["id"]?.takeIf { it.isNotEmpty() } ?: return null,
        stage = row["stage"].orEmpty(),
        name = row["name"] ?: return null,
        top = row["top"]?.toIntOrNull() ?: return null,
        middle = row["middle"]?.toIntOrNull() ?: return null,
        bottom = row["bottom"]?.toIntOrNull() ?: return null,
        slabs = slabs,
        wordmark = row["wordmark"] ?: "lumen",
        darkStack = row["darkStack"]?.let { it == "1" },
    )
}

/** Für den Zwischenspeicher: dieselben Spalten wie vom Launcher. */
fun LumenColors.toRow(): Map<String, String?> = mapOf(
    "version" to "1", "id" to id, "stage" to stage, "name" to name, "top" to top.toString(), "middle" to middle.toString(),
    "bottom" to bottom.toString(), "slabs" to slabs.joinToString(","), "wordmark" to wordmark,
    "darkStack" to darkStack?.let { if (it) "1" else "0" },
)
