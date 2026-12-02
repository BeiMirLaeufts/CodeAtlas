#!/bin/sh
set -eu
cd -- "$(dirname -- "$0")"
app=CodeAtlas.jar
[ -f "$app" ] || app=build/CodeAtlas.jar
if [ ! -f "$app" ]; then
    printf '%s\n' 'CodeAtlas.jar fehlt. Erst java Build.java ausführen.'
    exit 1
fi
if [ "$(uname -s)" = Darwin ] && jdk=$(/usr/libexec/java_home -v 21 2>/dev/null); then
    exec "$jdk/bin/java" -jar "$app"
fi
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    exec "$JAVA_HOME/bin/java" -jar "$app"
fi
exec java -jar "$app"
