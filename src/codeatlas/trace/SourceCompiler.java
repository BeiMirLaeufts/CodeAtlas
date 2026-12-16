package codeatlas.trace;

import codeatlas.lesson.Abitur;
import codeatlas.lesson.Lesson;
import codeatlas.model.Problem;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

final class SourceCompiler {
    private static final Pattern FILE_NAME = Pattern.compile(
            "[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*\\.java");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

    /** abitur: die dazukompilierten NRW-Abiturklassen (siehe {@link Abitur}). */
    record Compilation(String entryClass, String classPath, String error, List<Problem> problems,
                       java.util.Set<String> abitur) {
        Compilation(String entryClass, String classPath, String error, List<Problem> problems) {
            this(entryClass, classPath, error, problems, java.util.Set.of());
        }

        Compilation(String entryClass, String classPath, String error) {
            this(entryClass, classPath, error, List.of());
        }
    }

    Compilation compile(String source, String fileName, Path temp) throws IOException, URISyntaxException {
        return compile(Map.of(fileName, source), fileName, temp);
    }

    /** Kompiliert alle Dateien des Projekts gemeinsam; Pfade sind relativ zum Projektordner. */
    Compilation compile(Map<String, String> sources, String mainFile, Path temp) throws IOException, URISyntaxException {
        for (String path : sources.keySet()) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            if (path.startsWith("/") || path.contains("..") || !FILE_NAME.matcher(name).matches()) {
                return failed("Bitte Java-Dateien mit gültigem Klassennamen verwenden (Problem: " + path + ").");
            }
        }
        if (!sources.containsKey(mainFile)) {
            return failed("Die Main-Datei " + mainFile + " gehört nicht zum Projekt.");
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return failed("Zum Kompilieren und Debuggen wird ein vollständiges JDK 21 benötigt.");
        }
        Path root = Files.createDirectory(temp.resolve("src"));
        var inputs = new ArrayList<Path>();
        for (var entry : sources.entrySet()) {
            Path target = root.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            inputs.add(Files.writeString(target, entry.getValue(), StandardCharsets.UTF_8));
        }
        // NRW-Abiturklassen liegen im Standardpaket und kommen nur bei Bedarf dazu (sonst verdeckt List java.util.List).
        var abitur = Abitur.needed(sources, Abitur.always());
        for (String name : abitur) {
            inputs.add(Files.writeString(root.resolve(name + ".java"), Abitur.source(name), StandardCharsets.UTF_8));
        }
        Path output = Files.createDirectory(temp.resolve("classes"));
        Path lessonApi = Path.of(Lesson.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.GERMAN, StandardCharsets.UTF_8)) {
            var task = compiler.getTask(null, files, diagnostics,
                    List.of("-g", "-proc:none", "-d", output.toString(), "-classpath", lessonApi.toString()),
                    null, files.getJavaFileObjectsFromPaths(inputs));
            if (!task.call()) {
                boolean multi = sources.size() > 1;
                var problems = new ArrayList<Problem>();
                var lines = new ArrayList<String>();
                for (var item : diagnostics.getDiagnostics()) {
                    if (item.getKind() != Diagnostic.Kind.ERROR) continue;
                    String file = relative(root, item.getSource());
                    int line = (int) Math.max(item.getLineNumber(), 0);
                    String message = item.getMessage(Locale.GERMAN);
                    String first = message.lines().findFirst().orElse(message);
                    // Folgezeilen wie "Symbol: Variable nam" und "Ort: Klasse Main" gehören in die Karte.
                    String detail = message.lines().skip(1).map(String::strip).filter(text -> !text.isEmpty())
                            .collect(java.util.stream.Collectors.joining(" · "));
                    problems.add(new Problem(Problem.Kind.COMPILE, file, line,
                            detail.isEmpty() ? first : first + " (" + detail + ")",
                            ErrorExplainer.compile(item.getCode(), message)));
                    lines.add((multi && !file.isEmpty() ? file + " · " : "")
                            + (line > 0 ? "Zeile " + line + " · " : "") + message);
                }
                return new Compilation("", "", String.join("\n\n", lines), problems);
            }
        }
        var matcher = PACKAGE.matcher(stripComments(sources.get(mainFile)));
        String prefix = matcher.find() ? matcher.group(1) + "." : "";
        String entry = prefix + mainFile.substring(mainFile.lastIndexOf('/') + 1, mainFile.length() - 5);
        if (!Files.exists(output.resolve(entry.replace('.', '/') + ".class"))) {
            String simple = entry.substring(entry.lastIndexOf('.') + 1);
            String text = stripComments(sources.get(mainFile)).isBlank()
                    ? "Der Quelltext ist leer bzw. enthält keine Klasse."
                    : "In " + mainFile + " fehlt die Klasse " + simple + ".";
            String hint = "Schreibe eine Klasse mit dem Namen der Datei, zum Beispiel public class " + simple
                    + " { public static void main(String[] args) { … } }.";
            return new Compilation("", "", text + " " + hint,
                    List.of(new Problem(Problem.Kind.COMPILE, mainFile, 0, text, hint)));
        }
        return new Compilation(entry, output + java.io.File.pathSeparator + lessonApi, "", List.of(), abitur);
    }

    private static Compilation failed(String message) {
        return new Compilation("", "", message,
                List.of(new Problem(Problem.Kind.COMPILE, "", 0, message, "")));
    }

    private static String relative(Path root, JavaFileObject object) {
        if (object == null) return "";
        try {
            return root.relativize(Path.of(object.toUri())).toString().replace('\\', '/');
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String stripComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }
}
