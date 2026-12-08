#!/usr/bin/env bash
# Baut CodeAtlas für Windows 10/11 (x64) als ZIP mit mitgeliefertem Temurin-JDK 21, auf jedem System (auch Linux).
#
#   java Build.java                    # erzeugt build/CodeAtlas.jar
#   packaging/build-windows-zip.sh     # erzeugt dist/windows/CodeAtlas-windows-x64.zip
#
# Start auf dem Windows-Rechner: ZIP entpacken, Doppelklick auf CodeAtlas.cmd (kein Java nötig).
# Das Paket ist nicht signiert; Windows SmartScreen fragt beim ersten Start nach
# („Weitere Informationen“ -> „Trotzdem ausführen“).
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

# CRLF-Zeilenenden, reines ASCII (Umlaute in .cmd-Dateien machen auf manchen Windows-Einstellungen Probleme).
{
  printf '@echo off\r\n'
  printf 'rem Startet CodeAtlas mit dem mitgelieferten Java (keine Installation noetig).\r\n'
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
  printf 'Starten\r\n'
  printf '  1. ZIP-Datei mit Rechtsklick -> "Alle extrahieren ..." vollstaendig entpacken (nicht aus der ZIP heraus starten).\r\n'
  printf '  2. Im entpackten Ordner doppelklicken: CodeAtlas.cmd\r\n'
  printf '  3. Beim ersten Start warnt Windows SmartScreen ("Der Computer wurde durch Windows geschuetzt"):\r\n'
  printf '     auf "Weitere Informationen" klicken, dann "Trotzdem ausfuehren". Die App ist nicht signiert.\r\n'
  printf '  4. Ein kurzes schwarzes Fenster kann kurz aufblitzen, danach oeffnet sich CodeAtlas.\r\n\r\n'
  printf 'Java muss NICHT installiert sein, CodeAtlas bringt sein eigenes Java 21 mit (Ordner "runtime").\r\n'
  printf 'Tipp: Fuer den Desktop eine Verknuepfung auf CodeAtlas.cmd anlegen (Rechtsklick -> Senden an -> Desktop).\r\n'
} > "$APP/LIES-MICH.txt"

rm -f "$OUT/CodeAtlas-windows-x64.zip"
( cd "$WORK" && zip -qr "$OUT/CodeAtlas-windows-x64.zip" CodeAtlas )
echo "Fertig: $OUT/CodeAtlas-windows-x64.zip ($(du -h "$OUT/CodeAtlas-windows-x64.zip" | cut -f1))"
