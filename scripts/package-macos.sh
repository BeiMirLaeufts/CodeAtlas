#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
dest=${1:-build/macos}
jdk=${JAVA_HOME:-$(/usr/libexec/java_home)}
if [ -e "$dest/CodeAtlas.app" ]; then
    echo "CodeAtlas.app existiert bereits. Bitte einen anderen Zielordner angeben." >&2
    exit 1
fi
"$jdk/bin/java" Build.java --check
mkdir -p "$dest"
stage=$(mktemp -d build/package.XXXXXX)
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/input" "$stage/checks"
cp build/CodeAtlas.jar "$stage/input/"
"$jdk/bin/jpackage" --type app-image --name CodeAtlas --dest "$stage" \
    --input "$stage/input" --main-jar CodeAtlas.jar --runtime-image "$jdk" \
    --mac-package-identifier de.codeatlas.desktop

# Test the shipped compiler, debugger and child JVM from a path containing spaces.
mkdir "$stage/Mac Test"
app="$stage/Mac Test/CodeAtlas.app"
mv "$stage/CodeAtlas.app" "$app"
runtime="$app/Contents/runtime/Contents/Home"
jar="$app/Contents/app/CodeAtlas.jar"
"$jdk/bin/javac" -encoding UTF-8 -cp "$jar" -d "$stage/checks" checks/WorkbenchCheck.java
"$runtime/bin/java" -Djava.awt.headless=true -cp "$jar:$stage/checks" codeatlas.ui.WorkbenchCheck
mv "$app" "$dest/"
echo "Startbereit: $dest/CodeAtlas.app"
