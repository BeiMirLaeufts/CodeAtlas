# Datenschutz im Online-Schulmodus

Für Lehrkräfte. Dieses Dokument beschreibt sachlich, welche Daten CodeAtlas im Online-Schulmodus verarbeitet, wo
sie liegen und wie sie geschützt und gelöscht werden. **Es ist keine Rechtsberatung.** Ob und wie der Einsatz an
Ihrer Schule zulässig ist, entscheidet die Schulleitung als Verantwortliche; bitte stimmen Sie den Einsatz vorher mit
Ihrer bzw. Ihrem **schulischen Datenschutzbeauftragten** ab (in NRW u. a. auf Grundlage des Schulgesetzes und der
VO-DV I). Dieses Dokument soll dafür die technischen Angaben liefern.

## Kurzfassung

* CodeAtlas hat **keinen eigenen Server** und sendet keine Daten an die Entwickler. Es gibt keine Telemetrie.
* Gemeinsamer Speicher der Klasse ist ein Ort, den **Sie** wählen: WebDAV (z. B. Schul-Nextcloud, Logineo NRW, sofern
  dort WebDAV verfügbar ist), ein gemeinsamer Ordner (Netzlaufwerk, Sync-Ordner) oder ein privates GitHub-Repository.
* Im gemeinsamen Speicher stehen **keine Klarnamen lesbar**. Sichtbar sind nur Benutzerkennungen, die Sie frei wählen
  (Vorschlag: Pseudonyme wie `s07`). Namen, Abgaben und Rückmeldungen sind verschlüsselt.
* Am Schuljahresende: **Klasse archivieren und löschen** (lokales ZIP, danach ist der Speicher leer).

## Speicherorte

| Speicherort | Wer betreibt ihn | Hinweis |
|---|---|---|
| **WebDAV / Schulserver** (empfohlen) | Schule, Schulträger oder Landesdienst | Daten bleiben bei einem Dienst, den die Schule ohnehin nutzt. Anmeldung per App-Passwort. |
| **Gemeinsamer Ordner** | Schule (Netzlaufwerk) bzw. Cloud-Dienst des Sync-Ordners | Nur so gut geschützt wie die Freigabe des Ordners. Bei Sync-Ordnern gilt der Anbieter des Sync-Dienstes. |
| **GitHub** | GitHub Inc. (USA, Microsoft) | US-Anbieter. Für personenbezogene Daten von Schülerinnen und Schülern an Schulen in der Regel nur mit ausdrücklicher Freigabe zulässig. Für Tests und Kurse ohne echte Namen geeignet. |

Der Speicherort steht im Klassencode. Wer den Klassencode hat, kann **alle Dateien** des Speichers lesen und ändern
(technisch bedingt, siehe [SCHULMODUS-ONLINE.md](SCHULMODUS-ONLINE.md)). Deshalb sind alle personenbezogenen
Inhalte zusätzlich verschlüsselt.

## Welche Daten liegen wo?

### Im gemeinsamen Speicher (für alle mit Klassencode lesbar, Inhalte z. T. verschlüsselt)

| Datei | Inhalt | lesbar für |
|---|---|---|
| `class.json` | Klassenname (bitte ohne Personennamen), öffentliche Schlüssel der Lehrkraft | alle mit Klassencode |
| `accounts/<kennung>.json` | Benutzerkennung, Sperrstatus, Passwort-Hash (PBKDF2), öffentliche Schlüssel, verschlüsselter privater Schlüssel, **Name verschlüsselt** (an Lehrkraft und an das Konto selbst) | Kennung: alle; Name: nur Lehrkraft und die Person selbst |
| `tasks/<id>.catask`, `tasks/<id>.assign.json` | Aufgaben (Schülerfassung), Zuweisung an Kennungen | alle mit Klassencode |
| `private/<id>.enc` | vollständige Aufgabe mit versteckten Tests | nur Lehrkraft (verschlüsselt) |
| `submissions/<id>/<kennung>/<zeit>.casub.enc` | Abgaben (Quelltext) | nur Lehrkraft (verschlüsselt) |
| `feedback/<id>/<kennung>.enc` | Note, Kommentar, Testergebnis | nur Lehrkraft und die Person (verschlüsselt) |

Erkennbar bleibt für alle mit Klassencode: welche Kennungen es gibt, **wer wann zu welcher Aufgabe abgegeben hat**
(Ordner und Dateiname) und wie viele Versionen. Wenn die Kennungen Pseudonyme sind, ist das ohne Ihre lokale Liste
nicht einer Person zuzuordnen.

**Commit-Nachrichten** (nur GitHub) sind neutral, z. B. „CodeAtlas: Abgabe“, ohne Kennungen oder Namen.

### Lokal auf Ihrem Rechner (Lehrkraft)

* `~/.codeatlas/school/keys/…teacher.json`: Ihr privater Schlüssel, mit Ihrem Lehrkraft-Passwort verschlüsselt.
  Wer diese Datei **und** Ihr Passwort hat, kann alles lesen. Sicherungskopie getrennt aufbewahren.
* `~/.codeatlas/school/online/<klasse>/lehrkraft/`: Zwischenspeicher der Aufgaben.
* Zugangsblätter und Archive, die Sie selbst speichern (enthalten Namen, Startpasswörter bzw. Noten).

