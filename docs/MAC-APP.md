# CodeAtlas als Mac-App

CodeAtlas gibt es für macOS als `CodeAtlas.app` (Dock und Programmwechsler zeigen den Namen und das Symbol von CodeAtlas).
Java muss nicht installiert sein, die App bringt ihr eigenes Java 21 mit.

Welche Datei? Apple-Chip (M1, M2, M3, M4 …): `arm64` bzw. `aarch64`. Älterer Intel-Mac: `x64`.
Prüfen: Apfel-Menü, „Über diesen Mac“, „Chip“ oder „Prozessor“.

## A. Heute: App öffnen, solange sie noch nicht notarisiert ist

Ohne Apple-Entwicklerkonto kann niemand eine App so ausliefern, dass macOS sie ohne Rückfrage öffnet.
Die Warnung ist ein Schutz von Apple und kein Fehler der App. Apple sieht dafür diese Schritte vor:

1. Die heruntergeladene `.dmg` öffnen (oder die `.zip` entpacken) und `CodeAtlas.app` in den Ordner „Programme“ ziehen.
2. Im Ordner „Programme“ mit **Rechtsklick** (oder Ctrl + Klick) auf `CodeAtlas` klicken und **„Öffnen“** wählen.
3. Im Dialog nochmals **„Öffnen“** klicken. Danach startet die App wie jede andere per Doppelklick.

Wenn nur „Fertig“ oder „In den Papierkorb legen“ angeboten wird (neuere macOS-Versionen):

1. Einmal normal doppelklicken, die Meldung wegklicken.
2. **Systemeinstellungen, Datenschutz & Sicherheit** öffnen und nach unten scrollen.
3. Bei der Meldung zu CodeAtlas auf **„Trotzdem öffnen“** klicken, mit Passwort oder Touch ID bestätigen und im nächsten Dialog „Öffnen“ wählen.

## B. Später ganz ohne Warnung: Signieren und Notarisieren

Das macht der GitHub-Workflow **Release Mac** automatisch. Du musst nur einmalig die Zugangsdaten eintragen.

### 1. Apple Developer Program
- Anmelden auf <https://developer.apple.com/programs/> mit einer Apple-ID (Zwei-Faktor-Authentifizierung muss aktiv sein).
- Kosten: 99 US-Dollar pro Jahr. Freischaltung: bei Privatpersonen oft innerhalb von 1 bis 2 Tagen, in Einzelfällen länger.

### 2. Zertifikat „Developer ID Application“ erzeugen und als .p12 exportieren
1. Auf einem Mac Xcode öffnen: **Xcode, Settings, Accounts**, Apple-ID hinzufügen, das Team auswählen, **Manage Certificates**.
2. Unten links auf **+** klicken, **Developer ID Application** wählen. (Alternativ im Entwicklerportal unter Certificates, Identifiers & Profiles.)
3. Programm **Schlüsselbundverwaltung** öffnen, „Anmeldung“, „Meine Zertifikate“. Das Zertifikat „Developer ID Application: Dein Name (TEAMID)“ per Rechtsklick **Exportieren** als `.p12`, mit einem Passwort schützen (das ist `APPLE_CERTIFICATE_PASSWORD`).
4. Den Namen des Zertifikats (genau wie in der Schlüsselbundverwaltung, z. B. `Developer ID Application: Max Muster (AB12CD34EF)`) merken: das ist `APPLE_SIGNING_IDENTITY`.
5. Die `.p12` in Base64 umwandeln und in die Zwischenablage legen: im Terminal `base64 -i Zertifikat.p12 | pbcopy`. Danach die `.p12` sicher aufbewahren und nicht ins Repository legen.

### 3. App-spezifisches Passwort
Auf <https://account.apple.com> anmelden, **Anmeldung und Sicherheit, App-spezifische Passwörter**, neues Passwort erzeugen (Name z. B. „CodeAtlas“). Es sieht aus wie `abcd-efgh-ijkl-mnop`.

### 4. Team-ID
Auf <https://developer.apple.com/account> unter **Membership details** steht die **Team ID** (10 Zeichen, z. B. `AB12CD34EF`).

### 5. Secrets in GitHub eintragen
Repository auf GitHub, **Settings, Secrets and variables, Actions, New repository secret**. Genau diese sechs Namen:

| Name | Inhalt |
|---|---|
| `APPLE_CERTIFICATE_P12_BASE64` | Base64-Text der .p12 (Schritt 2.5) |
| `APPLE_CERTIFICATE_PASSWORD` | Passwort der .p12 |
| `APPLE_SIGNING_IDENTITY` | z. B. `Developer ID Application: Max Muster (AB12CD34EF)` |
| `APPLE_ID` | Apple-ID (E-Mail) |
| `APPLE_APP_SPECIFIC_PASSWORD` | App-spezifisches Passwort (Schritt 3) |
| `APPLE_TEAM_ID` | Team-ID (Schritt 4) |

Die Werte nur in dieses GitHub-Formular eintragen, niemals in Chats, Issues oder Dateien im Repository.

### 6. Workflow starten und Ergebnis holen
1. Auf GitHub **Actions, Release Mac, Run workflow** (oder einen Tag wie `v0.3.1` pushen; dann entsteht automatisch ein Release mit den Dateien).
2. Nach einigen Minuten (die Notarisierung kann dauern) im abgeschlossenen Lauf unter **Artifacts** `CodeAtlas-aarch64` und `CodeAtlas-x64` herunterladen. Darin liegen `.dmg` und `.zip`.
3. Fehlen Secrets, läuft der Workflow trotzdem durch und liefert einen ungesignierten Build. Im Job-Log steht dann eine deutliche Warnung; es gilt wieder Abschnitt A.

## Technische Hinweise
- Der Workflow nutzt unser Skript `packaging/build-mac-app.sh` statt `jpackage`. Grund: Es verwendet das unveränderte Temurin-JDK (Herstellersignatur bleibt erhalten), ist unter Linux wie auf dem Mac reproduzierbar und setzt Name, Icon und Info.plist exakt selbst. Die Signierung (Hardened Runtime, Entitlements aus `packaging/mac/entitlements.plist`: allow-jit, allow-unsigned-executable-memory, disable-library-validation) erfolgt im Workflow von innen nach außen.
- Das Skript startet Java mit `-Xdock:name`, `-Xdock:icon` und `-Dapple.awt.application.name`; zusätzlich setzt die App ihr Symbol über `java.awt.Taskbar` (`AppIcon`).
- Releases: `release-mac.yml` baut und veröffentlicht die Mac-Dateien. `release.yml` baut nur noch Windows. Beide hängen ihre Dateien an dasselbe Tag-Release an.
- Dokumentendateitypen (.java, .catask, .casub) sind bewusst nicht in der Info.plist eingetragen, weil die App noch keine „Datei öffnen“-Ereignisse von macOS verarbeitet.
