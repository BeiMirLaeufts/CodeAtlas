# CodeAtlas

CodeAtlas ist ein Lernwerkzeug für den Informatikunterricht. Es führt echte Java-Programme aus und zeigt ihre Wirkung
in einer synchronisierten Ansicht: Quellcode, Datenstruktur (zum Beispiel ein Graph), Variablen und Zeitleiste.
Schülerinnen und Schüler können jeden Schritt vor und zurück nachvollziehen, statt nur das Endergebnis zu sehen.

Aktueller Stand: Version 0.1.0 (Prototyp). Details stehen in [PROJEKTSTATUS.txt](PROJEKTSTATUS.txt).

![Startansicht mit geladenem BFS-Beispiel](docs/images/1-start.png)

![Nach dem Ausführen: Schritt 10 von 65, Queue und visited in der Variablenansicht](docs/images/2-ausgefuehrt.png)

*(Die Bilder entstehen automatisch, siehe [Screenshots erzeugen](#screenshots-erzeugen). Sie dürfen jederzeit durch
eigene Aufnahmen ersetzt werden.)*

## Was kann CodeAtlas?

- Editor mit Java-Farben, Zeilennummern, Öffnen und Speichern von `.java`-Dateien
- Echte Ausführung per Java-Debug-Schnittstelle (JDI): nächste Zeile, lokale Variablen, Aufrufstapel, Ausgabe
- Beispiele für Breitensuche (BFS) und Tiefensuche (DFS), editierbare gerichtete und ungerichtete Graphen
- Strukturansicht für Arrays, `ArrayList`, `LinkedList`, Queue, Stack und gängige Sets
- Zeitleiste mit Zurück, Weiter, direktem Sprung und Abspielen
- Verständliche Fehlermeldungen bei Syntax- und Laufzeitfehlern, Schrittlimit gegen Endlosschleifen

## Installation

### Variante A: Fertiges Paket (empfohlen, ohne Java-Installation)

Die Pakete enthalten ein eigenes Java und müssen nichts weiter installieren. Sie stehen unter
„Releases“ im GitHub-Repository bereit:

| System | Datei |
| --- | --- |
| macOS (Apple Silicon: M1 bis M4) | `CodeAtlas-<Version>-macos-arm64.dmg` |
| macOS (Intel) | `CodeAtlas-<Version>-macos-x64.dmg` |
| Windows 10/11 | `CodeAtlas-<Version>-windows-x64.msi` |

Hinweis: Die Pakete sind derzeit **nicht signiert**.
- macOS: Beim ersten Start Rechtsklick auf CodeAtlas, „Öffnen“ wählen und bestätigen.
- Windows: In der SmartScreen-Meldung „Weitere Informationen“, dann „Trotzdem ausführen“.

### Variante B: Mit eigenem JDK

Voraussetzung: ein **vollständiges JDK 21** (nicht nur eine JRE), z. B. Temurin 21 von <https://adoptium.net>.

```
java Build.java          # baut build/CodeAtlas.jar
```

Starten per Doppelklick auf `Start-CodeAtlas.command` (macOS) bzw. `Start-CodeAtlas.cmd` (Windows) oder mit
`java -jar build/CodeAtlas.jar`. Die Starter prüfen Java-Version und Vollständigkeit des JDK und melden Probleme auf Deutsch.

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
