package codeatlas.school;

import java.io.FilePermission;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.ReflectPermission;
import java.net.NetPermission;
import java.net.SocketPermission;
import java.nio.file.LinkPermission;
import java.nio.file.Path;
import java.security.Permission;
import java.security.SecurityPermission;
import java.util.ArrayList;
import java.util.List;
import java.util.PropertyPermission;

/**
 * Startet ein Schülerprogramm in einem eigenen Prozess mit einem Java-SecurityManager.
 * Der SecurityManager ist seit JDK 17 als "deprecated for removal" markiert, funktioniert in JDK 21 aber noch
 * (Start mit -Djava.security.manager=allow). Er schützt vor Versehen und naiven Versuchen, nicht vor gezielten
 * Angriffen. Ausführliche Grenzen: siehe PROJEKTSTATUS.txt, Abschnitt Schulmodus.
 *
 * Reihenfolge: Erst wird der Wächter installiert, dann erst die Schülerklasse initialisiert (static-Blöcke!).
 * Ab JDK 24 lässt sich der SecurityManager gar nicht mehr aktivieren; dann läuft das Programm ohne Schutz und
 * meldet {@link #NO_SANDBOX_MARKER}.
 *
 * Aufruf: java -Dcodeatlas.work=ARBEITSORDNER -Dcodeatlas.classes=KLASSENORDNER ... SandboxLauncher HAUPTKLASSE
 */
public final class SandboxLauncher {
    /** Marker auf stderr, falls der SecurityManager (z. B. in neueren JDKs) nicht verfügbar ist. */
    public static final String NO_SANDBOX_MARKER = "CODEATLAS-OHNE-SANDBOX";

    private SandboxLauncher() {}