### Lokal auf Schülerrechnern

* Zwischenspeicher der Aufgaben, eigene Abgaben, Warteschlange für Abgaben ohne Netz
  (`~/.codeatlas/school/online/<klasse>/<kennung>/`), lokale Zählung von Fehlversuchen beim Anmelden.
* Bei gemeinsam genutzten Schulrechnern: Benutzerprofile der Schülerinnen und Schüler trennen oder nach dem
  Schuljahr löschen.

## Verschlüsselung

* Namen, Abgaben, vollständige Aufgaben: an den öffentlichen Schlüssel der Lehrkraft verschlüsselt
  (X25519 + AES-256-GCM). Rückmeldungen: an die Person und die Lehrkraft.
* Passwörter werden nicht gespeichert, nur ein PBKDF2-Hash (≥ 310 000 Iterationen). Startpasswörter erscheinen nur
  einmal auf dem Zugangsblatt.
* Grenzen: Wer den Klassencode hat, kann Dateien löschen oder alte Stände zurückspielen (wird über Signaturen erkannt,
  nicht verhindert) und Passwörter offline raten (gebremst durch PBKDF2). Die Lehrkraft kann über eine Treuhandkopie
  Passwörter zurücksetzen.

## Datensparsamkeit in der Praxis

* Benutzerkennungen als **Pseudonym** vergeben (Feld leer lassen ergibt `s01`, `s02`, …). Die Zuordnung Name ↔
  Kennung kennt nur die Lehrkraft (verschlüsselt im Speicher, Zugangsblatt).
* Klassenname ohne Personennamen (z. B. „Informatik Q1“, nicht „Q1 Frau Muster“).
* Keine personenbezogenen Daten in Aufgabentexten.
* **Ältere Konten** (vor dieser Version, Name im Klartext) werden beim nächsten Anmelden der Lehrkraft automatisch
  umgestellt: der Name wird verschlüsselt, der Klartext entfernt. Wichtig bei **GitHub**: Die Git-Historie enthält die
  alten Stände weiterhin. Wer dort echte Namen gespeichert hatte, sollte die Klasse archivieren, das Repository in GitHub
  löschen und die Klasse neu einrichten (am besten an einem anderen Speicherort).

## Löschkonzept

1. **Einzelne Konten**: Reiter *Klasse* → *Löschen …*. Das Konto ist sofort entfernt; Abgaben und Rückmeldungen
   (verschlüsselt) bleiben bis zum Löschen der Klasse erhalten.
2. **Am Schuljahresende**: Reiter *Klasse* → **Klasse archivieren und löschen …**
   * speichert eine ZIP-Datei auf Ihrem Rechner: `klassenliste.csv` (Kennung, Name), `rueckmeldungen-und-noten.csv`,
     alle Abgabe-Versionen im Klartext, die vollständigen Aufgaben;
   * löscht danach **alle Dateien** der Klasse im gemeinsamen Speicher (auch `class.json`; der Klassencode ist danach
     wertlos) und den lokalen Zwischenspeicher dieser Klasse.
   * Das Archiv enthält personenbezogene Daten: sicher aufbewahren und nach den schulischen Aufbewahrungsfristen löschen.
3. **Danach von Hand**:
   * GitHub: Repository in GitHub löschen (*Settings → Delete this repository*), sonst bleibt die Git-Historie; Token widerrufen.
   * WebDAV/Nextcloud: Papierkorb und Versionen des Ordners leeren (Nextcloud hebt gelöschte Dateien sonst eine Zeit lang
     auf); App-Passwort widerrufen.
   * Gemeinsamer Ordner: ggf. Papierkorb/Schattenkopien bzw. Sync-Papierkorb leeren.
   * Lehrkraft-Schlüsseldatei (`~/.codeatlas/school/keys/`) und Sicherungskopien löschen, wenn nicht mehr gebraucht.
   * Schülerrechner: Ordner `~/.codeatlas/school/online/` löschen.

## Für die Abstimmung mit der bzw. dem Datenschutzbeauftragten

Angaben, die häufig gefragt werden:

* **Zweck**: Verteilung von Programmieraufgaben, Abgabe von Lösungen, Rückmeldung und Bewertung im Informatikunterricht.
* **Betroffene**: Schülerinnen und Schüler der Klasse, Lehrkraft.
* **Daten**: Benutzerkennung (Pseudonym), Name (verschlüsselt), Quelltext der Abgaben, Abgabezeitpunkte, Noten und
  Kommentare (verschlüsselt), Passwort-Hashes.
* **Empfänger**: der gewählte Speicheranbieter (nur verschlüsselte Inhalte und Kennungen); keine Weitergabe an die
  Entwickler von CodeAtlas.
* **Drittland**: nur bei Wahl von GitHub (USA).
* **Löschung**: Funktion „Klasse archivieren und löschen“, siehe oben.
* **Technische Maßnahmen**: Ende-zu-Ende-Verschlüsselung der Inhalte, Pseudonymisierung, Signaturen gegen Manipulation,
  lokale Speicherung der Schlüssel, Passwortschutz.
