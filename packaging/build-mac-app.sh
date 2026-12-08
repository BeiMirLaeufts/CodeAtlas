#!/usr/bin/env bash
# Baut CodeAtlas.app für macOS (Apple Silicon oder Intel) auf einem beliebigen Rechner, auch unter Linux.
#
# Die App enthält ein vollständiges Temurin-JDK 21 (unverändert, also mit der Signatur des Herstellers),
# deshalb braucht der Mac kein installiertes Java. Aufruf:
#
#   java Build.java                          # erzeugt build/CodeAtlas.jar
#   packaging/build-mac-app.sh aarch64       # Apple Silicon (M1 und neuer)
#   packaging/build-mac-app.sh x64           # Intel-Mac
#
# Ergebnis: dist/mac/CodeAtlas-mac-<arch>.zip
#
# Hinweis: Dieses Skript signiert nicht. Signierung und Notarisierung übernimmt .github/workflows/release-mac.yml
# (siehe docs/MAC-APP.md). Mit KEEP_APP_DIR=<Ordner> bleibt zusätzlich die fertige CodeAtlas.app dort liegen.
set -euo pipefail

ARCH="${1:-aarch64}"
case "$ARCH" in aarch64|x64) ;; *) echo "Aufruf: $0 aarch64|x64" >&2; exit 2;; esac

JDK_TAG="${JDK_TAG:-jdk-21.0.9+10}"
JDK_FILE="${JDK_TAG#jdk-}"; JDK_FILE="${JDK_FILE/+/_}"
JDK_URL="https://github.com/adoptium/temurin21-binaries/releases/download/${JDK_TAG}/OpenJDK21U-jdk_${ARCH}_mac_hotspot_${JDK_FILE}.tar.gz"
VERSION="${APP_VERSION:-$(sed -n 's/^Version: *\([0-9][0-9.]*\).*/\1/p' "$(dirname "$0")/../PROJEKTSTATUS.txt" | head -1)}"
VERSION="${VERSION:-0.3.0}"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAR="$ROOT/build/CodeAtlas.jar"
CACHE="${CACHE_DIR:-$ROOT/build/mac-cache}"
OUT="$ROOT/dist/mac"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

[ -f "$JAR" ] || { echo "build/CodeAtlas.jar fehlt. Zuerst: java Build.java" >&2; exit 1; }
mkdir -p "$CACHE" "$OUT"

TARBALL="$CACHE/jdk-$ARCH-$JDK_FILE.tar.gz"
if [ ! -f "$TARBALL" ]; then
  echo "Lade $JDK_URL"
  curl -fSL --retry 3 -o "$TARBALL.part" "$JDK_URL"
  curl -fSL --retry 3 -o "$TARBALL.sha256" "$JDK_URL.sha256.txt"
  expected="$(cut -d' ' -f1 "$TARBALL.sha256")"
  actual="$(sha256sum "$TARBALL.part" | cut -d' ' -f1)"
  [ "$expected" = "$actual" ] || { echo "Prüfsumme stimmt nicht: $actual" >&2; rm -f "$TARBALL.part"; exit 1; }
  mv "$TARBALL.part" "$TARBALL"
fi

mkdir -p "$WORK/jdk"
tar -xzf "$TARBALL" -C "$WORK/jdk"
HOME_DIR="$(echo "$WORK"/jdk/*/Contents/Home)"
[ -x "$HOME_DIR/bin/java" ] || { echo "Kein bin/java im JDK-Archiv" >&2; exit 1; }

APP="$WORK/CodeAtlas.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp -R "$HOME_DIR" "$APP/Contents/runtime"
# Platz sparen: nichts davon braucht CodeAtlas zur Laufzeit (Lizenztexte in legal/ und NOTICE bleiben).
rm -rf "$APP/Contents/runtime/jmods" "$APP/Contents/runtime/man" "$APP/Contents/runtime/lib/src.zip"
cp "$JAR" "$APP/Contents/Resources/CodeAtlas.jar"
[ -f "$ROOT/packaging/CodeAtlas.icns" ] && cp "$ROOT/packaging/CodeAtlas.icns" "$APP/Contents/Resources/CodeAtlas.icns"

cat > "$APP/Contents/MacOS/CodeAtlas" <<'LAUNCHER'
#!/bin/bash
# Startet CodeAtlas mit dem mitgelieferten Java.
CONTENTS="$(cd "$(dirname "$0")/.." && pwd)"
exec "$CONTENTS/runtime/bin/java" \
  -Xdock:name=CodeAtlas \
  "-Xdock:icon=$CONTENTS/Resources/CodeAtlas.icns" \
  -Dapple.awt.application.name=CodeAtlas \
  -Dapple.laf.useScreenMenuBar=true \
  -Dfile.encoding=UTF-8 \
  -jar "$CONTENTS/Resources/CodeAtlas.jar" "$@"
LAUNCHER
chmod 755 "$APP/Contents/MacOS/CodeAtlas"

cat > "$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>CodeAtlas</string>
  <key>CFBundleDisplayName</key><string>CodeAtlas</string>
  <key>CFBundleIdentifier</key><string>de.codeatlas.app</string>
  <key>CFBundleExecutable</key><string>CodeAtlas</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleIconFile</key><string>CodeAtlas</string>
  <key>CFBundleShortVersionString</key><string>${VERSION}</string>
  <key>CFBundleVersion</key><string>${VERSION}</string>
  <key>LSMinimumSystemVersion</key><string>11.0</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>LSApplicationCategoryType</key><string>public.app-category.education</string>
  <key>NSHumanReadableCopyright</key><string>CodeAtlas, Lernwerkzeug für Java</string>
</dict>
</plist>
PLIST

cat > "$WORK/LIES-MICH.txt" <<'TXT'
CodeAtlas für macOS
===================

Starten
  1. CodeAtlas.app in den Ordner „Programme“ ziehen (oder liegen lassen, wo sie ist).
  2. Beim ERSTEN Start: Rechtsklick auf CodeAtlas.app -> „Öffnen“ -> im Dialog nochmals „Öffnen“.
     (macOS warnt, weil die App nicht von Apple notarisiert ist. Das ist bei Programmen ohne
      Apple-Entwicklerkonto normal. Danach startet sie ganz normal per Doppelklick.)

Alternativ: Systemeinstellungen -> Datenschutz & Sicherheit -> ganz unten bei CodeAtlas „Trotzdem öffnen“.
Ausführlich: docs/MAC-APP.md

Java muss NICHT installiert sein, die App bringt ihr eigenes Java 21 mit.

Welche Version brauche ich?
  CodeAtlas-mac-aarch64.zip  -> Macs mit Apple-Chip (M1, M2, M3, M4 …)
  CodeAtlas-mac-x64.zip      -> ältere Macs mit Intel-Prozessor
  Prüfen: Apfel-Menü -> „Über diesen Mac“ -> „Chip“ bzw. „Prozessor“.
TXT

if [ -n "${KEEP_APP_DIR:-}" ]; then
  rm -rf "$KEEP_APP_DIR/CodeAtlas.app"; mkdir -p "$KEEP_APP_DIR"
  cp -R "$APP" "$KEEP_APP_DIR/CodeAtlas.app"
fi
rm -f "$OUT/CodeAtlas-mac-$ARCH.zip"
( cd "$WORK" && zip -qry "$OUT/CodeAtlas-mac-$ARCH.zip" CodeAtlas.app LIES-MICH.txt )
echo "Fertig: $OUT/CodeAtlas-mac-$ARCH.zip ($(du -h "$OUT/CodeAtlas-mac-$ARCH.zip" | cut -f1))"