    @SuppressWarnings("removal")
    public static void main(String[] args) throws Throwable {
        // Reihenfolge ist sicherheitsrelevant: Erst den Wächter installieren, dann die Schülerklasse initialisieren.
        // Sonst liefen static-Initialisierer (und alles, was sie starten) noch ohne SecurityManager.
        try {
            System.setSecurityManager(new Guard());
        } catch (Throwable unavailable) {
            System.err.println(NO_SANDBOX_MARKER);
        }
        Class<?> target = Class.forName(args[0], false, ClassLoader.getSystemClassLoader());
        Method main = target.getMethod("main", String[].class);
        Class.forName(args[0], true, ClassLoader.getSystemClassLoader());
        try {
            main.invoke(null, (Object) new String[0]);
        } catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    @SuppressWarnings({"removal", "deprecation"})
    private static final class Guard extends SecurityManager {
        private final List<Path> readable = new ArrayList<>();
        private final List<Path> writable = new ArrayList<>();
        private final Path work;
        private final StackWalker walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        private final ClassLoader appLoader = ClassLoader.getSystemClassLoader();

        Guard() throws Exception {
            work = Path.of(System.getProperty("codeatlas.work")).toAbsolutePath().normalize();
            add(writable, work);
            add(readable, work);
            add(readable, Path.of(System.getProperty("codeatlas.classes")));
            add(readable, Path.of(System.getProperty("java.home")));
            for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
                if (!entry.isEmpty()) add(readable, Path.of(entry));
            }
            for (String device : new String[]{"/dev/urandom", "/dev/random", "/dev/null"}) readable.add(Path.of(device));
        }

        private static void add(List<Path> list, Path path) throws Exception {
            list.add(path.toAbsolutePath().normalize());
            try {
                list.add(path.toRealPath());
            } catch (java.io.IOException ignored) {
                // Pfad existiert (noch) nicht: nur die normalisierte Form zählt.
            }
        }

        private static void deny(String what) {
            throw new SecurityException("CodeAtlas-Schutz: " + what + " ist in Aufgaben nicht erlaubt.");
        }

        private static boolean under(List<Path> roots, Path path) {
            for (Path root : roots) if (path.startsWith(root)) return true;
            return false;
        }

        /**
         * Ruft Schülercode die Reflection-Funktion direkt auf? Gemeint ist der erste Aufrufer außerhalb von
         * java.lang.reflect und des SecurityManagers. Das JDK selbst nutzt setAccessible intern (z. B. beim Laden
         * von Zahlenformaten für String.format); diese Aufrufe haben ein JDK-Frame als ersten Aufrufer.
         */
        private boolean calledDirectlyByStudent() {
            return walker.walk(frames -> frames.filter(frame -> {
                String type = frame.getClassName();
                return !(type.startsWith("java.lang.reflect.") || type.equals("java.lang.SecurityManager")
                        || type.startsWith("codeatlas.school.SandboxLauncher"));
            }).findFirst().map(frame -> {
                Class<?> type = frame.getDeclaringClass();
                return type.getClassLoader() == appLoader && !type.getName().startsWith("codeatlas.school.");
            }).orElse(false));
        }

        /** Liegt irgendwo auf dem Stapel Schülercode? (Anders als {@link #calledDirectlyByStudent()}: ganzer Stapel.) */
        private boolean studentOnStack() {
            return walker.walk(frames -> frames.anyMatch(frame -> {
                Class<?> type = frame.getDeclaringClass();
                return type.getClassLoader() == appLoader && !type.getName().startsWith("codeatlas.school.");
            }));
        }

        /** System.getProperties() und System.setProperties() prüfen dieselbe Berechtigung "*"; nur Letzteres sperren. */
        private boolean inSetProperties() {
            return walker.walk(frames -> frames.anyMatch(frame -> frame.getClassName().equals("java.lang.System")
                    && frame.getMethodName().equals("setProperties")));
        }

        @Override
        public void checkPermission(Permission permission) {
            String name = permission.getName();
            if (permission instanceof PropertyPermission) {
                // Lesen ist erlaubt; Schreiben nur für Sprach-Einstellungen (Locale.setDefault), sonst könnte
                // Schülercode z. B. java.io.tmpdir oder user.dir verbiegen.
                if (permission.getActions().contains("write") && !name.startsWith("user.language")
                        && !name.startsWith("user.country") && !name.startsWith("user.region")
                        && !name.startsWith("user.script") && !name.startsWith("user.variant")
                        && !name.startsWith("user.extensions") && studentOnStack()
                        && (!name.equals("*") || inSetProperties())) {
                    deny("Das Ändern von System-Eigenschaften (" + name + ")");
                }
            } else if (permission instanceof FilePermission file) {
                checkFile(file);
            } else if (permission instanceof SocketPermission) {
                deny("Netzwerkzugriff");
            } else if (permission instanceof NetPermission || permission instanceof SecurityPermission
                    || permission instanceof LinkPermission || permission instanceof java.awt.AWTPermission
                    || permission instanceof java.lang.management.ManagementPermission) {
                deny("Diese Systemfunktion (" + name + ")");
            } else if (permission instanceof ReflectPermission) {
                if (name.equals("suppressAccessChecks") && calledDirectlyByStudent()) deny("setAccessible (Reflection)");
            } else if (permission instanceof RuntimePermission) {
                if (name.equals("setSecurityManager") || name.equals("createSecurityManager")) {
                    deny("Das Ändern des Sicherheitsmechanismus");
                } else if (name.startsWith("loadLibrary")) {
                    deny("Native Bibliotheken");
                } else if (name.startsWith("getenv")) {
                    deny("Zugriff auf Umgebungsvariablen");
                }
                // accessClassInPackage.* wird bewusst nicht geprüft: Das JDK lädt damit selbst interne Klassen
                // (z. B. Zahlenformate für String.format), auch wenn Schülercode darunter auf dem Stapel liegt.
            }
        }

        @Override
        public void checkPermission(Permission permission, Object context) {
            checkPermission(permission);
        }

        private void checkFile(FilePermission file) {
            String actions = file.getActions();
            String name = file.getName();
            if (name.equals("<<ALL FILES>>")) deny("Zugriff auf beliebige Dateien");
            if (actions.contains("execute")) deny("Das Starten anderer Programme");
            Path path = Path.of(name);
            path = (path.isAbsolute() ? path : work.resolve(path)).normalize();
            boolean changes = actions.contains("write") || actions.contains("delete");
            if (changes ? !under(writable, path) : !under(readable, path)) {
                deny((changes ? "Schreiben" : "Lesen") + " außerhalb des Arbeitsordners (" + name + ")");
            }
        }
    }
}
