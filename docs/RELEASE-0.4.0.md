## CodeAtlas 0.4.0

Lernwerkzeug für den Informatikunterricht: Java-Programme Schritt für Schritt nachvollziehen, SQL-Abfragen Stufe für Stufe, Theoretische Informatik (Automaten, Grammatiken, Turingmaschinen) und ein Schulmodus für Lehrkräfte und Schüler. Lizenz: MIT.

**Neu in dieser Version**
- **Bäume selbst bauen:** Im Graph-Editor („Testgraph“) gibt es einen Baum-Modus (Wurzel, Kinder anhängen und umordnen, Teilbaum löschen) und den Modus „Binärer Suchbaum“ (Zahlen einfügen, suchen, löschen mit Suchpfad, entartet gegen ausgeglichen, AVL-Prüfung, „Als Java-Code übernehmen“).
- **Neue Beispiele:** Preorder, Inorder, Postorder, Breitensuche im Baum, Höhe eines Baums; Beispielmenü nach Themen gegliedert.
- **Online-Klasse über GitHub:** Die Lehrkraft legt Schülerkonten an und veröffentlicht Aufgaben; Schüler melden sich an, öffnen Aufgaben in CodeAtlas und geben ab. Abgaben und Rückmeldungen sind verschlüsselt. Anleitung: `docs/SCHULMODUS-ONLINE.md`.
- **Richtige Apps:** Windows mit `CodeAtlas.exe`, Icon und Installer; Mac mit eigenem Namen und Icon im Dock.

### Herunterladen und starten
| Rechner | Datei |
| --- | --- |
| Mac mit Apple-Chip (M1–M4) | `CodeAtlas-0.4.0-macos-apple-silicon.zip` |
| Mac mit Intel-Prozessor | `CodeAtlas-0.4.0-macos-intel.zip` |
| Windows 10/11 (Installation) | `CodeAtlas-Setup-0.4.0.exe` |
| Windows 10/11 (ohne Installation) | `CodeAtlas-0.4.0-windows.zip` |

**Mac:** ZIP entpacken, `CodeAtlas.app` in „Programme“ ziehen. Beim ersten Start Rechtsklick → „Öffnen“ und bestätigen (oder Systemeinstellungen → Datenschutz & Sicherheit → „Trotzdem öffnen“). Java ist enthalten.

**Windows:** Installer starten (oder ZIP entpacken und `CodeAtlas.exe` öffnen). Bei der SmartScreen-Meldung „Weitere Informationen“ → „Trotzdem ausführen“. Java ist enthalten.

### Wichtig zu wissen
- Die Apps sind nicht signiert, deshalb die einmalige Bestätigung beim ersten Start.
- Getestet mit automatischen Tests ohne Bildschirm, nicht auf jedem echten Mac/Windows-Rechner. Der Online-Modus wurde gegen einen nachgebauten GitHub-Server getestet.
- Entwickelt mit Unterstützung von Claude (KI). Rückmeldungen sind willkommen.
