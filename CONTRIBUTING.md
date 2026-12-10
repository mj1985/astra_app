# Mitmachen

Danke, dass du BlitzLink verbessern willst! BlitzLink ist ein Freizeitprojekt, Antworten können deshalb
manchmal etwas dauern.

## Fehler melden und Ideen vorschlagen

- Unter „Issues → New issue“ das passende Formular wählen. Vorher lohnt ein Blick in die
  [FAQ](README.md#faq) und die [Grenzen](README.md#grenzen).
- Sicherheitslücken bitte nicht als Issue melden, sondern wie in [SECURITY.md](SECURITY.md) beschrieben.
- In Issues, Rohdaten und Screenshots keine Fahrgestellnummer (VIN), keine Standorte, Zugangsdaten oder
  Tokens zeigen.

## Pull Requests

- **Kleine Korrekturen** wie Tippfehler oder eindeutige Fehler gern direkt als Pull Request.
- **Größere Änderungen und neue Funktionen** bitte erst in einem Issue vorschlagen. So klären wir vorab, ob
  und wie sie in die App passen, und niemand arbeitet umsonst.
- Ein Pull Request sollte nur ein Thema behandeln.
- Vor dem Absenden Tests und Lint laufen lassen (die CI prüft dasselbe):

  ```
  gradlew.bat testDebugUnitTest lintDebug
  ```

  Unter Linux und macOS `./gradlew` statt `gradlew.bat`.
- Betrifft die Änderung die API, die Fernsteuerung oder die Abrufe im Hintergrund, bitte mit einem echten
  Fahrzeug testen und im Pull Request angeben, mit welchem. Fernbefehle sparsam einsetzen: Opel begrenzt
  unter anderem die Aktivierungen der Fernsteuerung und das Wecken des Autos.
- Die Debug-Version („BlitzLink Debug“) lässt sich neben dem Release installieren und hat eigene Daten.
  Wie du baust, steht unter [Bauen & Installieren](README.md#bauen--installieren).

## Konventionen

- **Sprache:** Oberfläche, Kommentare und Commit-Nachrichten auf Deutsch.
- **Commit-Nachrichten:** eine kurze Betreffzeile, gern mit dem Bereich vorneweg, z. B.
  „Fahrtenbuch: Zieladresse erst nach Fahrtende ermitteln“. Darunter, falls nötig, warum die Änderung
  nötig ist.
- **Code:** am umgebenden Code orientieren (Kotlin, Jetpack Compose).
- **Daten:** Die App spricht nur mit den Servern von Opel bzw. Stellantis und mit OpenStreetMap.
  Zusätzliche Dienste und neue Bibliotheken bitte vorher in einem Issue ansprechen.
- **Keine persönlichen Daten** wie echte Zugangsdaten, Tokens, VIN oder Standorte in Code, Tests oder
  Screenshots.

## Lizenz

Mit einem Pull Request stimmst du zu, dass dein Beitrag unter der [GPL-3.0](LICENSE) veröffentlicht wird.
