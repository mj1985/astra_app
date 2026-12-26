# Datenschutzerklärung für BlitzLink

Stand: 26. Dezember 2026

BlitzLink ist eine kostenlose, inoffizielle App für Opel-Fahrzeuge, als Handy-App für Android und als Uhr-App für
Wear OS. Sie ist nicht mit Opel oder Stellantis verbunden. Diese Erklärung beschreibt, welche Daten die App
verarbeitet, wohin sie gehen und wie du sie löschst.

## Kurz gesagt

- BlitzLink hat **keine eigenen Server**. Der Entwickler bekommt von der App keine Zugangsdaten, Fahrzeug- oder
  Standortdaten und keine Nutzungsstatistiken.
- **Keine Werbung**, keine Analyse- oder Absturzdienste, kein Tracking.
- Deine Daten liegen **auf deinem Handy**. Die App schickt sie nur an die Dienste, die für ihre Funktionen nötig
  sind (siehe [Wohin Daten gehen](#wohin-daten-gehen)).
- Die App fragt **nicht nach dem Standort deines Handys**. Standorte in der App sind die des Autos, wie Opel sie
  meldet.

## Verantwortlich und Kontakt

BlitzLink entwickelt mj1985 als Freizeitprojekt: <https://github.com/mj1985/astra_app>

Fragen zum Datenschutz kannst du als [Issue im Repository](https://github.com/mj1985/astra_app/issues) stellen oder
an die Kontakt-E-Mail-Adresse schicken, die im Google Play Store bei BlitzLink angegeben ist. Sicherheitslücken
bitte vertraulich melden, wie in [SECURITY.md](SECURITY.md) beschrieben.

## Welche Daten die App verarbeitet

- **Anmeldung bei Opel:** Du meldest dich im Anmeldeformular von Opel an. Die App speichert dein Passwort nicht.
  Sie speichert die Tokens, die Opel nach der Anmeldung ausgibt.
- **Fernsteuerung:** Bei der einmaligen Freischaltung den SMS-Code und deine MyOpel-PIN, danach Einmal-Codes und
  die Befehle, die du sendest (z. B. Verriegeln, Klima, Laden).
- **Fahrzeugdaten von Opel:** z. B. Fahrzeug-ID und Fahrgestellnummer, Kilometerstand, Akku- und Tankstand,
  Reichweite, Lade-, Klima- und Verriegelungsstatus, Türen und Fenster, Warnungen, Wartung und der Standort des
  Autos.
- **Fahrten:** Start und Ziel (Koordinaten und Adressen), Zeiten, Strecke, Wegpunkte und Verbrauch. Dazu kommt, was
  du selbst einträgst: Kategorien, Notizen, Orte und Regeln, Tank- und Ladevorgänge mit Preisen.
- **Messpunkte:** Akku- und Tankstand in regelmäßigen Abständen, wenn du die Hintergrund-Aufzeichnung einschaltest.
- **Navigation:** der Suchtext, wenn du ein Ziel suchst, und die Koordinaten des Ziels, das du ans Auto schickst.

Die App braucht nur diese Berechtigungen: Internet und Netzwerkstatus, Benachrichtigungen und Fingerabdruck bzw.
Gesichtserkennung (zum Bestätigen beim Entriegeln).

## Wohin Daten gehen

| Dienst | Wofür | Was dabei übertragen wird |
|---|---|---|
| Opel/Stellantis (`idpcvs.opel.com`, `api.groupe-psa.com`) | Anmeldung, Fahrzeugdaten, Fahrten, Navigationsziele | Tokens, Fahrzeug-ID, Koordinaten des Navigationsziels |
| Stellantis-Fernsteuerung (`otp.mpsa.com`, `mwa.mpsa.com`) | Freischaltung und Fernbefehle | bei der Freischaltung SMS-Code und MyOpel-PIN, danach Einmal-Codes und Befehle |
| Opel-Bildserver (`visual3d.opel.com`) | Fahrzeugbild | Bildadresse aus der Opel-API (Modell, Farbe) |
| Geocoder des Handys, meist Google | Adressen statt Koordinaten, Zielsuche | Standort des Autos, Start und Ziel von Fahrten, Suchtext |
| OpenStreetMap (`tile.openstreetmap.org`) | Kartenkacheln | IP-Adresse und angezeigter Kartenausschnitt |
| Google-Play-Dienste (Wearable Data Layer) | Abgleich mit deiner Uhr | Fahrzeugname, Akku/Tank, Reichweite, Lade-, Klima- und Verriegelungsstatus, kein Standort |

Alle Verbindungen sind verschlüsselt (HTTPS bzw. TLS). Was die Dienste mit den Daten tun, regeln deren eigene
Datenschutzerklärungen, bei Opel also die von Opel bzw. Stellantis und beim Geocoder meist die von Google.
Welcher Geocoder antwortet, bestimmt das Handy. Ohne Geocoder zeigt die App Koordinaten statt Adressen. Einzelheiten
stehen in [SECURITY.md](SECURITY.md#wohin-daten-gehen).

**Spendenlink:** Tippst du in den Einstellungen auf „Gib mir einen Kaffee aus“, öffnet sich die Seite von Ko-fi in
deinem Browser. Die App überträgt dabei nichts. Für alles Weitere gilt die Datenschutzerklärung von Ko-fi.

**Google Play:** Installierst du BlitzLink aus dem Google Play Store, verarbeitet Google dabei Daten nach seiner
eigenen Datenschutzerklärung. Google zeigt dem Entwickler zusammengefasste Statistiken, z. B. die Zahl der
Installationen. Hast du in Android zugestimmt, Diagnosedaten mit Google zu teilen, sieht der Entwickler in der
Play Console auch Absturzberichte mit technischen Angaben zum Fehler und zum Gerät.

## Wo die Daten gespeichert werden

- **Auf deinem Handy**, im privaten Speicher der App. Tokens, MyOpel-PIN und Schlüssel der Fernsteuerung sind
  mit einem Schlüssel aus dem Android-Keystore verschlüsselt. Die App ist vom Android-Cloud-Backup ausgenommen.
- **Datensicherung und Export**, nur wenn du sie nutzt: Die Sicherung landet unverschlüsselt in dem Ordner, den du
  wählst, z. B. in Google Drive oder Nextcloud. Sie enthält Fahrten mit Orten und Adressen, aber keine
  Zugangsdaten. Für den Ordner gelten die Bedingungen seines Anbieters.
- **Auf deiner Uhr**, wenn du die Uhr-App nutzt: der Fahrzeugstatus aus der Tabelle oben, kein Standort.

## Daten löschen

- **Abmelden** löscht die Anmeldung und die Freischaltung der Fernsteuerung. Fahrtenbuch und Einstellungen bleiben
  dabei erhalten.
- In der App lassen sich außerdem Messpunkte, Orte, Regeln und Tank- und Ladevorgänge löschen.
- **Deinstallieren** oder „Speicher leeren“ in den Android-Einstellungen löscht alle Daten der App auf dem Gerät.
- Dateien aus Datensicherung und Export liegen in deinem Ordner. Die löschst du dort selbst.
- Daten, die Opel bzw. Stellantis über dein Konto und dein Auto speichern, verwaltest du bei Opel, z. B. über die
  MyOpel-App oder die Datenschutzerklärung von Opel.

## Kinder

BlitzLink richtet sich nicht an Kinder und erhebt wissentlich keine Daten von Kindern.

## Änderungen

Ändert sich etwas an dieser Erklärung, steht die neue Fassung hier mit neuem Datum. Frühere Fassungen sind im
[Verlauf der Datei](https://github.com/mj1985/astra_app/commits/main/PRIVACY.md) zu sehen.
