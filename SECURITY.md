# Sicherheit

## Unterstützte Versionen

Sicherheitskorrekturen gibt es nur für die neueste Version aus den
[Releases](https://github.com/mj1985/astra_app/releases).

## Sicherheitslücke melden

Bitte melde Sicherheitslücken **nicht** als öffentliches Issue, sondern vertraulich über
[„Report a vulnerability“](https://github.com/mj1985/astra_app/security/advisories/new)
(im Repository unter „Security“).

Hilfreich sind:

- eine Beschreibung der Lücke und ihrer möglichen Folgen,
- Schritte zum Nachstellen,
- die betroffene App-Version und ob es die Handy- oder die Uhr-App betrifft.

Schicke dabei keine echten Zugangsdaten, Tokens oder Fahrzeugdaten mit.

BlitzLink ist ein Freizeitprojekt. Meldungen werden so schnell wie möglich bearbeitet. Nach der Korrektur
wird die Lücke im Release beschrieben, auf Wunsch mit deinem Namen.

## Wohin Daten gehen

BlitzLink hat keine eigenen Server und enthält keine Werbung, Analyse- oder Absturzdienste. Die App spricht
nur mit diesen Diensten:

| Dienst | Wofür | Was dabei übertragen wird |
|---|---|---|
| Opel/Stellantis (`idpcvs.opel.com`, `api.groupe-psa.com`) | Anmeldung, Fahrzeugdaten, Fahrten, Navigationsziele | Tokens, Fahrzeug-ID, Koordinaten des Navigationsziels |
| Stellantis-Fernsteuerung (`otp.mpsa.com`, `mwa.mpsa.com`) | Freischaltung und Fernbefehle | bei der Freischaltung SMS-Code und MyOpel-PIN, danach Einmal-Codes und Befehle |
| Opel-Bildserver (`visual3d.opel.com`) | Fahrzeugbild | Bildadresse aus der Opel-API (Modell, Farbe) |
| Geocoder des Handys, meist Google | Adressen statt Koordinaten, Zielsuche | Standort des Autos, Start und Ziel von Fahrten, Suchtext (siehe unten) |
| OpenStreetMap (`tile.openstreetmap.org`) | Kartenkacheln in Übersicht, Fahrtdetails und Karte | IP-Adresse und angezeigter Kartenausschnitt |
| Google-Play-Dienste (Wearable Data Layer) | Abgleich mit der Uhr | Fahrzeugname, Akku/Tank, Reichweite, Lade-, Klima- und Verriegelungsstatus, kein Standort |

Die Navigation verlangt bei Opel eine Webhook-Adresse für Rückmeldungen. Die App trägt dort eine Adresse
unter `.invalid` ein, die nie erreichbar ist. So gehen darüber keine Daten an fremde Server.

### Geocoding

Für Adressen nutzt BlitzLink den Geocoder von Android, keinen eigenen Dienst. Welcher Dienst antwortet,
bestimmt das Handy. Auf den meisten Handys sind das die Google-Play-Dienste, die Anfragen gehen dann an Google.

An den Geocoder gehen:

- der Standort des Autos, sobald die Übersicht ihn anzeigt,
- Start- und Zielkoordinaten von Fahrten ohne Adresse, auch im Hintergrund, wenn die Hintergrund-Aufzeichnung
  neue Fahrten übernimmt,
- der Suchtext, wenn du ein Navigationsziel suchst.

Die Adressen von Fahrten speichert die App, jede Fahrt wird also nur einmal abgefragt. Fahrten aus dem
myOpel-Import bringen ihre Adresse mit und werden gar nicht abgefragt.

Hat das Handy keinen Geocoder, etwa ohne Google-Dienste, zeigt die App Koordinaten statt Adressen, und die
Zielsuche fehlt. In der App selbst lässt sich das Geocoding nicht abschalten. Was mit den Anfragen geschieht,
regelt die Datenschutzerklärung des Anbieters, bei Google also die von Google.

## So schützt die App deine Daten

- **Anmeldung:** Du meldest dich im Formular von Opel an. Den Rückgabe-Code fängt die App in ihrem eigenen
  Anmeldefenster ab, andere Apps bekommen ihn nicht. Das Passwort speichert die App nicht.
- **Zugangsdaten:** Tokens, Client-Secret, MyOpel-PIN und Fernsteuerungs-Schlüssel liegen mit einem
  Android-Keystore-Schlüssel verschlüsselt auf dem Gerät. Die App ist vom Android-Cloud-Backup ausgenommen.
- **Datensicherung:** Die tägliche Datensicherung enthält keine Zugangsdaten. Sie enthält aber Fahrten mit Orten
  und Adressen und liegt unverschlüsselt in dem Ordner, den du dafür wählst.
- **Entriegeln:** Nur mit eingerichteter Displaysperre und nach Bestätigung per Fingerabdruck bzw.
  Gesichtserkennung oder mit PIN, Muster bzw. Passwort des Handys. Ohne Displaysperre ist Entriegeln gesperrt.
- **Widgets und Uhr:** Beide können nicht entriegeln. Die Uhr darf nur Klima ein/aus und Verriegeln senden, und
  jeder Befehl wird auf der Uhr bestätigt. Handy- und Uhr-App finden sich nur, wenn beide mit demselben Schlüssel
  signiert sind.
- **Tokens:** Die App schickt Tokens nur verschlüsselt (HTTPS bzw. TLS) an die Server von Opel/Stellantis.
  Verweist die API auf Folgeseiten, ruft die App sie mit Token nur beim selben Server ab.

## Was dazugehört

Zum Beispiel:

- Tokens, Passwörter, PIN, Client-Secret oder Fernsteuerungs-Schlüssel liegen ungeschützt auf dem Gerät oder
  gelangen in Logs, in die Datensicherung oder an andere Server.
- Das Auto lässt sich ohne Displaysperre oder ohne Bestätigung entriegeln, oder über Widget, Uhr oder eine
  andere App.
- Andere Apps können über Widgets, Intents oder die Verbindung zur Uhr Befehle an das Auto senden oder Daten
  auslesen.
- Fahrzeug- oder Standortdaten gehen an andere Stellen als die unter [„Wohin Daten gehen“](#wohin-daten-gehen)
  genannten.

## Was nicht dazugehört

- Lücken in den Diensten von Opel bzw. Stellantis selbst. Diese bitte direkt an Stellantis melden.
- Dass Standort und Suchtext an den Geocoder des Handys und Kartenausschnitte an OpenStreetMap gehen. Das ist
  oben beschrieben und gewollt.
- Angriffe, die ein entsperrtes Handy ohne Displaysperre oder ein gerootetes Handy voraussetzen. Wer ein Handy
  ohne Displaysperre in der Hand hat, kann selbst eine einrichten und danach entriegeln. Davor schützt nur eine
  Displaysperre auf dem Handy.
- Die in der App hinterlegten Client-IDs und Client-Secrets der MyOpel-App. Sie sind bereits öffentlich
  (siehe [Lizenz](README.md#lizenz)) und für sich allein keine Lücke.
