## CodeAtlas 0.3.0

Lernwerkzeug für den Informatikunterricht: Java-Programme Schritt für Schritt nachvollziehen, SQL-Abfragen Stufe für Stufe, Theoretische Informatik (Automaten, Grammatiken, Turingmaschinen) und ein Schulmodus für Lehrkräfte und Schüler.

**Neu in dieser Version**
- Neues warmes Design (Werkstatt: Anthrazit, Messing, Kupfer; hell: Papier und Eiche) mit App-Icon
- Kurzer Rundgang beim ersten Start (später über „Hilfe ▾ → Rundgang starten“)
- Viele Fehlerbehebungen aus Tests als Schüler und Lehrkraft (Sandbox, Umlaute in Namen, SQL, Automaten-Aufgaben u. a.)

### Starten (Schritt für Schritt)
**Mac mit Apple-Chip (M1, M2, M3, M4):** `CodeAtlas-0.3.0-macos-apple-silicon.zip` laden, entpacken, `CodeAtlas.app` in „Programme“ ziehen. Beim ersten Start **Rechtsklick → „Öffnen“** und nochmal „Öffnen“ bestätigen (die App ist nicht von Apple notarisiert). Zeigt macOS „beschädigt“: im Terminal `xattr -cr /Applications/CodeAtlas.app`, dann erneut Rechtsklick → „Öffnen“. Java ist schon enthalten.

**Mac mit Intel-Prozessor:** `CodeAtlas-0.3.0-macos-intel.zip`, gleiche Schritte.

**Windows 10/11 (64 Bit):** `CodeAtlas-0.3.0-windows.zip` laden, per Rechtsklick „Alle extrahieren …“, im Ordner auf `CodeAtlas.cmd` doppelklicken. Bei der SmartScreen-Warnung „Weitere Informationen“ → „Trotzdem ausführen“. Java ist schon enthalten.

**Linux oder Mac mit eigenem Java 21 (JDK):** `CodeAtlas-0.3.0-java.zip` laden, entpacken und im Terminal im entpackten Ordner `java -jar CodeAtlas.jar` ausführen.

### Wichtig zu wissen
- Nur headless getestet (Tests ohne Bildschirm), nicht auf einem echten Mac oder Windows-Rechner.
- Die Mac-Pakete sind nicht signiert. Der Schulmodus arbeitet zunächst über Dateien; die GitHub-Anbindung fehlt noch.
- Die Sandbox für Schülercode schützt vor Versehen, nicht vor gezielten Angriffen.
- Weitere offene Punkte: `PROJEKTSTATUS.txt` im Repository.
