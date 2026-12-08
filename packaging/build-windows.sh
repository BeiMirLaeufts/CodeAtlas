#!/usr/bin/env bash
# Baut CodeAtlas für Windows 10/11 (x64) auf Linux (oder macOS/WSL):
#   dist/windows/CodeAtlas-<Version>-windows.zip     portabel: CodeAtlas.exe + runtime (Temurin 21) + Jar
#   dist/windows/CodeAtlas-Setup-<Version>.exe       Installer (NSIS), pro Benutzer, ohne Administratorrechte
#
#   java Build.java                 # erzeugt build/CodeAtlas.jar
#   packaging/build-windows.sh      # braucht: mingw-w64, nsis, zip, unzip, curl (apt-get install mingw-w64 nsis zip unzip)
#
# Ohne Code-Signing-Zertifikat zeigt Windows SmartScreen beim ersten Start "Unbekannter Herausgeber"
# (siehe docs/WINDOWS-APP.md). Signieren: .github/workflows/release-windows.yml.
set -euo pipefail

JDK_TAG="${JDK_TAG:-jdk-21.0.9+10}"
JDK_FILE="${JDK_TAG#jdk-}"; JDK_FILE="${JDK_FILE/+/_}"
JDK_URL="https://github.com/adoptium/temurin21-binaries/releases/download/${JDK_TAG}/OpenJDK21U-jdk_x64_windows_hotspot_${JDK_FILE}.zip"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="${APP_VERSION:-$(sed -n 's/^Version: *\([0-9][0-9.]*\).*/\1/p' "$ROOT/PROJEKTSTATUS.txt" | head -1)}"
VERSION="${VERSION:-0.3.0}"
JAR="$ROOT/build/CodeAtlas.jar"
CACHE="${CACHE_DIR:-$ROOT/build/mac-cache}"
OUT="$ROOT/dist/windows"
WIN="$ROOT/packaging/windows"
CC="${MINGW_CC:-x86_64-w64-mingw32-gcc}"
WINDRES="${MINGW_WINDRES:-x86_64-w64-mingw32-windres}"
for t in "$CC" "$WINDRES" makensis zip unzip; do
  command -v "$t" >/dev/null || { echo "Werkzeug fehlt: $t (apt-get install mingw-w64 nsis zip unzip)" >&2; exit 1; }
done
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

[ -f "$JAR" ] || { echo "build/CodeAtlas.jar fehlt. Zuerst: java Build.java" >&2; exit 1; }
mkdir -p "$CACHE" "$OUT"

ARCHIVE="$CACHE/jdk-windows-x64-$JDK_FILE.zip"
if [ ! -f "$ARCHIVE" ]; then
  echo "Lade $JDK_URL"
  curl -fSL --retry 3 -o "$ARCHIVE.part" "$JDK_URL"
  curl -fSL --retry 3 -o "$ARCHIVE.sha256" "$JDK_URL.sha256.txt"
  expected="$(cut -d' ' -f1 "$ARCHIVE.sha256")"
  actual="$(sha256sum "$ARCHIVE.part" | cut -d' ' -f1)"
  [ "$expected" = "$actual" ] || { echo "Prüfsumme stimmt nicht: $actual" >&2; rm -f "$ARCHIVE.part"; exit 1; }
  mv "$ARCHIVE.part" "$ARCHIVE"
fi

mkdir -p "$WORK/jdk"
unzip -q "$ARCHIVE" -d "$WORK/jdk"
JDK_DIR="$(echo "$WORK"/jdk/*/)"
[ -f "$JDK_DIR/bin/javaw.exe" ] || { echo "Kein bin/javaw.exe im JDK-Archiv" >&2; exit 1; }

APP="$WORK/CodeAtlas"
mkdir -p "$APP"
cp -R "$JDK_DIR" "$APP/runtime"
# Platz sparen (Lizenztexte in legal/ bleiben): nichts davon braucht CodeAtlas zur Laufzeit.
rm -rf "$APP/runtime/jmods" "$APP/runtime/lib/src.zip" "$APP/runtime/man"
cp "$JAR" "$APP/CodeAtlas.jar"

