package app.lumen.keyboard.ime

import android.content.Context
import app.lumen.keyboard.KeyboardSettings
import app.lumen.keyboard.theme.ThemeRepository

/** Ein Theme-Speicher für Tastatur und Einrichtung: Eine Wahl dort gilt sofort auch hier. */
internal object SharedThemes {
    private var repository: ThemeRepository? = null

    fun of(context: Context): ThemeRepository = repository ?: context.applicationContext.let { app ->
        ThemeRepository(app) { KeyboardSettings.theme(app) }.also { repository = it }
    }
}
