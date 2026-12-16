# CodeAtlas

CodeAtlas ist ein Lernwerkzeug für den Informatikunterricht. Es führt echte Java-Programme aus und zeigt ihre Wirkung
in einer synchronisierten Ansicht: Quellcode, Datenstruktur (zum Beispiel ein Graph), Variablen und Zeitleiste.
Schülerinnen und Schüler können jeden Schritt vor und zurück nachvollziehen, statt nur das Endergebnis zu sehen.

Aktueller Stand: Version 0.3.0 (Prototyp). Das Fenster hat drei Bereiche: **Java** (Programme Schritt für Schritt
nachvollziehen), **SQL** (Abfragen Stufe für Stufe) und **Theoretische Informatik** (Automaten, Grammatiken,
Kellerautomaten, Turingmaschinen, Komplexität). Dazu kommt der **Schulmodus** für Lehrkräfte und Schüler. Details stehen in
[PROJEKTSTATUS.txt](PROJEKTSTATUS.txt).

![Startansicht mit geladenem BFS-Beispiel](docs/images/1-start.png)

![Nach dem Ausführen: Schritt 10 von 65, Queue und visited in der Variablenansicht](docs/images/2-ausgefuehrt.png)

*(Die Bilder entstehen automatisch, siehe [Screenshots erzeugen](#screenshots-erzeugen). Sie dürfen jederzeit durch
eigene Aufnahmen ersetzt werden.)*

## Was kann CodeAtlas?

**Java**
- Editor mit Java-Farben, Einrückung, Suchen/Ersetzen, Haltepunkten; Einzeldatei oder Projektordner mit mehreren Dateien
- Echte Ausführung per Java-Debug-Schnittstelle (JDI): nächste Zeile, Variablen (auch `this` und statische Felder),
  Aufrufstapel, Aufrufbaum bei Rekursion, Ausgabe bis zum aktuellen Schritt
- Strukturansicht für Arrays (auch zweidimensional), Listen, Maps, Mengen, Queue/Stack, Records, eigene Objekte,
  verkettete Listen und Bäume
- Graphen: grafischer Editor, Breiten-/Tiefensuche, Dijkstra, Kruskal, Prim; eigene Graphklassen über „Graphrollen“
- Zeitleiste mit Zurück, Weiter, Sprung, Abspielen und Tastenkürzeln (F5, F8, F10, F11)
- Verständliche deutsche Fehlermeldungen bei Syntax- und Laufzeitfehlern, Hell/Dunkel und Beamer-Skalierung

**SQL**: eigene SQL-Engine im Speicher mit Zwischentabellen je Stufe (FROM, JOIN, WHERE, GROUP BY, HAVING, SELECT, ORDER BY, LIMIT)

**Theoretische Informatik**: endliche Automaten (DEA/NEA, Potenzmengenkonstruktion, Minimierung), reguläre Ausdrücke,
kontextfreie Grammatiken (Ableitungsbaum, CYK), Kellerautomaten (Keller und Konfigurationen Schritt für Schritt), Turingmaschinen, Komplexität; Aufgabenkarten mit Gegenbeispielen, Glossar

**Schulmodus**: Lehrkräfte erstellen Aufgaben mit automatischen Tests (auch versteckten), werten Abgaben der Klasse aus und
geben Rückmeldungen zurück; Schüler laden Aufgaben, testen und geben ab (zunächst über Dateien, ohne Internet)

## Installation und Start von GitHub

Alle fertigen Dateien stehen auf der Seite **Releases** des GitHub-Repositories
(<https://github.com/BeiMirLaeufts/CodeAtlas/releases>, rechts auf der Startseite unter „Releases“, dort die neueste Version).
Wähle unter „Assets“ die passende Datei:

| Dein Rechner | Datei |
| --- | --- |
| Mac mit Apple-Chip (M1, M2, M3, M4 …) | `CodeAtlas-<Version>-macos-apple-silicon.zip` |
| Mac mit Intel-Prozessor | `CodeAtlas-<Version>-macos-intel.zip` |
| Windows 10/11 (64 Bit), kein Java nötig | `CodeAtlas-<Version>-windows.zip` |
| Linux oder Mac mit eigenem Java 21 | `CodeAtlas-<Version>-java.zip` |

Welcher Mac? Apfel-Menü → „Über diesen Mac“ → „Chip“ bzw. „Prozessor“.

### Mac (kein Java nötig)

1. ZIP-Datei laden, per Doppelklick entpacken. Es entsteht `CodeAtlas.app`; zieh sie in „Programme“.
2. **Beim ersten Start**: Rechtsklick auf `CodeAtlas.app` → „Öffnen“ → im Warnfenster nochmal „Öffnen“. (macOS warnt, weil die App
   nicht von Apple notarisiert ist. Danach startet sie normal per Doppelklick.)
3. Zeigt macOS „… ist beschädigt“: Terminal öffnen und `xattr -cr /Applications/CodeAtlas.app` eingeben, dann Schritt 2 wiederholen.
   Auf neueren macOS-Versionen hilft sonst „Systemeinstellungen → Datenschutz & Sicherheit → Trotzdem öffnen“.
4. Beim ersten Start führt ein kurzer Rundgang durch die App (später über „Hilfe ▾ → Rundgang starten“).

### Windows (kein Java nötig)

1. `CodeAtlas-<Version>-windows.zip` laden. Rechtsklick auf die Datei → „Alle extrahieren …“ (nicht aus der ZIP heraus starten).
2. Im entpackten Ordner auf `CodeAtlas.cmd` doppelklicken.
3. Beim ersten Start warnt Windows SmartScreen („Der Computer wurde durch Windows geschützt“): auf „Weitere Informationen“, dann
   „Trotzdem ausführen“ klicken. Die App ist nicht signiert. Ein schwarzes Fenster kann kurz aufblitzen.

### Linux oder Mac mit eigenem Java

Voraussetzung ist ein **vollständiges JDK 21** (nicht nur eine JRE), z. B. Temurin 21 von <https://adoptium.net>.
Datei `CodeAtlas-<Version>-java.zip` laden, entpacken und im Terminal im entpackten Ordner starten:

```
java -jar CodeAtlas.jar
```

### Aus dem Quellcode

```
java Build.java          # baut build/CodeAtlas.jar
java -jar build/CodeAtlas.jar
```

Alternativ per Doppelklick auf `Start-CodeAtlas.command` (macOS) bzw. `Start-CodeAtlas.cmd` (Windows). Die Starter prüfen
Java-Version und Vollständigkeit des JDK und melden Probleme auf Deutsch. Installer (`.dmg`, `.msi`) baut der Workflow
`.github/workflows/release-mac.yml` und `release-windows.yml` (Anleitung: `docs/MAC-APP.md`, `docs/WINDOWS-APP.md`); sie sind ungetestet und ohne Zertifikat nicht signiert.

## Schnellstart

1. CodeAtlas starten. Das BFS-Beispiel ist bereits geladen.
2. **Code ausführen** klicken.
3. Mit **Weiter** / **Zurück** oder dem Regler durch die Schritte gehen. Der Graph, die Variablen (`queue`, `visited`) und
   die markierte Codezeile wechseln gemeinsam.
4. Im Reiter **Strukturen** Queue und Stack ansehen, über **Testgraph** eigene Knoten und Kanten eingeben.
5. Experiment: `queue.remove()` durch `((Deque<String>) queue).removeLast()` ersetzen und neu ausführen.

Mehr dazu: [Kurzanleitung für Schüler](docs/SCHUELER.md), [Hinweise für Lehrkräfte](docs/LEHRKRAFT.md).

## Architektur (Kurzfassung)

```
src/codeatlas/model/    Testdaten (Graph) und unveränderliche Zustände (Trace)
src/codeatlas/lesson/   Graph-API und Java-Beispiele (BFS, DFS, Arrays)
src/codeatlas/trace/    Kompilieren (javax.tools), Ausführen im getrennten Prozess per JDI, Momentaufnahmen
src/codeatlas/ui/       Swing-Oberfläche: Editor, Graph, Strukturen, Zeitleiste
checks/                 Abnahmetests (Aufzeichnung und Oberfläche, headless)
packaging/              Installer mit gebündeltem JDK (jpackage/jlink)
tools/                  Hilfswerkzeuge (Screenshot-Erzeugung)
```

Ablauf: Der Quelltext wird in einen Temp-Ordner kompiliert, in einer zweiten JVM unter Debugger-Kontrolle gestartet,
bei jeder Zeile wird eine Momentaufnahme der Variablen gespeichert. Die Oberfläche navigiert nur durch diese gespeicherten
Zustände. Keine externen Abhängigkeiten, nur das JDK. Mehr in [docs/ENTWICKLUNG.md](docs/ENTWICKLUNG.md).

## Sicherheitshinweis

CodeAtlas führt Java-Code mit den Rechten der angemeldeten Person aus. Nur eigenen oder vertrauenswürdigen Code laden.

## Screenshots erzeugen

```
java Build.java
java -Djava.awt.headless=true -cp build/CodeAtlas.jar tools/Screenshot.java docs/images
```

Das funktioniert ohne Bildschirm (auch in CI oder per SSH).

## Lizenz

Noch nicht festgelegt.

## Lizenz

CodeAtlas steht unter der [MIT-Lizenz](LICENSE): Nutzen, Weitergeben und Verändern ist erlaubt, solange der Lizenzhinweis erhalten bleibt. Die mitgelieferte Java-Laufzeit (Eclipse Temurin) steht unter eigener Lizenz (GPLv2 mit Classpath-Ausnahme), ihre Lizenztexte liegen im Ordner `runtime/legal`.
