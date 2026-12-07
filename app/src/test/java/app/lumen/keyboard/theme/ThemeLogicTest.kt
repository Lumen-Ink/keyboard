package app.lumen.keyboard.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ThemeLogicTest {

    private val day = LocalDate.of(2026, 6, 1)
    private val launcher = LumenColors("halloween", "", "Halloween", 1, 2, 3, listOf(1, 2, 3, 4, 5), "buh!", true)

    @Test
    fun catalogHasAllThemesWithExactColours() {
        assertEquals(
            listOf("sunset", "lagoon", "citrus", "pastel", "papaya", "meadow", "halloween", "christmas", "ski", "newyear", "easter"),
            LumenCatalog.selectable.map { it.id },
        )
        val sunset = LumenCatalog.own("sunset", day)
        assertEquals(listOf(0xFFFF6A2B.toInt(), 0xFFC9B8FF.toInt(), 0xFFE1FF52.toInt()), listOf(sunset.top, sunset.middle, sunset.bottom))
        assertEquals(0xFFA9DDF5.toInt(), LumenCatalog.own("ski", day).top)
        assertEquals("sunset", LumenCatalog.own("gibtsnicht", day).id)
    }

    @Test
    fun christmasStagesByDate() {
        fun stage(m: Int, d: Int, y: Int = 2026) = LumenCatalog.christmasStage(LocalDate.of(y, m, d))?.stage
        assertEquals(LocalDate.of(2026, 11, 29), LumenCatalog.firstAdvent(2026))
        assertNull(stage(11, 28))
        assertEquals("ADVENT_1", stage(11, 29))
        assertEquals("ADVENT_2", stage(12, 6))
        assertEquals("ADVENT_4", stage(12, 23))
        assertEquals("EVE", stage(12, 24))
        assertEquals("DAYS", stage(12, 26))
        assertNull(stage(12, 27))
        assertEquals("4. Advent auf dem 24.: Heiligabend gewinnt", "EVE", stage(12, 24, 2028))
        assertEquals("", LumenCatalog.own("christmas", day).stage)
        assertEquals(0xFFF5C24C.toInt(), LumenCatalog.own("christmas", LocalDate.of(2026, 12, 24)).top)
    }

    @Test
    fun launcherThemeOnlyWhenTrusted() {
        fun resolve(selection: String, status: BridgeStatus, fresh: LumenColors?, cached: LumenColors?) =
            resolveTheme(selection, "citrus", status, fresh, cached, day).id
        assertEquals("halloween", resolve("launcher", BridgeStatus.AVAILABLE, launcher, null))
        assertEquals("zwischengespeichert", "halloween", resolve("launcher", BridgeStatus.AVAILABLE, null, launcher))
        assertEquals("citrus", resolve("launcher", BridgeStatus.MISSING, null, launcher))
        assertEquals("citrus", resolve("launcher", BridgeStatus.UNTRUSTED, launcher, launcher))
        assertEquals("pastel", resolve("pastel", BridgeStatus.AVAILABLE, launcher, launcher))
    }

    @Test
    fun parsesRowAndRejectsUnknownVersions() {
        assertEquals(launcher, parseLauncherTheme(launcher.toRow()))
        assertNull(parseLauncherTheme(launcher.toRow() + ("version" to "2")))
        assertNull(parseLauncherTheme(launcher.toRow() + ("slabs" to "1,2")))
        assertNull(parseLauncherTheme(launcher.toRow() - "top"))
        assertEquals(emptyList<Int>(), parseLauncherTheme(launcher.toRow() + ("slabs" to ""))?.slabs)
    }
}
