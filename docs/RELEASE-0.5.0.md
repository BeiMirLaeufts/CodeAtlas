## CodeAtlas 0.5.0

Lernwerkzeug für den Informatikunterricht (Java Schritt für Schritt, SQL, Theoretische Informatik, Schulmodus). Lizenz: MIT.

**Neu in dieser Version**
- **NRW-Abiturklassen:** `List`, `Queue`, `Stack`, `BinaryTree`, `BinarySearchTree`, `ComparableContent`, `Graph`, `Vertex`, `Edge`, `DatabaseConnector`, `QueryResult` – ohne `import` nutzbar wie im Abitur, automatisch visualisiert (aktuelles Listenelement, Bäume, Graph mit Markierungen, Abfrageergebnis als Tabelle). Beispiele in der Gruppe „NRW-Abitur“. Eigene Implementierung nach der öffentlichen Schnittstellenbeschreibung.
- **Kellerautomaten** (neuer Theorie-Tab) mit Keller-Ansicht, Nichtdeterminismus, Beispielen und Aufgaben.
- **AVL-Bäume:** Rotationen Schritt für Schritt im Suchbaum-Modus. **Heap:** Einfügen, Entnehmen und Heapsort mit Baum- und Array-Ansicht.
- **Für den Unterricht:** Export als PNG/PDF (auch ganze Abläufe als Arbeitsblatt), Präsentationsmodus für den Beamer (F12), Vorhersage-Modus („Welchen Wert hat … gleich?“).
- **Datenschutz im Schulmodus:** keine Klarnamen im Speicher (Pseudonyme), Speicherort wahlweise Schulserver per WebDAV (z. B. Nextcloud) oder gemeinsamer Ordner statt GitHub, „Klasse archivieren und löschen“. Anleitung: `docs/DATENSCHUTZ.md`.

### Herunterladen und starten
| Rechner | Datei |
| --- | --- |
| Mac mit Apple-Chip (M1–M4) | `CodeAtlas-0.5.0-macos-apple-silicon.zip` |
| Mac mit Intel-Prozessor | `CodeAtlas-0.5.0-macos-intel.zip` |
| Windows 10/11 | `CodeAtlas-0.5.0-windows.zip` |

**Mac:** ZIP entpacken, `CodeAtlas.app` in „Programme“ ziehen, beim ersten Start Rechtsklick → „Öffnen“ (oder Systemeinstellungen → Datenschutz & Sicherheit → „Trotzdem öffnen“).
**Windows:** ZIP entpacken, `CodeAtlas.exe` öffnen; bei SmartScreen „Weitere Informationen“ → „Trotzdem ausführen“. Java ist jeweils enthalten.

### Wichtig zu wissen
- Apps nicht signiert (einmalige Bestätigung beim ersten Start).
- Automatisch getestet ohne Bildschirm; Online-Modus nur gegen nachgebaute Server (GitHub, WebDAV) getestet.
- Entwickelt mit Unterstützung von Claude (KI). Rückmeldungen willkommen.
