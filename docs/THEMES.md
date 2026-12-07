# Themes und Brücke zum Lumen Launcher – Schnittstelle

Code in `theme/` (Daten und Brücke, ohne Oberfläche).

- `ThemeRepository.state: StateFlow<ThemeState>` – `selection` ("launcher" oder Theme-Kennung), `bridge`
  (AVAILABLE, MISSING, UNTRUSTED), `colors: LumenColors` (das jetzt gültige Theme).
- `select(id)`; Liste zum Anbieten: `LumenCatalog.LAUNCHER` ("Wie im Launcher", Standard) und `LumenCatalog.selectable`.
  "Wie im Launcher" nur anbieten bzw. als verfügbar zeigen, wenn `bridge == AVAILABLE`; sonst gilt die letzte eigene Wahl.
- `start()` beim Sichtbarwerden, `stop()` beim Verschwinden (zählt mit). Dazwischen wird beobachtet, sonst nichts.
- `LumenColors`: `id`, `stage`, `name`, `top`/`middle`/`bottom` (ARGB Int), `slabs` (5 oder leer), `wordmark`,
  `darkStack` (nur vom Launcher, sonst null). `LumenCatalog.own(id, datum)` für Vorschauen.
- Sicherheit: gelesen wird nur ein gleich signierter `app.lumen.launcher`; kein Internet; gespeichert werden Auswahl
  und das zuletzt gelesene Theme.
- Verdrahtet: `LumenKeyboardService.themes` (offen = beobachten). Die bisherige Einstellung `KeyboardSettings.theme` ist die Startauswahl; die Oberfläche nimmt die Farben aus `ThemeRepository.state.colors` (ein gemeinsamer Speicher: `ime/SharedThemes.kt`).
