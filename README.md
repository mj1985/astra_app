# BlitzLink ⚡

[![Neueste Version](https://img.shields.io/github/v/release/mj1985/astra_app?label=Version)](https://github.com/mj1985/astra_app/releases/latest)
[![CI](https://github.com/mj1985/astra_app/actions/workflows/ci.yml/badge.svg)](https://github.com/mj1985/astra_app/actions/workflows/ci.yml)
[![Lizenz: GPL-3.0](https://img.shields.io/github/license/mj1985/astra_app?label=Lizenz)](LICENSE)
[![Android 8.0 oder neuer](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#bauen--installieren)
[![Wear OS 3 oder neuer](https://img.shields.io/badge/Wear%20OS-3%2B-4285F4?logo=wearos&logoColor=white)](#wear-os)

Android-App (Kotlin, Jetpack Compose) für Opel-Fahrzeuge über die Stellantis Connected-Car-API v4 –
dieselbe Schnittstelle, die auch die MyOpel-App nutzt. Entwickelt mit dem Astra Plug-in-Hybrid (2022),
nutzbar auch für Elektroautos und Verbrenner/Mild-Hybride.

## 🧪 Tester gesucht

Für den geschlossenen Test im Google Play Store suche ich noch Tester! Wenn du die App vorab ausprobieren möchtest, schick mir eine kurze E-Mail an [support@blitzlink.de](mailto:support@blitzlink.de) und nenne darin die Mail-Adresse deines Google-Kontos, das du im Play Store verwendest. Ich schalte dich dann für den Test frei. Bitte bleib mindestens 14 Tage lang im Test angemeldet, damit ich die App anschließend veröffentlichen kann. Vielen Dank für deine Unterstützung!

<p>
  <img src="docs/screenshots/uebersicht.png" width="260" alt="Übersicht mit Verriegelung, Reichweite, Akku- und Tankstand">
  <img src="docs/screenshots/fernsteuerung.png" width="260" alt="Fernsteuerung mit Verriegeln, Vorklimatisierung, Laden und Ladelimit">
  <img src="docs/screenshots/laden.png" width="260" alt="Ladebuch mit Kosten je Ort und Ladestand der letzten 7 Tage">
  <img src="docs/screenshots/fahrtenbuch.png" width="260" alt="Fahrtenbuch mit Zusammenfassung, Filtern und einer Fahrt mit Kosten und Akku-Verbrauch">
  <img src="docs/screenshots/fahrt.png" width="260" alt="Details einer Fahrt: Karte mit Wegpunkten, Zeitstrahl von Abfahrt bis Ankunft mit Kilometerstand, Strecke, Dauer und Kosten">
  <img src="docs/screenshots/statistik.png" width="260" alt="Statistik mit Kennzahlen, Energiekosten und Kilometern pro Monat">
</p>

## Funktionen

- **Übersicht:** Akku, Tank, Reichweite, Türen/Fenster, Verriegelung, Ladestatus, Wartung, 12-V-Batterie, Standort
- **Fernsteuerung:** Verriegeln, Vorklimatisierung, Laden starten/pausieren, Hupe, Lichtsignal, Status holen
- **Klima-Programme und Ladestart:** die vier Wochenprogramme der Vorklimatisierung („Bereit um“, Wochentage) und die
  Startzeit des verzögerten Ladens ändern
- **Ladelimit:** die App pausiert das Laden bei einem einstellbaren Akkustand – für Autos ohne eigenes Limit. Autos
  mit eigenem Schalter („80 %“ in der MyOpel-App) lassen sich auch direkt umschalten; solange das Auto selbst begrenzt,
  greift das Limit der App nicht
- **Wecken beim Laden:** auf Wunsch weckt die App das Auto beim Laden alle 12, 20, 30 oder 60 Minuten für einen frischen Akkustand
- **Fahrtenbuch:** Fahrten mit Kategorie und Notiz, automatische Zuordnung über Orte & Regeln,
  myOpel-Import, CSV-Export
- **Kosten & Statistik:** Tank- und Ladebuch, Kosten pro Fahrt und Monat, berechneter Akku-Verbrauch pro Fahrt
- **Karte:** Fahrten mit grobem Streckenverlauf und Häufigkeitskarte (OpenStreetMap)
- **Widgets:** Fahrzeug, Laden, Steuerung, Reichweite, letzte Fahrt
- **Uhr (Wear OS):** Tile mit Akku, Reichweite, Ladestatus, Klima und Verriegeln; Complication mit Akkustand
- **Benachrichtigungen:** Laden fertig, Tankvorgang erkannt (Preis eintragen), Auto offen, 12-V-Batterie schwach,
  Wartung fällig; neue Fahrten, Tank- und Ladevorgänge als Zahl in der Leiste unten
- **Außerdem:** mehrere Fahrzeuge, Bereiche passend zur Antriebsart, tägliche Datensicherung, API-Rohdaten
- **Demo-Modus:** auf der Anmeldeseite „Demo ansehen“ – ein erfundener Astra Plug-in-Hybrid mit sechs Wochen Fahrten,
  Lade- und Tankvorgängen, ohne Opel-Konto. Befehle werden nur vorgespielt; eigene Orte und Daten bleiben unberührt


## FAQ

<details id="umzug-auf-version-17">
<summary><b>Update auf 1.7: Warum erscheint BlitzLink als zweite App?</b></summary>

Seit Version 1.7 hat BlitzLink eine neue Paket-ID: `io.github.mj1985.blitzlink` statt `com.astraconnect.app`. Die
alte ID ist im Google Play Store schon vergeben. Für Android ist BlitzLink damit eine neue App: Sie wird neben der
alten installiert, statt sie zu ersetzen, und übernimmt deren Daten nicht von selbst. Der Umzug ist einmalig:

1. In der **alten** App unter „Einstellungen → Datensicherung“ auf „Exportieren“ tippen und die Datei speichern.
2. Die neue Version installieren, öffnen und mit dem Opel-Konto anmelden.
3. In der **neuen** App unter „Einstellungen → Datensicherung“ die Datei mit „Einspielen“ laden. Übernommen
   werden Fahrtenbuch, Messpunkte, Tank- und Ladevorgänge, Orte & Regeln und die Einstellungen, aber keine
   Zugangsdaten.
4. Die Fernsteuerung neu einrichten (SMS-Code und MyOpel-PIN). Das zählt bei Opel als weitere Aktivierung (siehe
   „NOK:MAXNBTOOLS“ unten).
5. Für die tägliche Datensicherung den Ordner neu wählen, Widgets neu platzieren und auf der Uhr die Uhr-App der
   neuen Version installieren.
6. Die **alte** App deinstallieren, auf Handy und Uhr. Sonst fragen beide Apps im Hintergrund das Auto ab und
   wecken es beim Laden doppelt.

</details>

<details>
<summary><b>Fernsteuerung: „Aktivierung fehlgeschlagen … NOK:MAXNBTOOLS“ (oder „NOK:FORBIDDEN“)</b></summary>

Opel hat die Fernsteuerung für das Konto gesperrt, weil zu oft per SMS aktiviert wurde (laut
[psa_car_controller](https://github.com/flobz/psa_car_controller/blob/master/FAQ.md) nach 20 Aktivierungen).
Dabei zählen alle Einrichtungen, ob in BlitzLink, in der MyOpel-App oder in anderen Tools. Weitere
SMS-Codes anzufordern hilft nicht.

So hebst du die Sperre auf:

**Wenn die MyOpel-App installiert ist:**

1. In der MyOpel-App das Konto mit deinem Namen auswählen.
2. Bei „Smartphone registriert“ auf den Mülleimer tippen.
3. In BlitzLink unter „Fernsteuerung“ neu einrichten.

**Wenn die MyOpel-App nicht installiert ist:**

1. Die MyOpel-App auf dem Handy installieren und mit dem Opel-Konto anmelden.
2. Dort einen Fernbefehl ausprobieren. Die App sollte melden, dass das Konto zurückgesetzt werden muss –
   diesem Hinweis folgen.
3. Sobald die Fernsteuerung in der MyOpel-App funktioniert, in BlitzLink unter „Fernsteuerung“ neu einrichten.

Damit die Sperre nicht wieder auftritt, die Freischaltung in BlitzLink nur zurücksetzen, wenn es nötig ist.
Jede neue Einrichtung zählt als weitere Aktivierung.

</details>

<details>
<summary><b>Plug-in-Hybrid: Kein Akku-Verbrauch bei Fahrten mit leerem Akku</b></summary>

Fährst du mit 0 % Akku los und kommst mit 0 % an, ist der Hybrid nur mit dem Verbrenner gefahren.
Für diese Fahrt berechnet die App dann keinen Akku-Verbrauch und zeigt auch keinen an.

</details>

<details>
<summary><b>Mehrere Fahrzeuge im Konto: Wie wechsle ich das Fahrzeug?</b></summary>

In der Übersicht (unten „Start“) auf den Fahrzeugnamen unter dem Fahrzeugbild tippen und im Menü das
gewünschte Fahrzeug wählen. Der kleine Pfeil neben dem Namen erscheint nur, wenn das Konto mehrere Fahrzeuge hat.
Die App zeigt sofort den zuletzt gespeicherten Stand des Fahrzeugs und holt dann neue Daten.

Die Auswahl gibt es auch, wenn für ein Fahrzeug noch keine Daten geladen sind. Ein Tipp auf ein Widget, das
fest zu einem Fahrzeug gehört, öffnet die App direkt mit diesem Fahrzeug.

Widgets mit der Einstellung „Dem in der App gewählten Fahrzeug folgen“ und die Uhr wechseln mit. Widgets mit
festem Fahrzeug bleiben bei ihrem Fahrzeug.

</details>

<details>
<summary><b>Laden: Wie bekomme ich den aktuellen Akkustand, während das Auto lädt?</b></summary>

Die App zeigt den Stand, den das Auto zuletzt an Opel gemeldet hat. Wie alt er ist, steht in der Übersicht
unter dem Fahrzeugnamen.

1. **Neu laden:** In der Übersicht nach unten ziehen oder oben auf das Aktualisieren-Symbol tippen. Das holt den
   letzten Stand vom Opel-Server, aber nur so aktuell, wie das Auto ihn gemeldet hat.
2. **Auto wecken:** Ist der Stand zu alt, unter „Fernsteuerung“ (unten „Steuern“) auf „Status holen“ tippen. Das
   Auto sendet dann frische Daten, und die App lädt sie kurz nach der Bestätigung selbst neu. Das geht höchstens
   6× in 20 Minuten und braucht die eingerichtete Fernsteuerung.
3. **Regelmäßig wecken lassen:** Unter „Fernsteuerung“ in der Karte „Laden“ bei „Beim Laden wecken“ 12, 20, 30
   oder 60 Minuten wählen. Solange das Auto lädt und so lange nichts Neues gemeldet hat, weckt die App es dann im
   Hintergrund. Antwortet es auf drei Weckbefehle nicht, wartet die App, bis wieder Daten kommen. Opel begrenzt das
   Wecken pro Monat, also nicht öfter als nötig. Braucht die Hintergrund-Aufzeichnung und die eingerichtete
   Fernsteuerung. Ist in den Einstellungen „Auto automatisch wecken“ aus, lässt sich kein Abstand wählen.

Die Restladezeit im Ladebalken zählt die App selbst herunter. Der Prozentwert ändert sich erst mit neuen Daten
vom Auto.

</details>

<details>
<summary><b>Fahrtenbuch: Warum hat eine Fahrt nur wenige oder gar keine Wegpunkte?</b></summary>

Den Streckenverlauf bildet die App aus den Standorten, die das Auto an Opel meldet. Merkt sie bei einem Abruf im
Hintergrund, dass gefahren wird, fragt sie etwa alle 2 Minuten nach, bis das Auto steht. Dafür muss in den
Einstellungen die Hintergrund-Aufzeichnung an sein.

Ist das Display aus, schickt Android das Handy nach einer Weile in den Energiesparmodus (Doze), unter Umständen
auch während der Fahrt. Dann lässt es Apps nur noch selten im Hintergrund laufen, anfangs etwa einmal pro Stunde.
Eine Fahrt bekommt so nur einen oder gar keinen Wegpunkt.

Abhilfe: In den Android-Einstellungen unter „Apps → BlitzLink → Akkunutzung der App“ die Option „Nicht
eingeschränkt“ wählen (je nach Hersteller etwas anders benannt). Dann darf die App auch im Energiesparmodus
abrufen: Die Fahrt fällt beim nächsten regelmäßigen Abruf auf (alle 15 Minuten), danach kommt etwa alle 2 Minuten
ein Wegpunkt. Das hilft auch den übrigen Abrufen im Hintergrund, etwa für das Ladelimit und das Wecken beim Laden.

Dichter als das Auto seinen Standort an Opel meldet, wird der Verlauf nicht.

</details>

## Login

1. App starten → **Land** des MyOpel-Kontos wählen (Standard: Deutschland). Das Land bestimmt
   Sprache der Anmeldeseite, Redirect und Client-ID.
2. Client-ID und Client-Secret der MyOpel-App sind passend zum Land in der App hinterlegt (siehe unten).
3. „Mit MyOpel anmelden“ → Login auf der Opel-Seite. Die App fängt den Redirect
   `mymopsdk://oauth2redirect/<land>?code=…` ab und tauscht den Code gegen Tokens.
4. Falls die Anmeldeseite in der App nicht funktioniert (z. B. Captcha): Anmelde-Link kopieren,
   im PC-Browser mit Entwicklertools öffnen, nach dem Login den `code` aus der Redirect-URL
   in das Feld „Code“ einfügen.

## Wear OS

Optional gibt es eine Uhr-App für Wear OS 3 oder neuer (z. B. Pixel Watch, Galaxy Watch ab Watch4):

- **Tile:** Akkustand als Ring (beim Verbrenner der Tank), Reichweite, Ladestatus und Tasten für Klima und
  Verriegeln. Jeder Befehl will einmal bestätigt werden; ein Tipp auf den Akkustand holt einen neuen Stand.
- **Complication:** Akkustand fürs Zifferblatt, als Ring oder Text.

Die Uhr zeigt das in der Handy-App gewählte Fahrzeug. Daten und Befehle laufen über das gekoppelte Handy:
Die Uhr braucht keine eigene Anmeldung, die Fernsteuerung muss aber in der Handy-App eingerichtet sein.

**Installation:** `BlitzLink-Wear-X.Y.apk` aus den Releases laden. Auf der Uhr die Entwickleroptionen
einschalten (in den Einstellungen unter „System → Info“ mehrmals auf die Build-Nummer tippen, je nach Uhr
leicht anders), dort „ADB-Debugging“ und „Debugging über WLAN“ aktivieren. Dann vom PC im selben WLAN:

```
adb pair <IP>:<Port>       # Kopplungscode und Adresse unter „Neues Gerät koppeln“
adb connect <IP>:<Port>    # Adresse unter „Debugging über WLAN“
adb install BlitzLink-Wear-X.Y.apk
```

Danach in der Tile-Auswahl „BlitzLink“ hinzufügen bzw. im Zifferblatt-Editor die Complication „BlitzLink Akku“
wählen. Handy- und Uhr-App müssen zusammenpassen (beide Release oder beide Debug), sonst finden sie sich nicht.

## Grenzen

- Die API liefert den zuletzt vom Auto gemeldeten Stand. Für frische Daten: Fernsteuerung → „Status holen“, beim
  Laden auch regelmäßig (Fernsteuerung → Laden → „Beim Laden wecken“).
- Fensterstatus wird von vielen Astra-Modellen nicht an die API übertragen – dann zeigt die App einen Hinweis.
- Die Felder der Fahrten sind nicht offiziell dokumentiert; die App liest mehrere mögliche Feldnamen.
  Fehlt etwas, hilft der Bildschirm „API-Rohdaten“ bzw. „Rohdaten anzeigen“ bei einer Fahrt.
- Fernsteuerung: einmalige Freischaltung per SMS-Code + MyOpel-PIN (Menü „Fernsteuerung“). Opel erlaubt nur
  wenige neue Sicherheitscodes pro Tag; das Token wird 3 Tage lang automatisch erneuert.

## Datenschutz

Keine eigenen Server, keine Werbung, kein Tracking: Die Daten bleiben auf dem Handy und gehen nur an die Dienste,
die die App braucht (Opel/Stellantis, Geocoder des Handys, OpenStreetMap). Alles Weitere steht in der
[Datenschutzerklärung](PRIVACY.md), technische Einzelheiten in [SECURITY.md](SECURITY.md#wohin-daten-gehen).
- Akku-Verbrauch: nur für Fahrten nach Beginn der Aufzeichnung. Liegen mehrere Fahrten zwischen zwei
  Messpunkten, wird nach Strecke aufgeteilt (≈); wurde dazwischen geladen, ist keine Berechnung möglich.


## Halte mich wach! ☕
[![Yellow button with a steaming coffee cup and the text Buy me a coffee, in a cheerful banner style](https://www.buymeacoffee.com/assets/img/custom_images/yellow_img.png)](https://buymeacoffee.com/mj1985)
[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/T5Q52BAE6A)


### Client-Secret

Ändert Opel ein Secret, lässt sich unter „API-Zugang & manueller Login“ ein eigenes
eintragen – es hat Vorrang vor dem hinterlegten.

Tokens und Secret liegen mit einem Android-Keystore-Schlüssel verschlüsselt auf dem Gerät.
Das Passwort speichert die App nicht.

## Bauen & Installieren

```
gradlew.bat assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk` – aufs Handy kopieren und installieren
(„Installation aus unbekannten Quellen“ erlauben) oder per `adb install`.
Alternativ das Projekt in Android Studio öffnen und auf ▶ drücken.

Die Debug-Version heißt „BlitzLink Debug“ (`io.github.mj1985.blitzlink.debug`) und lässt sich neben dem Release
installieren. Sie hat eigene Daten, Anmeldung und Fernsteuerungs-Freischaltung.

Uhr-App: `wear/build/outputs/apk/debug/wear-debug.apk`. Die Debug-Version enthält eine Tile-Vorschau mit
Beispieldaten, die auch auf einem Handy-Emulator läuft:
`adb shell am start -n io.github.mj1985.blitzlink.debug/com.astraconnect.wear.TilePreviewActivity`


## Lizenz

GPL-3.0 – siehe [LICENSE](LICENSE). Teile sind aus Open-Source-Projekten übernommen bzw. portiert:
[psa_car_controller](https://github.com/flobz/psa_car_controller) (GPL-3.0; OTP-Erzeugung, Akku- und Tankgrößen aus `car_models.yml`)
und [homeassistant-stellantis-vehicles](https://github.com/andreadegiovine/homeassistant-stellantis-vehicles)
(MIT, Copyright (c) 2023 andreadegiovine; Lizenztext dort; Märkte, Client-IDs und Client-Secrets aus `configs.json`).

Inoffizielle App – nicht mit Opel oder Stellantis verbunden. „Opel“ und „Astra“ sind Marken ihrer jeweiligen Inhaber.
