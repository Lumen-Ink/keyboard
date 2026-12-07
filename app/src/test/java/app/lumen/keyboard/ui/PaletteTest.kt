package app.lumen.keyboard.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.lumen.keyboard.theme.LumenCatalog
import app.lumen.keyboard.theme.LumenColors
import java.time.LocalDate
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    /** Alle Themes samt Weihnachtsstufen eines Jahres. */
    private val all: List<LumenColors> = LumenCatalog.selectable +
        (0..40).mapNotNull { LumenCatalog.christmasStage(LocalDate.of(2026, 11, 20).plusDays(it.toLong())) }

    private fun contrast(a: Color, b: Color): Float =
        (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    @Test
    fun keyKindsStayDistinctInEveryTheme() {
        for (theme in all) for (dark in listOf(false, true)) {
            val p = palette(theme, dark)
            val what = "${theme.id} ${theme.stage} $dark"
            assertNotEquals(what, p.letter, p.function)
            assertNotEquals(what, p.letter, p.shift)
            assertNotEquals(what, p.letter, p.enter)
            assertNotEquals(what, p.active, p.shift)
        }
    }

    @Test
    fun labelsStayReadableOnEveryKey() {
        for (theme in all) for (dark in listOf(false, true)) {
            val p = palette(theme, dark)
            val what = "${theme.id} ${theme.stage} $dark"
            assertTrue(what, contrast(p.letterInk, p.letter) >= 4.5f)
            assertTrue(what, contrast(p.activeInk, p.active) >= 4.5f)
            (listOf(p.function, p.shift, p.enter, p.accent, p.menu, p.mic) + p.plates).forEach {
                assertTrue("$what ${contrast(inkOn(it), it)}", contrast(inkOn(it), it) >= 4.5f)
            }
        }
    }

    @Test
    fun launcherDecidesLightOrDarkWhenItSaysSo() {
        val theme = LumenCatalog.selectable.first()
        assertTrue(palette(theme.copy(darkStack = true), systemDark = false).dark)
        assertTrue(!palette(theme.copy(darkStack = false), systemDark = true).dark)
    }
}
