# Funktionen der Tastatur – Schnittstelle für die Oberfläche

Alles läuft über `KeyboardState` (lesen) und `onAction(KeyAction)` (auslösen). Gezeichnet in `ui/ToolStrip.kt` (Leiste, Bereiche, Einhandrand).

## Tasten
- `Key.hint`: klein auf der Taste zeigen (zeichnet `KeyCap` noch nicht; das übernimmt Design). Erste Wahl beim langen Drücken.
- Komma/Punkt auf N/M, „!“ „?“ auf V/B, ß als eigene Taste und auf S. Doppel-Leertaste schreibt „. “.
- Globus: `NextKeyboard`, wenn Android den Wechsel verlangt, sonst `KeyboardPicker`.

## Werkzeugleiste
- Auslösen: `KeyAction.Tool(ToolAction)`: MENU, CLIPBOARD, EMOJI, CURSOR, ONE_HANDED, INCOGNITO, SETTINGS, VOICE.
- Zustand: `panel` (NONE, MENU, CLIPBOARD, EDIT), `KeyAction.ClosePanel`; `oneHanded` (OFF, RIGHT, LEFT);
  `incognito` / `incognitoActive` (auch durch das Feld, `IME_FLAG_NO_PERSONALIZED_LEARNING`); `voiceAvailable`
  (sonst Knopf aus und Hinweis).
- Cursor: `KeyAction.Edit(EditAction)`; `selecting` zeigt den Markieren-Modus.
- Zwischenablage: `clips` (nur bei offenem Panel und entsperrtem Gerät, sonst `clipsLocked`), `PasteClip`, `RemoveClip`, `ClearClips`, `ClipboardEnabled`.

## Datenschutz: die einzige Stelle, die Inhalte speichert
Der Verlauf der Zwischenablage liegt nur im App-Speicher (`noBackupFilesDir/clipboard.json`), höchstens 20 Einträge
bis 5000 Zeichen, 1 Stunde lang. Abgelaufenes wird bei der nächsten Tastatur-Nutzung gelöscht (kein Wecker, kein
Hintergrunddienst). Aufgenommen wird nur, solange der Tastaturdienst läuft, und nie: während ein Passwortfeld aktiv
ist, bei gesperrtem Gerät (dann auch nicht anzeigen oder einfügen), im Inkognito, bei als sensibel markierten Inhalten (`EXTRA_IS_SENSITIVE`) oder wenn ausgeschaltet (Ausschalten
löscht). Standard: aus (Kopiertes kann ein Passwort sein). Getippter Text wird weiterhin nie gespeichert. Kein INTERNET, kein RECORD_AUDIO; „Mikrofon“
wechselt nur zu einer vorhandenen Sprach-Eingabemethode.

## Nicht umgesetzt
- Frei schwebendes Fenster: zu groß für diesen Schritt (eigene Fenstergröße, berührbare Fläche über
  `onComputeInsets`, Verschieben, Position merken, Querformat). Vorhanden ist der Einhandmodus links/rechts.
- Übersetzen (bräuchte Internet).
