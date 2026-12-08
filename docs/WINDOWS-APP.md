# CodeAtlas für Windows

CodeAtlas gibt es für Windows 10 und 11 (64 Bit) als Installer und als portables ZIP. Java muss nicht installiert sein, es ist im Paket enthalten.

## Installation (empfohlen)

1. `CodeAtlas-Setup-<Version>.exe` herunterladen (Release-Seite auf GitHub).
2. Doppelklick auf die Datei. Windows fragt eventuell mit einer Warnung nach (siehe unten).
3. Im Installationsfenster auf „Weiter“ klicken, den Ordner so lassen und „Installieren“ wählen. Administratorrechte sind nicht nötig; installiert wird nach `%LOCALAPPDATA%\Programs\CodeAtlas` (nur für den eigenen Benutzer).
4. Am Ende „CodeAtlas jetzt starten“ angehakt lassen und auf „Fertig“ klicken.

Es entstehen eine Verknüpfung auf dem Desktop und eine im Startmenü, beide mit dem CodeAtlas-Symbol.

## Portable Version (ZIP)

1. `CodeAtlas-<Version>-windows.zip` herunterladen.
2. Rechtsklick, „Alle extrahieren …“, einen Ordner wählen. Nicht aus der ZIP heraus starten.
3. `CodeAtlas.exe` doppelklicken. Wenn das nicht klappt, als Notlösung `CodeAtlas.cmd` verwenden.

## Warnung „Der Computer wurde durch Windows geschützt“ (SmartScreen)

Die Dateien sind derzeit nicht digital signiert, weil dafür ein kostenpflichtiges Zertifikat nötig ist. Windows zeigt daher „Unbekannter Herausgeber“. Das ist kein Hinweis auf Schadsoftware, sondern nur auf die fehlende Signatur.

1. In der blauen Meldung auf **Weitere Informationen** klicken.
2. Dann auf **Trotzdem ausführen** klicken.

Wurde die ZIP-Datei oder das Setup aus dem Internet geladen und lässt sich nicht öffnen: Rechtsklick auf die Datei, „Eigenschaften“, unten „Zulassen“ ankreuzen, „OK“.

## Deinstallation

„Einstellungen“ → „Apps“ → „Installierte Apps“ → „CodeAtlas“ → „Deinstallieren“. Alternativ im Startmenü „CodeAtlas deinstallieren“. Die portable Version wird einfach durch Löschen des Ordners entfernt.

## Für Entwickler: Pakete bauen

Auf Linux (oder WSL/macOS):

```
sudo apt-get install -y mingw-w64 nsis zip unzip
java Build.java
packaging/build-windows.sh
```

Ergebnis in `dist/windows/`: `CodeAtlas-<Version>-windows.zip` und `CodeAtlas-Setup-<Version>.exe`. Das Skript lädt das Temurin-21-JDK für Windows von github.com (SHA-256-geprüft, Cache in `build/mac-cache`), kompiliert den Starter `packaging/windows/launcher.c` (mit Icon, Versionsinfo und Manifest) und baut den NSIS-Installer `packaging/windows/installer.nsi`. Das Icon `packaging/CodeAtlas.ico` entsteht mit `python3 packaging/windows/make-ico.py` aus `packaging/icon/`. Die Version kommt aus `PROJEKTSTATUS.txt` oder aus `APP_VERSION`.

Der Workflow `.github/workflows/release-windows.yml` macht dasselbe auf GitHub (manuell starten oder per Tag `v*`) und hängt die Dateien bei einem Tag an das Release. `release.yml` baut dort nur noch macOS. Gewählt wurde diese Pipeline statt `jpackage`, weil sie lokal und in der Cloud identisch läuft und Starter, Icon, Installer und Signatur voll kontrolliert.

## Später signieren (SmartScreen-Warnung loswerden)

1. Ein Code-Signing-Zertifikat besorgen (OV oder EV, z. B. von DigiCert, Sectigo, SSL.com) und als `.pfx`-Datei mit Passwort exportieren. EV-Zertifikate bauen Reputation sofort auf, bei OV wächst sie mit der Zeit. (Azure Trusted Signing wird von der aktuellen Pipeline nicht unterstützt; dafür müsste ein Signierschritt mit `azure/trusted-signing-action` auf einem Windows-Runner ergänzt werden.)
2. Die PFX-Datei in Base64 umwandeln, z. B. unter Linux/Mac `base64 -w0 zertifikat.pfx`, unter Windows PowerShell `[Convert]::ToBase64String([IO.File]::ReadAllBytes("zertifikat.pfx"))`.
3. In GitHub im Repository: **Settings → Secrets and variables → Actions → New repository secret**:
   - `WINDOWS_CERTIFICATE_PFX_BASE64`: der Base64-Text
   - `WINDOWS_CERTIFICATE_PASSWORD`: das Passwort der PFX-Datei
4. Workflow „Release Windows“ neu starten. Ist das Secret vorhanden, signiert er `CodeAtlas.exe` und den Installer automatisch (Zeitstempel inklusive). Ohne Secret entsteht wie bisher ein unsignierter Build.

Zertifikat und Passwort niemals ins Repository oder in einen Chat schreiben, nur in die GitHub-Secrets.

## Bekannte Grenzen

- Dateizuordnung für `.catask`/`.casub` ist nicht eingerichtet; CodeAtlas wertet Kommandozeilenargumente derzeit nicht aus (der Starter reicht sie aber an die App weiter).
- Der Installer ist für den aktuellen Benutzer, nicht für alle Benutzer des Rechners.
- Das mitgelieferte JDK ist das vollständige Temurin-JDK (ca. 200 MB entpackt); eine Verkleinerung mit jlink wurde bewusst nicht gewagt.
