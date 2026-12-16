import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.spi.ToolProvider;

public class Build {
    public static void main(String[] args) throws Exception {
        boolean check = args.length == 1 && args[0].equals("--check");
        if (args.length > 0 && !check) throw new IllegalArgumentException("Aufruf: java Build.java [--check]");
        Path build = Files.createDirectories(Path.of("build"));
        Path scratch = Files.createTempDirectory(build, "codeatlas-");
        try {
            Path classes = Files.createDirectory(scratch.resolve("classes"));
            compile(Path.of("src"), classes, null);
            Path archive = scratch.resolve("CodeAtlas.jar");
            tool("jar", List.of("--create", "--file", archive.toString(), "--main-class", "codeatlas.ui.Main",
                    "-C", classes.toString(), "."));
            if (check) {
                Path tests = Files.createDirectory(scratch.resolve("checks"));
                compile(Path.of("checks"), tests, archive.toString());
                String classpath = archive + File.pathSeparator + tests;
                test(classpath, "TraceCheck");
                test(classpath, "codeatlas.ui.WorkbenchCheck");
                test(classpath, "SqlEngineCheck");
                test(classpath, "codeatlas.ui.SqlPanelCheck");
                test(classpath, "codeatlas.ui.StructuresCheck");
                test(classpath, "codeatlas.school.SchoolCheck");
                test(classpath, "codeatlas.ui.SchoolWorkbenchCheck");
                test(classpath, "codeatlas.school.online.OnlineSchoolCheck");
                test(classpath, "codeatlas.school.online.PrivacyCheck");
                test(classpath, "codeatlas.school.OnlineSchoolUiCheck");
                test(classpath, "ProjectCheck");
                test(classpath, "codeatlas.ui.EditorCheck");
                test(classpath, "codeatlas.ui.ProjectUiCheck");
                test(classpath, "GraphCheck");
                test(classpath, "TreeExamplesCheck");
                test(classpath, "AbiturClassesCheck");
                test(classpath, "codeatlas.ui.GraphUiCheck");
                test(classpath, "codeatlas.ui.TreeCheck");
                test(classpath, "TheoryCheck");
                test(classpath, "codeatlas.ui.TheoryUiCheck");
                test(classpath, "codeatlas.ui.UiFixCheck");
                test(classpath, "codeatlas.ui.PerfCheck");
                test(classpath, "codeatlas.ui.TourCheck");
                test(classpath, "codeatlas.ui.ExportPresentCheck");
            }
            Files.move(archive, build.resolve("CodeAtlas.jar"), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Erstellt: build/CodeAtlas.jar");
        } finally {
            try (var paths = Files.walk(scratch)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void compile(Path sources, Path output, String classpath) throws Exception {
        var flags = new ArrayList<String>();
        if (Runtime.version().feature() == 21) {
            flags.addAll(List.of("-source", "21", "-target", "21"));
        } else {
            flags.addAll(List.of("--release", "21"));
        }
        flags.addAll(List.of("-encoding", "UTF-8", "-d", output.toString()));
        if (classpath != null) {
            flags.add("-classpath");
            flags.add(classpath);
        }
        try (var paths = Files.walk(sources)) {
            paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted().map(Path::toString).forEach(flags::add);
        }
        tool("javac", flags);
    }

    private static void tool(String name, List<String> options) {
        ToolProvider provider = ToolProvider.findFirst(name).orElseThrow(
                () -> new IllegalStateException("Das Werkzeug " + name + " fehlt. Bitte das vollständige JDK 21 nutzen."));
        int exit = provider.run(System.out, System.err, options.toArray(String[]::new));
        if (exit != 0) throw new IllegalStateException(name + " beendet mit Code " + exit);
    }

    private static void test(String classpath, String main) throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        Path java = Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java");
        int exit = new ProcessBuilder(java.toString(), "-Djava.awt.headless=true", "-Dcodeatlas.tour=off", "-cp", classpath, main)
                .inheritIO().start().waitFor();
        if (exit != 0) throw new IllegalStateException("Abnahmetest fehlgeschlagen: " + main);
    }
}
