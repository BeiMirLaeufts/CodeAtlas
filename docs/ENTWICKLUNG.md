# CodeAtlas: Entwicklung

## Voraussetzungen

Vollständiges JDK 21, sonst nichts. Es gibt keine externen Abhängigkeiten, kein Maven und kein Gradle.

## Bauen und testen

```
java Build.java            # build/CodeAtlas.jar
java Build.java --check    # zusätzlich Abnahmetests (checks/), headless
```

`Build.java` kompiliert `src/` mit `javac` (über `ToolProvider`), packt das JAR (Main-Class `codeatlas.ui.Main`) und führt mit
alle Abnahmetests aus `Build.java` aus (Aufzeichnung, Editor und Projekte, Strukturen, Graphen, SQL, Theorie, Schulmodus, Oberfläche, jeweils ohne Bildschirm). `--check` muss vor
jedem Commit grün sein. Auf dem CI läuft derselbe Befehl unter Linux, macOS und Windows.

## Struktur

| Pfad | Inhalt |
| --- | --- |
| `src/codeatlas/model/` | Unveränderliche Daten: `GraphSpec`, `Trace` (Momentaufnahmen) |
| `src/codeatlas/lesson/` | Lehr-API `Graph`/`Lesson` für Schülercode, `Examples` (BFS/DFS/Arrays) |
| `src/codeatlas/trace/` | `SourceCompiler` (javax.tools), `TraceRunner` (JDI, startet zweite JVM), `SnapshotReader` |
| `src/codeatlas/ui/` | `Main`, `Workbench` (Hauptfenster), `CodeEditor`, `GraphCanvas`, `StructuresPane`, `Theme` |
| `checks/` | Abnahmetests, werden vom Build gegen das fertige JAR ausgeführt |
| `packaging/` | `build-installer.java` (jlink + jpackage) |
| `tools/` | `Screenshot.java` |
| `.github/workflows/` | `ci.yml` (Build/Test), `release-mac.yml`, `release-windows.yml` (Installer) |

Wichtig: Die Aufzeichnung startet das Zielprogramm per `LaunchingConnector` aus dem `java.home` des laufenden Runtime-Images
(`bin/java`). Das gebündelte Runtime-Image muss deshalb `jdk.jdi`, `jdk.jdwp.agent` und `jdk.compiler` enthalten und ein
echtes `bin/java` besitzen. `packaging/build-installer.java` baut es daher selbst mit `jlink` (nicht über jpackages
`--add-modules`, das auf Linux kein `bin/` mitliefert).

## Pakete mit gebündeltem JDK bauen

```
java packaging/build-installer.java --selftest                 # app-image im Ordner dist/ (jedes System)
java packaging/build-installer.java --type dmg --version 0.3.0  # nur macOS
java packaging/build-installer.java --type msi --version 0.3.0  # nur Windows, WiX Toolset 3.x nötig
```

`--selftest` prüft, dass das Runtime-Image die benötigten Module enthält. Auf macOS wird eine Hauptversion 0 als 1.x verpackt
(jpackage verlangt Hauptversion > 0). Die Pakete sind nicht signiert/notarisiert; Signierung würde zusätzliche Secrets im
Release-Workflow brauchen (Apple Developer ID, Windows-Zertifikat).

### Mac-App ohne macOS bauen

`packaging/build-mac-app.sh aarch64` (Apple Silicon) bzw. `x64` (Intel) baut auf jedem System, auch unter Linux, eine
`CodeAtlas.app` mit mitgeliefertem Temurin-JDK 21 und legt sie als ZIP in `dist/mac/` ab. Voraussetzung ist `build/CodeAtlas.jar`
(`java Build.java`). Das JDK wird von GitHub geladen und gegen die veröffentlichte SHA-256-Summe geprüft. Die App ist nicht
signiert; beim ersten Start: Rechtsklick → „Öffnen“.

## Release

Tag `vX.Y.Z` pushen. `release-mac.yml` und `release-windows.yml` bauen die Pakete und hängen
die Dateien an ein GitHub-Release. Alternativ „Run workflow“ mit Versionsangabe (erzeugt nur Artefakte).

## Screenshots erzeugen

```
java Build.java
java -Djava.awt.headless=true -cp build/CodeAtlas.jar tools/Screenshot.java docs/images
```

Das Skript rendert das Hauptfenster per `printAll` in ein `BufferedImage`, ohne Bildschirmserver. Es greift per Reflection auf
`Workbench` zu und muss bei Umbenennungen angepasst werden.

## Beitragen

- Kleine, thematisch getrennte Commits mit deutscher oder englischer, aber klarer Nachricht.
- Neue Funktionen mit Abnahmefall in `checks/` absichern. Ein neuer Test sollte gegen den alten Code nachweislich scheitern.
- `PROJEKTSTATUS.txt` bei jedem Schritt um Fortschritt und Tests ergänzen.
- Keine Abhängigkeiten hinzufügen. Oberflächentexte auf Deutsch.
- Hinweis zu Tests: Maschinen mit gesetztem `JAVA_TOOL_OPTIONS` erzeugen Hinweiszeilen auf stderr; der Code filtert sie.
