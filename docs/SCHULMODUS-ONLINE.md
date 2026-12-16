# Schulmodus online: Konten und gemeinsamer Speicher

Paket `codeatlas.school.online` (nur JDK 21, keine Abhängigkeiten). Kein eigener Server: Als gemeinsamer Speicher dient
je Klasse ein **WebDAV-Ordner** (Schul-Nextcloud, Logineo NRW), ein **gemeinsamer Ordner** oder ein **privates
GitHub-Repository**. Datenschutz für Lehrkräfte: [DATENSCHUTZ.md](DATENSCHUTZ.md). Dieses Dokument beschreibt die öffentliche API (für die Oberfläche) und
das Sicherheitsmodell (ehrlich, mit Grenzen).

## Überblick der Klassen

| Klasse | Aufgabe |
|---|---|
| `ClassStore` | Speicher-Schnittstelle: `read`, `write` (mit `expectedVersion`), `delete`, `list`, `exists`, `update` (Lesen-Ändern-Schreiben mit Wiederholung). Pfade relativ, mit `/`. |
| `GitHubStore` | GitHub Contents API über `java.net.http`; Basis-URL austauschbar; Proxy-Systemeigenschaften des JDK werden beachtet. |
| `FolderStore` | Dieselbe Schnittstelle auf einem Ordner (gemeinsamer Ordner, Tests). Konfliktschutz nur innerhalb eines Prozesses. |
| `WebDavStore` | WebDAV über `java.net.http`: PROPFIND (Depth 1), GET, PUT, DELETE, MKCOL; Version = ETag, `If-Match` / `If-None-Match: *` (412 = Konflikt); Basic-Auth mit App-Passwort. |
| `ClassArchive` | „Klasse archivieren und löschen“: Export als ZIP (Klassenliste, Abgaben, Noten), danach alle Dateien im Speicher löschen. |
| `StoreException` / `ConflictException` | Fehler mit deutscher Meldung und `kind()` (`AUTH`, `FORBIDDEN`, `NOT_FOUND`, `RATE_LIMIT`, `OFFLINE`, `TOO_LARGE`, `CONFLICT`, `SERVER`, `OTHER`). Beide sind `IOException`. |
| `ClassAccess` | Der **Klassencode**: GitHub `CA1-…-XXXX` (unverändert: Repo, Token, Fingerprint), Ordner/WebDAV `CA2-…-XXXX` (Base64 von `ordner\n<pfad>\n<fp>` bzw. `webdav\n<url>\n<user>\n<app-passwort>\n<fp>`). `kind()`, `folder(...)`, `webdav(...)`, `parse`, `encode`, `openStore`. `toString` enthält nie Token/Passwort. |
| `TeacherSetup` | Einrichtung durch die Lehrkraft: Token/Repo prüfen, Repo anlegen, Struktur initialisieren, Schlüssel erzeugen. Für Ordner/WebDAV: `checkStore(target)`, `initialize(target, klasse, passwort)` mit `target` = `ClassAccess.folder/webdav(..., ClassAccess.NO_FINGERPRINT)`. |
| `Accounts` | Schüler-Konten (anlegen, importieren, zurücksetzen, sperren, löschen, Zugangsblätter) und `login`. |
| `Session` | Ergebnis des Logins: Rolle (`Role.LEHRER`/`Role.SCHUELER`), `user()`, `displayName()`, `store()`, `mustChangePassword()`, `changePassword`, `backend()`. |
| `OnlineBackend` | `SchoolBackend` über den Speicher; zusätzlich Zuweisung, Historie, Signaturstatus, Abgabe-Warteschlange. |
| `Security` | Parameter (PBKDF2-Iterationen, Sperre, Verzögerung); `forTests()`. |

## Ablauf Lehrkraft

1. In GitHub: privates Repository anlegen (oder `TeacherSetup.createRepo` mit einem Admin-Token) und ein
   **Fine-grained token** erzeugen (Anleitung unten).
2. `TeacherSetup.check(apiBase, owner, repo, token)` liefert `TokenCheck` (GitHub-Login, Repo privat, schreibbar) oder wirft `StoreException`.
3. `TeacherSetup.initialize(apiBase, owner, repo, token, className, teacherPassword)` legt `class.json`, `accounts/`, `tasks/`,
   `submissions/`, `feedback/`, `private/` an, erzeugt das Schlüsselpaar (privat: lokal, passwortgeschützt unter
   `~/.codeatlas/school/keys/`) und gibt `ClassAccess` zurück. `access.encode()` ist der **Klassencode** für die Klasse.
4. Login: `Accounts.login(access, Accounts.TEACHER_USER /* "lehrkraft" */, teacherPassword)` → `Session` (Rolle LEHRER).
   Zweiter Rechner: Schlüsseldatei kopieren (`TeacherSetup.exportKeyFile` / `importKeyFile`).
