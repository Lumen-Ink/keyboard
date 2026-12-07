# Wortlisten

| Datei | Herkunft | Abruf | SHA-256 |
|---|---|---|---|
| `de_wordlist.combined.gz` | https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/master/dictionaries/de_wordlist.combined.gz (Kopfzeile: version=54, date=1414726263) | 05.12.2026 | `07ae553cd55f9901412065bad7617379908ed5f2a701d226ffde85a9b8ffd5c0` |
| `en_US_wordlist.combined.gz` | https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/master/dictionaries/en_US_wordlist.combined.gz (version=54, date=1414726260) | 05.12.2026 | `0f78dd455b532be169a23f233227b811fabced4b5bd7fc9c40cc05839793bcbd` |
| `lumen_de.txt` | selbst geschrieben für Lumen (Alltagswörter), Apache 2.0 | – | – |

Lizenz der AOSP-Listen: Apache License 2.0 laut `NOTICE-AOSP-LatinIME.txt` (NOTICE des LatinIME-Repos).
Die Listen tragen keinen eigenen Vermerk; **die Herkunft der Daten ist undokumentiert**.
Die Dateien sind unverändert. Der Bauschritt (`:app:buildLexicon`) prüft die Prüfsummen und erzeugt
daraus die Assets `lexicon/de.bin` und `lexicon/en.bin` (Format: `core/Lexicon.kt`).
