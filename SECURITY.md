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

## Was dazugehört

Zum Beispiel:

- Tokens, Passwörter, PIN oder Client-Secret liegen ungeschützt auf dem Gerät oder gelangen in Logs.
- Andere Apps können über Widgets, Intents oder die Verbindung zur Uhr Befehle an das Auto senden oder Daten
  auslesen.
- Fahrzeug- oder Standortdaten gehen an andere Stellen als die Opel-/Stellantis-Server und OpenStreetMap.

## Was nicht dazugehört

- Lücken in den Diensten von Opel bzw. Stellantis selbst. Diese bitte direkt an Stellantis melden.
- Die in der App hinterlegten Client-IDs und Client-Secrets der MyOpel-App. Sie sind bereits öffentlich
  (siehe [Lizenz](README.md#lizenz)) und für sich allein keine Lücke.
