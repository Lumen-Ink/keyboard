# Lumen Tastatur – Schnittstelle zwischen Logik und Oberfläche

`core/` ist die Logik (ohne UI, getestet), `ui/` nur Darstellung und darf neu gestaltet werden.

## Lesen
`KeyboardScreen(state: StateFlow<KeyboardState>, onAction: (KeyAction) -> Unit, onTouchDown: () -> Unit, theme: LumenColors, keyHeight, bottomGap, release)` (zeichnet auch Werkzeugleiste, Bereiche und Einhandmodus)

- `KeyboardState`: `rows: List<List<Key>>` (genau diese zeichnen), `page`, `shift` (OFF, ONCE, LOCKED),
  `field` (`kind`, `password`, `enter`, `enterLabel`), `showPreview` (in Passwortfeldern false).
- `Key`: `action`, `label` (leer = Symbol nach `action` wählen), `alternatives` (langes Drücken), `weight`
  (Breite in Einheiten, breiteste Zeile = 11; Zahlenblock 4).
- Zeilenzahl: 4, auf der Emoji-Seite 5.

## Zeichnen und Berühren
- Rechtecke immer über `placeKeys(rows, breite, zeilenhöhe)` und Treffer über `hitKey` – dann stimmen Bild und Berührung.
- Ein einziger Zeiger-Empfänger für die ganze Fläche meldet an `TouchSession`: `down` (Treffer als Funktion, sie
  liest `state.value`), `move`, `up`, `cancel` (Finger weg ohne Up), `releaseAll` (Ende des Empfängers).
  Zeitgeber kommen über `KeyTimer`; `ReleaseSignal` lässt der Dienst bei neuem Feld und beim Ausblenden auslösen.
  Nicht durch einzelne Klick-Modifikatoren ersetzen: sonst geht schnelles Mehrfingertippen verloren.
- Auswahlblase: `popupLeft` und `popupIndex`; sie muss auch in Passwortfeldern erscheinen.
- `TouchTracker.Touch` ist veränderlich: an Composables immer die Werte (`key`, `choice`) übergeben, nie das Objekt.
- Über der obersten Zeile bleibt ein Streifen (52 dp) für Vorschau und Blase; außerhalb des Tastaturfensters kann nichts gezeichnet werden.

## Verhalten
- Leertaste waagerecht wischen bewegt den Cursor. Globus-Taste nur, wenn Android sie verlangt; lang = Tastaturauswahl.
- `onTouchDown`: Haptik (Einstellung in `KeyboardSettings`).

## Regeln
Keine Berechtigungen, nichts Getipptes loggen oder speichern, kein lernendes Wörterbuch, `allowBackup=false`.