5. `new Accounts(session)`: `create(name, user|null, startPassword|null)`, `importList(text)`, `resetPassword(user)`, `setDisabled`, `delete`,
   `list()`, `Accounts.accessSheet(created, access)` / `accessSheetCsv(...)`. Startpasswörter stehen **nur** im Rückgabewert
   (`Created`), nirgends gespeichert; danach nicht mehr abrufbar (nur zurücksetzen).
6. `session.backend()` → `OnlineBackend`: `saveTask` (veröffentlicht; Standard: alle Schüler), `assign(id, Assignment)`,
   `unpublish(id)` (zurücknehmen), `deleteTask(id)`, `submissions(taskId)` (letzte, geprüfte Abgaben), `received(taskId)` (mit
   Status `OK` / `SIGNATURE_INVALID` / `UNREADABLE` und Versionen), `history(taskId, user)`, `saveFeedback`, `feedbacks`.

## Ablauf Schüler

1. Klassencode einfügen: `ClassAccess.parse(text)` (wirft `IllegalArgumentException` mit deutscher Meldung bei Tippfehlern).
2. `Accounts.login(access, user, password)` → `Session`. Falsche Eingaben: immer `LoginException` mit
   „Benutzername oder Passwort stimmt nicht“. Gesperrt: „Dieses Konto ist gesperrt“. Zu viele Fehlversuche (lokal): Wartezeit.
   Netzfehler: `StoreException` mit `kind() == OFFLINE`.
3. Ist `session.mustChangePassword()`: `session.changePassword(altes, neues)` (Mindestlänge 8).
4. `session.backend()`: `tasks()` (nur zugewiesene; offline aus dem Cache), `task(id)`, `saveSubmission(s)` bzw.
   `submit(s)` (`SENT`/`QUEUED`), `pendingCount()`, `flushQueue()`, `feedback(taskId, user)`.
   `Submission.student()` ist der **Benutzername** (eindeutiger Schlüssel); `backend.displayName(user)` liefert den Namen.

## Repository-Struktur

```
class.json                       Klassenname, öffentliche Lehrkraft-Schlüssel, Fingerprint
accounts/<user>.json             Konto, Format 2 (Salt, Hash, öffentliche Schlüssel, mit Passwort verpackter privater
                                 Schlüssel, Treuhandkopie, Lehrkraft-Signatur, mustChange, disabled, Name nur verschlüsselt:
                                 nameTeacher an die Lehrkraft, nameSelf an das Konto). Format 1 hatte displayName im
                                 Klartext; Accounts.migrateNames() stellt nach jedem Lehrkraft-Login um.
tasks/<id>.catask                Schülerfassung (ohne versteckte Tests), ZIP wie Packages.writeTask
tasks/<id>.assign.json           Zuweisung {"all":true,"users":[...]}
private/<id>.enc                 Vollständige Aufgabe, an die Lehrkraft verschlüsselt (Wiederherstellung)
submissions/<id>/<user>/<zeit>.casub.enc   Abgabe, an die Lehrkraft verschlüsselt, vom Schüler signiert; je Abgabe eine Datei
feedback/<id>/<user>.enc         Rückmeldung, an den Schüler verschlüsselt, von der Lehrkraft signiert
```

## Kryptographie

* Kennwort → PBKDF2-HMAC-SHA256 (≥ 310 000 Iterationen) → Hauptschlüssel; daraus per HMAC getrennt der
  Anmelde-Hash und der Verpackungsschlüssel. Der Hash wird zeitkonstant verglichen; die eigentliche Schranke ist der
  AES-GCM-verpackte private Schlüssel (falsches Passwort → Entschlüsselung scheitert).
* Je Konto X25519 (Verschlüsselung) und Ed25519 (Signatur). Hybrid: flüchtiger X25519-Schlüssel + HKDF-SHA256 + AES-256-GCM
  (statt RSA-OAEP: schneller, kürzere Schlüssel, im JDK 21 eingebaut). Der Pfad geht als zusätzlich authentifizierte Daten ein.
* Der Fingerprint des Lehrkraft-Schlüssels steckt im Klassencode; Schüler lehnen eine ausgetauschte `class.json` ab.
* Die Lehrkraft signiert jedes Konto (Name + öffentliche Schlüssel); Schüler prüfen das beim Login.

## Sicherheitsmodell (ehrlich)

* **Der Klassencode enthält ein Token mit Lese-/Schreibrecht auf das Repository.** Wer ihn hat, kann technisch alle Dateien
  des Repositories lesen, überschreiben und löschen, auch Konten anderer Schüler. Er gehört nur an die Klasse; Weitergabe
  nach außen ist Weitergabe des Zugangs.
