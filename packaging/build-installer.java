import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.spi.ToolProvider;

/**
 * Baut ein eigenständiges CodeAtlas-Paket mit gebündeltem Java-Laufzeitabbild (jpackage + jlink).
 *
 * Aufruf (im Projektordner, mit vollständigem JDK 21):
 *   java packaging/build-installer.java [--type app-image|dmg|pkg|msi|exe] [--version 0.1.0] [--selftest]
 *
 * Standard: app-image (läuft auf jedem System ohne Zusatzwerkzeuge).
 * dmg/pkg benötigen macOS, msi/exe benötigen Windows mit WiX Toolset 3.x (siehe docs/ENTWICKLUNG.md).
 * Ergebnis: dist/
 *
 * Das Laufzeitabbild enthält zwingend jdk.compiler (Quelltext übersetzen), jdk.jdi und jdk.jdwp.agent
 * (Aufzeichnung per Debug-Schnittstelle) sowie java.desktop (Swing).
 */
public class BuildInstaller {
    // jdk.localedata: deutsche Zahlen-/Datumsformate (String.format(Locale.GERMAN, ...)) wie im vollen JDK.
    // java.xml, java.sql: von Schülerprogrammen oft genutzt. Nicht enthalten: java.net.http (+~1 MB, im Unterricht selten).
    static final String MODULES = "java.base,java.desktop,java.logging,java.management,jdk.compiler,java.xml,java.sql,jdk.localedata,jdk.jdi,jdk.jdwp.agent,jdk.unsupported";

    public static void main(String[] args) throws Exception {
        String type = "app-image";
        String version = "0.1.0";
        boolean selftest = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--type" -> type = args[++i];
                case "--version" -> version = args[++i];
                case "--selftest" -> selftest = true;
                default -> throw new IllegalArgumentException(
                        "Aufruf: java packaging/build-installer.java [--type app-image|dmg|pkg|msi|exe] [--version X.Y.Z] [--selftest]");
            }
        }
        if (!Files.exists(Path.of("Build.java"))) {
            throw new IllegalStateException("Bitte im Projektordner (mit Build.java) ausführen.");
        }
        // 1. JAR bauen
        run(javaExe(), "Build.java");
        Path input = Path.of("build", "package-input");
        deleteTree(input);
        Files.createDirectories(input);
        Files.copy(Path.of("build", "CodeAtlas.jar"), input.resolve("CodeAtlas.jar"));

        // 2. Paket bauen
        Path dist = Path.of("dist");
        deleteTree(dist);
        Files.createDirectories(dist);
        String os = System.getProperty("os.name").toLowerCase();
        // Eigenes Runtime-Image per jlink: enthält bin/java, das die Aufzeichnung (JDI) für das Zielprogramm startet.
        Path runtime = Path.of("build", "runtime");
        deleteTree(runtime);
        tool("jlink", List.of("--add-modules", MODULES, "--output", runtime.toString(),
                "--strip-debug", "--no-man-pages", "--no-header-files", "--compress", "zip-6"));
        var jp = new ArrayList<String>(List.of(
                "--type", type, "--name", "CodeAtlas", "--app-version", version,
                "--vendor", "CodeAtlas", "--description", "Java-Lernwerkzeug: Programme Schritt für Schritt nachvollziehen",
                "--input", input.toString(), "--main-jar", "CodeAtlas.jar", "--main-class", "codeatlas.ui.Main",
                "--runtime-image", runtime.toString(), "--dest", dist.toString()));
        // Der Quelltext wird zur Laufzeit in Temp-Ordnern übersetzt und ausgeführt; kein Zugriff auf die Installation nötig.
        if (os.contains("win")) {
            jp.addAll(List.of("--win-menu", "--win-shortcut", "--win-dir-chooser", "--win-per-user-install"));
        }
        if (os.contains("mac")) {
            // macOS verlangt eine Hauptversion > 0; 0.x.y wird als 1.x.y verpackt.
            if (version.startsWith("0.")) jp.set(jp.indexOf("--app-version") + 1, "1." + version.substring(2));
            jp.addAll(List.of("--mac-package-name", "CodeAtlas"));
        }
        tool("jpackage", jp);
        System.out.println("Paket erstellt in dist/");

        // 3. Selbsttest: Das gebündelte Runtime-Image muss die nötigen Module enthalten
        if (selftest) {
            Path appImage = findRuntimeRoot(dist);
            System.out.println("Runtime-Image: " + appImage);
            Path javaBin = appImage.resolve("bin").resolve(os.contains("win") ? "java.exe" : "java");
            if (!Files.exists(javaBin)) throw new IllegalStateException("Gebündeltes java fehlt: " + javaBin);
            String modules = capture(javaBin.toString(), "--list-modules");
            for (String needed : List.of("jdk.compiler", "jdk.jdi", "jdk.jdwp.agent", "java.desktop")) {
                if (!modules.contains(needed)) throw new IllegalStateException("Modul fehlt im Runtime-Image: " + needed);
            }
            System.out.println("Selbsttest: Module vorhanden (jdk.compiler, jdk.jdi, jdk.jdwp.agent, java.desktop).");
        }
    }

    /** Das Runtime-Image liegt je nach System an anderer Stelle im app-image. */
    static Path findRuntimeRoot(Path dist) throws Exception {
        try (var paths = Files.walk(dist, 6)) {
            return paths.filter(p -> p.getFileName().toString().equals("release")
                            && Files.exists(p.resolveSibling("bin")))
                    .map(Path::getParent).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Runtime-Image in dist/ nicht gefunden (nur bei app-image prüfbar)."));
        }
    }

    static String javaExe() {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        return Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString();
    }

    static void run(String... command) throws Exception {
        int exit = new ProcessBuilder(command).inheritIO().start().waitFor();
        if (exit != 0) throw new IllegalStateException("Befehl fehlgeschlagen (" + exit + "): " + String.join(" ", command));
    }

    static String capture(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        return out;
    }

    static void tool(String name, List<String> options) {
        ToolProvider provider = ToolProvider.findFirst(name).orElseThrow(
                () -> new IllegalStateException("Das Werkzeug " + name + " fehlt. Bitte das vollständige JDK 21 nutzen."));
        int exit = provider.run(System.out, System.err, options.toArray(String[]::new));
        if (exit != 0) throw new IllegalStateException(name + " beendet mit Code " + exit);
    }

    static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
