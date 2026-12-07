package codeatlas.school;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Führt die automatischen Tests einer Aufgabe gegen einen Schülercode aus.
 * Jeder Test läuft in einem frischen Java-Prozess ({@link SandboxLauncher}) mit leerem Arbeitsordner,
 * ohne Umgebungsvariablen, mit Speicher-, Zeit- und Ausgabelimit.
 */
public final class TestRunner {
    static final int MAX_OUTPUT_BYTES = 64 * 1024;
    private static final int MAX_STDERR_BYTES = 16 * 1024;
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

    /** Gesamtergebnis: entweder ein Kompilierfehler oder die Einzelergebnisse. */
    public record Outcome(String compileError, List<TestResult> results, boolean sandboxActive) {
        public boolean compiled() {
            return compileError.isEmpty();
        }

        public int passed() {
            return (int) results.stream().filter(TestResult::passed).count();
        }

        public int total() {
            return results.size();
        }

        public String summary() {
            return compiled() ? passed() + " von " + total() + " Tests bestanden" : "Kompilierfehler";
        }
    }

    private TestRunner() {}

    public static Outcome run(Task task, String source) {
        return run(task, task.fileName(), source);
    }

    /** Steuerung für Massenauswertungen: Abbruch von außen und optionales Überspringen nach einem Zeitlimit. */
    public record Options(java.util.function.BooleanSupplier cancelled, boolean skipAfterTimeout, boolean blindMode) {
        public static final Options NONE = new Options(() -> false, false, false);

        public Options(java.util.function.BooleanSupplier cancelled, boolean skipAfterTimeout) {
            this(cancelled, skipAfterTimeout, false);
        }

        /** Ohne erwartete Werte (Schülerfassung): Ausgaben werden nur gezeigt, nicht bewertet. */
        public static Options blind() {
            return new Options(() -> false, false, true);
        }
    }

    public static Outcome run(Task task, String fileName, String source) {
        return run(task, fileName, source, Options.NONE);
    }

    public static Outcome run(Task task, String fileName, String source, Options options) {
        Path temp = null;
        try {
            temp = Files.createTempDirectory("codeatlas-tests-");
            return runIn(temp, task, fileName, source, options);
        } catch (IOException | URISyntaxException exception) {
            return new Outcome("Die Tests konnten nicht vorbereitet werden: " + exception.getMessage(), List.of(), false);
        } finally {
            if (temp != null) deleteTree(temp);
        }
    }