* **Vertraulichkeit** schützen Verschlüsselung und Passwörter: Abgaben kann nur die Lehrkraft lesen, Rückmeldungen nur der
  jeweilige Schüler (und die Lehrkraft), versteckte Testwerte liegen nie im Klartext im Repository (nur in `private/*.enc`).
  Aufgaben (Schülerfassung) und die Benutzerkennungen sind für alle mit Klassencode lesbar; Anzeigenamen nur verschlüsselt.
  Kennungen sollten Pseudonyme sein (`Accounts.suggestUser` schlägt `s01`, `s02`, … vor). Commit-Nachrichten sind neutral.
* **Manipulation und Löschung** werden nicht verhindert, nur erkannt: GCM-Authentifizierung, Signaturen
  (Abgaben vom Schüler, Rückmeldungen und Konten von der Lehrkraft) und Git-Historie (die Lehrkraft kann Dateien aus der
  Historie wiederherstellen). Ein Mitschüler kann Abgaben löschen oder alte Versionen zurückspielen; die Historie zeigt es.
* Wer das Repository liest (Klassencode), kann Passwörter **offline raten**; es bremst nur PBKDF2 und die Passwortstärke.
  Startpasswörter sind zufällig und werden bei der ersten Anmeldung geändert.
* Die Lehrkraft kann Konto-Schlüssel der Schüler über die Treuhandkopie entschlüsseln (nötig fürs Zurücksetzen von
  Passwörtern, ohne dass alte Rückmeldungen unlesbar werden).
* **Die Sperre nach Fehlversuchen gilt nur lokal** (auf dem Rechner, an dem getippt wird); ohne Server gibt es keine
  zentrale Zählung.
* Der Zeitstempel einer Abgabe stammt von der Schüleruhr (nicht manipulationssicher); zusätzlich zählt der Git-Commit.
* Tokens und Passwörter stehen in keiner Meldung und keinem Log. Schlüsseldateien liegen passwortgeschützt unter `~/.codeatlas/school/`.
* Dateigrenze: 5 MB je Datei; größere Dateien werden mit klarer Meldung abgelehnt.

## Weitere Hinweise für die Oberfläche

* Alle Methoden blockieren (Netzwerk, PBKDF2 ca. 0,1 bis 0,3 s je Konto): im Hintergrund-Thread aufrufen. Ein Klassenimport mit 30 Konten dauert einige Sekunden.
* Listenimport (`Accounts.importList`): eine Zeile je Person, `Anzeigename[;Benutzername[;Startpasswort]]`, Trenner Semikolon oder Tabulator (Kommas gehören zum Namen); Kopfzeile wird erkannt. `ImportResult.problems()` enthält Hinweise je übersprungener Zeile.
* `Assignment` (alle / bestimmte Benutzer) ist nur eine Sichtbarkeitsregel der App, keine Zugriffskontrolle: Die Schülerfassung jeder Aufgabe ist für alle mit Klassencode lesbar.
* Abgaben liegen je Version in `submissions/<id>/<user>/<zeit>.casub.enc` (Historie bleibt erhalten).
* Rückmeldungen sind zweifach verschlüsselt (an Schüler und Lehrkraft), damit die Lehrkraft sie auch von einem zweiten Rechner lesen kann.
* Lokale Daten: `~/.codeatlas/school/keys/` (Lehrkraft-Schlüssel), `~/.codeatlas/school/online/<owner>_<repo>/<user>/` (Cache, Warteschlange `outbox/`, eigene Abgaben `submitted/`), `~/.codeatlas/school/attempts.json` (lokale Fehlversuche).
* Test: `checks/OnlineSchoolCheck.java` (Mock der GitHub-Contents-API auf localhost); `Security.forTests()` setzt wenige PBKDF2-Iterationen.
* Offen: echter Test gegen api.github.com, Oberfläche, Rate-Limit-Verhalten bei sehr großen Klassen.

## Token erstellen (Schritt für Schritt)

1. GitHub → Profilbild → **Settings** → ganz unten **Developer settings** → **Personal access tokens** → **Fine-grained tokens** → **Generate new token**.
2. Name z. B. „CodeAtlas Klasse 10a“; **Expiration**: Ende des Schuljahres.
3. **Repository access**: *Only select repositories* → nur das Klassen-Repository.
4. **Permissions → Repository permissions → Contents: Read and write** (alles andere bleibt aus; *Metadata: Read* kommt automatisch).
5. **Generate token**, Wert kopieren (wird nur einmal gezeigt) und in CodeAtlas einfügen.
6. **Widerrufen/Rotieren**: Settings → Developer settings → Fine-grained tokens → Token → *Delete* (oder neues Token erzeugen,
   in CodeAtlas neuen Klassencode erzeugen und an die Klasse verteilen). Repository und Konten bleiben erhalten.
7. Das Repository muss **privat** sein (Settings → General → Danger Zone → Change visibility).