# Nativer Starter CodeAtlas.exe (GUI-Subsystem, kein Konsolenfenster), mit Icon, Versionsinfo und Manifest.
IFS=. read -r V1 V2 V3 _ <<< "$VERSION.0.0.0"
sed -e "s/@COMMA@/${V1:-0},${V2:-0},${V3:-0},0/" -e "s/@DOT@/${V1:-0}.${V2:-0}.${V3:-0}.0/" "$WIN/launcher.rc.in" > "$WORK/launcher.rc"
cp "$WIN/launcher.manifest" "$ROOT/packaging/CodeAtlas.ico" "$WORK/"
( cd "$WORK" && "$WINDRES" -O coff -i launcher.rc -o launcher.res.o )
"$CC" -Os -municode -mwindows -s -static -o "$APP/CodeAtlas.exe" "$WIN/launcher.c" "$WORK/launcher.res.o" -lshell32 -luser32

# Optional signieren (osslsigncode), nur wenn SIGN_PFX (Pfad zur .pfx) und SIGN_PASSWORD gesetzt sind.
sign() {
  [ -n "${SIGN_PFX:-}" ] || return 0
  command -v osslsigncode >/dev/null || { echo "osslsigncode fehlt (apt-get install osslsigncode)" >&2; exit 1; }
  osslsigncode sign -pkcs12 "$SIGN_PFX" -pass "${SIGN_PASSWORD:-}" -n CodeAtlas \
    -t http://timestamp.digicert.com -h sha256 -in "$1" -out "$1.signed"
  mv "$1.signed" "$1"
  echo "Signiert: $1"
}
sign "$APP/CodeAtlas.exe"

# CRLF-Zeilenenden, reines ASCII (Umlaute in .cmd-Dateien machen auf manchen Windows-Einstellungen Probleme).
{
  printf '@echo off\r\n'
  printf 'rem Notfall-Starter, falls CodeAtlas.exe nicht laeuft. Normalerweise CodeAtlas.exe doppelklicken.\r\n'
  printf 'cd /d "%%~dp0"\r\n'
  printf 'if not exist "runtime\\bin\\javaw.exe" (\r\n'
  printf '  echo FEHLER: Der Ordner "runtime" fehlt. Bitte die ZIP-Datei vollstaendig entpacken, nicht aus der ZIP heraus starten.\r\n'
  printf '  pause\r\n'
  printf '  exit /b 1\r\n'
  printf ')\r\n'
  printf 'start "" "runtime\\bin\\javaw.exe" -Dfile.encoding=UTF-8 -jar "CodeAtlas.jar"\r\n'
} > "$APP/CodeAtlas.cmd"

{
  printf 'CodeAtlas fuer Windows 10/11 (64 Bit)\r\n'
  printf '=====================================\r\n\r\n'
  printf '1. ZIP-Datei mit Rechtsklick -> "Alle extrahieren ..." vollstaendig entpacken (nicht aus der ZIP heraus starten).\r\n'
  printf '2. Im entpackten Ordner CodeAtlas.exe doppelklicken.\r\n'
  printf '3. Beim ersten Start warnt Windows SmartScreen ("Der Computer wurde durch Windows geschuetzt"):\r\n'
  printf '   auf "Weitere Informationen" klicken, dann "Trotzdem ausfuehren". Die App ist nicht signiert.\r\n'
  printf '4. Falls CodeAtlas.exe nicht startet: CodeAtlas.cmd versuchen.\r\n\r\n'
  printf 'Java muss NICHT installiert sein, CodeAtlas bringt sein eigenes Java 21 mit (Ordner "runtime").\r\n'
} > "$APP/LIES-MICH.txt"

ZIP="$OUT/CodeAtlas-$VERSION-windows.zip"
SETUP="$OUT/CodeAtlas-Setup-$VERSION.exe"
rm -f "$ZIP" "$SETUP" "$OUT/CodeAtlas-windows-x64.zip"
( cd "$WORK" && zip -qr "$ZIP" CodeAtlas )
echo "Fertig: $ZIP ($(du -h "$ZIP" | cut -f1))"

makensis -V2 -INPUTCHARSET UTF8 -DVERSION="$VERSION" -DSRCDIR="$APP" -DICON="$ROOT/packaging/CodeAtlas.ico" -DOUTFILE="$SETUP" "$WIN/installer.nsi"
echo "Fertig: $SETUP ($(du -h "$SETUP" | cut -f1))"
sign "$SETUP"
