#!/bin/sh
# Startet CodeAtlas. Prüft vorher, ob ein vollständiges JDK 21 (oder neuer) gefunden wird.
cd -- "$(dirname -- "$0")" || exit 1
app=CodeAtlas.jar
[ -f "$app" ] || app=build/CodeAtlas.jar
if [ ! -f "$app" ]; then
    printf '%s\n' 'FEHLER: CodeAtlas.jar fehlt.' \
        'Bitte zuerst "java Build.java" ausführen oder das fertige ZIP-Paket verwenden.'
    exit 1
fi

java_cmd=""
if [ "$(uname -s)" = Darwin ]; then
    jdk=$(/usr/libexec/java_home -v 21+ 2>/dev/null) && [ -x "$jdk/bin/java" ] && java_cmd="$jdk/bin/java"
fi
if [ -z "$java_cmd" ] && [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    java_cmd="$JAVA_HOME/bin/java"
fi
if [ -z "$java_cmd" ] && command -v java >/dev/null 2>&1; then
    java_cmd=java
fi
if [ -z "$java_cmd" ]; then
    printf '%s\n' 'FEHLER: Es wurde kein Java gefunden.' \
        'CodeAtlas braucht ein vollständiges JDK 21 oder neuer (nicht nur eine JRE).' \
        'Download z. B. von https://adoptium.net (Temurin 21, macOS: .pkg).' \
        'Danach dieses Programm erneut starten.'
    exit 1
fi

# Version lesen (erste Zahl nach "version"), JAVA_TOOL_OPTIONS-Hinweise werden ignoriert.
version=$("$java_cmd" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -n 1)
case "$version" in ''|*[!0-9]*) version=0 ;; esac
if [ "$version" -lt 21 ]; then
    printf '%s\n' "FEHLER: Gefunden wurde Java $version ($java_cmd)." \
        'CodeAtlas braucht JDK 21 oder neuer.' \
        'Bitte ein aktuelles JDK installieren (z. B. Temurin 21 von https://adoptium.net).'
    exit 1
fi

modules=$("$java_cmd" --list-modules 2>/dev/null)
for needed in jdk.compiler jdk.jdi; do
    case "$modules" in
        *"$needed"*) ;;
        *)
            printf '%s\n' "FEHLER: Dieses Java ist unvollständig (Modul $needed fehlt): $java_cmd" \
                'Vermutlich ist nur eine JRE installiert. CodeAtlas braucht ein vollständiges JDK 21.' \
                'Bitte das JDK installieren (z. B. Temurin 21 von https://adoptium.net).'
            exit 1
            ;;
    esac
done

exec "$java_cmd" -jar "$app"