    private static Outcome runIn(Path temp, Task task, String fileName, String source, Options options)
            throws IOException, URISyntaxException {
        if (!fileName.matches(Task.FILE_PATTERN)) {
            return new Outcome("Der Dateiname \"" + fileName + "\" ist kein gültiger Java-Klassenname.", List.of(), false);
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return new Outcome("Zum Testen wird ein vollständiges JDK 21 benötigt (kein Compiler gefunden).", List.of(), false);
        }
        String mismatch = classNameProblem(fileName, source);
        if (mismatch != null) return new Outcome(mismatch, List.of(), false);
        Path sources = Files.createDirectory(temp.resolve("src"));
        Path classes = Files.createDirectory(temp.resolve("classes"));
        String className = fileName.substring(0, fileName.length() - 5);
        Matcher matcher = PACKAGE.matcher(source);
        String prefix = matcher.find() ? matcher.group(1) + "." : "";
        Path studentFile = Files.writeString(sources.resolve(fileName), source, StandardCharsets.UTF_8);
        String error = compile(compiler, List.of(studentFile), classes, classes.toString());
        if (!error.isEmpty()) return new Outcome(error, List.of(), false);

        Path launcher = Path.of(SandboxLauncher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var results = new ArrayList<TestResult>();
        boolean sandbox = true;
        int index = 0;
        boolean skipRest = false;
        for (TestSpec test : task.tests()) {
            if (skipRest || options.cancelled().getAsBoolean()) {
                results.add(new TestResult(test.name(), TestResult.Status.NICHT_KOMPILIERT,
                        skipRest ? "Übersprungen, weil ein früherer Test das Zeitlimit überschritten hat."
                                : "Abgebrochen.", "", ""));
                index++;
                continue;
            }
            String mainClass = prefix + className;
            if (test.kind() == TestSpec.Kind.AUFRUF) {
                String harness = "CaTestCall" + index;
                String code = (prefix.isEmpty() ? "" : "package " + prefix.substring(0, prefix.length() - 1) + ";\n")
                        + "public class " + harness + " {\n"
                        + "    public static void main(String[] args) throws Throwable {\n"
                        + "        Object result = (" + test.input() + "\n);\n"
                        + "        String text = String.valueOf(result);\n"
                        + "        if (result != null && result.getClass().isArray()) {\n"
                        + "            text = java.util.Arrays.deepToString(new Object[]{result});\n"
                        + "            text = text.substring(1, text.length() - 1);\n"
                        + "        }\n"
                        + "        System.out.print(text);\n"
                        + "    }\n}\n";
                Path harnessFile = Files.writeString(sources.resolve(harness + ".java"), code, StandardCharsets.UTF_8);
                String harnessError = compile(compiler, List.of(harnessFile), classes, classes.toString());
                if (!harnessError.isEmpty()) {
                    results.add(new TestResult(test.name(), TestResult.Status.FEHLER,
                            "Der Aufruf \"" + test.input().strip() + "\" passt nicht zu deinem Code. "
                                    + "Prüfe Name, Parameter und Rückgabetyp der Methode.\n" + harnessError,
                            test.expected(), ""));
                    index++;
                    continue;
                }
                mainClass = prefix + harness;
            }
            Execution run = execute(temp, classes, launcher, mainClass, test);
            sandbox &= run.sandbox();
            results.add(judge(test, run, options.blindMode()));
            if (run.timedOut() && options.skipAfterTimeout()) skipRest = true;
            index++;
        }
        return new Outcome("", results, sandbox);
    }

    private static final Pattern PUBLIC_TYPE = Pattern.compile(
            "(?m)^\\s*public\\s+(?:(?:final|abstract|sealed|strictfp|non-sealed)\\s+)*(?:class|interface|enum|record)\\s+(\\w+)");

    /** Prüft vor dem Kompilieren, ob die öffentliche Klasse zum Dateinamen passt, und erklärt sonst den Fehler. */
    static String classNameProblem(String fileName, String source) {
        String expected = fileName.substring(0, fileName.length() - 5);
        Matcher matcher = PUBLIC_TYPE.matcher(stripComments(source));
        if (matcher.find() && !matcher.group(1).equals(expected)) {
            return "Die Aufgabe erwartet die Datei " + fileName + " mit der Klasse " + expected
                    + ", in deinem Code heißt die öffentliche Klasse aber " + matcher.group(1) + ".\n"
                    + "Benenne die Klasse in " + expected + " um (public class " + expected + "), "
                    + "damit die Tests sie finden. Eine öffentliche Klasse muss immer so heißen wie ihre Datei.";
        }
        return null;
    }

    private static String stripComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", "");
    }

    // ---- Kompilieren ----

    private static String compile(javax.tools.JavaCompiler compiler, List<Path> files, Path out, String classpath)
            throws IOException {
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, Locale.GERMAN, StandardCharsets.UTF_8)) {
            var task = compiler.getTask(null, manager, diagnostics,
                    List.of("-g", "-proc:none", "-d", out.toString(), "-classpath", classpath),
                    null, manager.getJavaFileObjectsFromPaths(files));
            if (task.call()) return "";
        }
        return String.join("\n\n", diagnostics.getDiagnostics().stream()
                .filter(item -> item.getKind() == Diagnostic.Kind.ERROR)
                .map(item -> (item.getLineNumber() > 0 ? "Zeile " + item.getLineNumber() + " · " : "")
                        + item.getMessage(Locale.GERMAN))
                .toList());
    }

    // ---- Prozess ----

    private record Execution(String stdout, String stderr, int exit, boolean timedOut, boolean truncated,
                             boolean sandbox) {}

    private static Execution execute(Path temp, Path classes, Path launcher, String mainClass, TestSpec test)
            throws IOException {
        Path work = Files.createTempDirectory(temp, "work");
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        Path javaBin = Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java");
        var command = new ArrayList<String>(List.of(javaBin.toString(),
                "-Xmx128m", "-Xss2m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:-UsePerfData",
                "-Djava.security.manager=allow", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
                "-Dstderr.encoding=UTF-8", "-Dstdin.encoding=UTF-8", "-Djava.awt.headless=true",
                "-Dcodeatlas.work=" + work, "-Dcodeatlas.classes=" + classes,
                "-cp", launcher + java.io.File.pathSeparator + classes,
                SandboxLauncher.class.getName(), mainClass));
        var builder = new ProcessBuilder(command).directory(work.toFile());
        // Keine Umgebungsvariablen des Lehrer- oder Schülerrechners (Tokens, Pfade) an den Schülercode weitergeben.
        builder.environment().clear();
        if (windows && System.getenv("SystemRoot") != null) builder.environment().put("SystemRoot", System.getenv("SystemRoot"));
        Process process = builder.start();
        var stdout = new Capture(process.getInputStream(), MAX_OUTPUT_BYTES, process);
        var stderr = new Capture(process.getErrorStream(), MAX_STDERR_BYTES, null);
        Thread outThread = Thread.ofVirtual().start(stdout);
        Thread errThread = Thread.ofVirtual().start(stderr);
        Thread inThread = Thread.ofVirtual().start(() -> {
            try (var in = process.getOutputStream()) {
                in.write(test.input().getBytes(StandardCharsets.UTF_8));
                if (test.kind() == TestSpec.Kind.AUSGABE && !test.input().endsWith("\n")) in.write('\n');
            } catch (IOException ignored) {
                // Das Programm liest die Eingabe nicht (zu Ende): kein Fehler.
            }
        });
        boolean timedOut = false;
        try {
            if (test.kind() == TestSpec.Kind.AUFRUF) inThread.join(); // nichts zu lesen, Strom schließt sofort
            timedOut = !process.waitFor(test.timeLimitMs(), TimeUnit.MILLISECONDS);
            // Erst die Ausgabe zu Ende lesen lassen: destroyForcibly() schließt die Ströme des Prozesses, und
            // ein noch nicht gelesener Rest ginge verloren (unter Last fehlte so die ganze Ausgabe).
            if (!timedOut) {
                outThread.join(2000);
                errThread.join(2000);
            }
        } catch (InterruptedException exception) {
            timedOut = true;
            Thread.currentThread().interrupt();
        } finally {
            kill(process);
        }
        try {
            outThread.join(2000);
            errThread.join(2000);
            inThread.join(500);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        String err = filterStderr(stderr.text());
        boolean sandbox = !err.contains(SandboxLauncher.NO_SANDBOX_MARKER);
        err = err.replace(SandboxLauncher.NO_SANDBOX_MARKER, "").strip();
        return new Execution(stdout.text(), err, timedOut ? -1 : process.exitValue(), timedOut, stdout.truncated(), sandbox);
    }

    private static void kill(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        try {
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static String filterStderr(String text) {
        var kept = new ArrayList<String>();
        for (String line : text.split("\\R")) {
            if (line.startsWith("WARNING:") || line.startsWith("Picked up ")) continue;
            kept.add(line);
        }
        return String.join("\n", kept).strip();
    }

    /** Liest einen Prozessstrom bis zu einem Limit; bei Überschreitung wird der Prozess beendet. */
    private static final class Capture implements Runnable {
        private final InputStream in;
        private final int limit;
        private final Process killOnOverflow;
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private volatile boolean truncated;

        Capture(InputStream in, int limit, Process killOnOverflow) {
            this.in = in;
            this.limit = limit;
            this.killOnOverflow = killOnOverflow;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[4096];
            try {
                int read;
                while ((read = in.read(chunk)) > 0) {
                    synchronized (data) {
                        int room = limit - data.size();
                        if (read > room) {
                            data.write(chunk, 0, Math.max(room, 0));
                            truncated = true;
                            if (killOnOverflow != null) killOnOverflow.destroyForcibly();
                            return;
                        }
                        data.write(chunk, 0, read);
                    }
                }
            } catch (IOException ignored) {
                // Strom geschlossen, weil der Prozess beendet wurde.
            }
        }

        String text() {
            synchronized (data) {
                return data.toString(StandardCharsets.UTF_8);
            }
        }

        boolean truncated() {
            return truncated;
        }
    }

    // ---- Bewerten ----

    private static TestResult judge(TestSpec test, Execution run, boolean blind) {
        String expected = test.expected();
        if (run.timedOut()) {
            return new TestResult(test.name(), TestResult.Status.ZEITLIMIT,
                    "Das Programm war nach " + test.timeLimitMs() + " ms noch nicht fertig und wurde beendet. "
                            + "Gibt es eine Endlosschleife oder wartet das Programm auf eine Eingabe?",
                    expected, run.stdout());
        }
        if (run.truncated()) {
            return new TestResult(test.name(), TestResult.Status.FEHLER,
                    "Das Programm hat zu viel Text ausgegeben (mehr als " + MAX_OUTPUT_BYTES / 1024
                            + " KB) und wurde beendet. Vermutlich eine Endlosschleife mit Ausgabe.", expected, "");
        }
        if (run.exit() != 0) {
            String reason = run.stderr().isEmpty() ? "Das Programm wurde mit Code " + run.exit() + " beendet."
                    : "Das Programm ist mit einem Fehler beendet:\n" + firstLines(run.stderr(), 6);
            return new TestResult(test.name(), TestResult.Status.FEHLER, reason, expected, run.stdout());
        }
        if (blind) {
            return new TestResult(test.name(), TestResult.Status.UNGEPRUEFT,
                    "Dein Programm hat ausgegeben:\n" + (run.stdout().isBlank() ? "(nichts)" : shorten(run.stdout().strip())),
                    "", run.stdout());
        }
        String want = normalize(expected);
        String got = normalize(run.stdout());
        if (want.equals(got)) return new TestResult(test.name(), TestResult.Status.BESTANDEN, "Richtig.", expected, run.stdout());
        return new TestResult(test.name(), TestResult.Status.FALSCH, difference(want, got), expected, run.stdout());
    }

    /** Zeilenenden vereinheitlichen, Leerzeichen am Zeilenende und Leerzeilen am Ende ignorieren. */
    static String normalize(String text) {
        var lines = new ArrayList<>(text.replace("\r\n", "\n").replace('\r', '\n').lines()
                .map(line -> line.replaceAll("\\s+$", "")).toList());
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
        return String.join("\n", lines);
    }

    private static String difference(String want, String got) {
        String[] a = want.split("\n", -1);
        String[] b = got.split("\n", -1);
        int line = 0;
        while (line < a.length && line < b.length && a[line].equals(b[line])) line++;
        String expectedLine = line < a.length ? a[line] : "(keine weitere Zeile)";
        String actualLine = line < b.length ? b[line] : "(keine weitere Zeile)";
        if (got.isEmpty()) return "Das Programm hat nichts ausgegeben. Erwartet war: " + shorten(want);
        return "Erste Abweichung in Zeile " + (line + 1) + ".\nErwartet: " + shorten(expectedLine)
                + "\nErhalten:  " + shorten(actualLine);
    }

    private static String shorten(String text) {
        return text.length() > 160 ? text.substring(0, 160) + " …" : text;
    }

    private static String firstLines(String text, int count) {
        var lines = text.lines().limit(count).toList();
        return String.join("\n", lines) + (text.lines().count() > count ? "\n…" : "");
    }

    /** Löscht einen Ordner samt Inhalt; hartnäckige Dateien (Windows hält sie kurz fest) mit Wiederholung. */
    static void deleteTree(Path root) {
        for (int attempt = 0; attempt < 5; attempt++) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                return;
            } catch (IOException | RuntimeException ignored) {
                try {
                    Thread.sleep(100L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        // Letzte Rettung: beim Beenden löschen (Eltern zuerst eintragen, sie werden zuletzt gelöscht).
        try (var paths = Files.walk(root)) {
            paths.forEach(path -> path.toFile().deleteOnExit());
        } catch (IOException | RuntimeException ignored) {
            root.toFile().deleteOnExit();
        }
    }
}
