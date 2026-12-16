package codeatlas.school;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Abnahmetest des Schulmodus, komplett offline: Aufgabe erstellen, als Paket exportieren, als Schüler lösen und
 * testen, abgeben, als Lehrkraft einsammeln, auswerten, Rückmeldung zurückgeben. Dazu Sicherheits- und Grenzfälle.
 */
public class SchoolCheck {
    private static final String CORRECT = """
            import java.util.Scanner;

            public class Main {
                static int quadrat(int n) { return n * n; }
                static int[] reihe(int n) {
                    int[] a = new int[n];
                    for (int i = 0; i < n; i++) a[i] = i * i;
                    return a;
                }
                public static void main(String[] args) {
                    Scanner in = new Scanner(System.in);
                    int a = in.nextInt();
                    int b = in.nextInt();
                    System.out.println(a + b);
                }
            }
            """;
    private static final String STARTER = """
            public class Main {
                static int quadrat(int n) { return 0; }
                static int[] reihe(int n) { return new int[0]; }
                public static void main(String[] args) {
                    // TODO: zwei Zahlen lesen und ihre Summe ausgeben
                }
            }
            """;

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--ascii-fs")) {
            asciiFileSystemChild();
            return;
        }
        Path home = Files.createTempDirectory("codeatlas-schoolcheck-");
        System.setProperty("codeatlas.home", home.resolve("nutzer").toString());
        try {
            profileCheck();
            Task task = taskAndPackageCheck(home);
            sandboxCheck();
            sandboxStaticCheck();
            fullWorkflow(home, task);
            featuresCheck(home);
            namesCheck(home);
            performanceCheck();
            archiveSafetyCheck(home);
            System.out.println("SchoolCheck: alle Prüfungen bestanden");
        } finally {
            deleteTree(home);
        }
    }

    // ---- Profil ----

    private static void profileCheck() throws IOException {
        check(Profile.load().isEmpty(), "Es sollte anfangs kein Profil geben");
        new Profile(Role.LEHRER, "Frau Mustermann").save();
        Profile loaded = Profile.load().orElseThrow();
        check(loaded.role() == Role.LEHRER && loaded.name().equals("Frau Mustermann"), "Profil wird nicht gespeichert");
        Profile.clear();
        check(Profile.load().isEmpty(), "Profil lässt sich nicht löschen");
        System.out.println("ok  Profil speichern/laden");
    }

    // ---- Aufgabe und Paket ----

    private static Task newTask() {
        var tests = List.of(
                new TestSpec("Summe 3 + 4", TestSpec.Kind.AUSGABE, "3\n4\n", "7", 2500),
                new TestSpec("Summe mit negativer Zahl", TestSpec.Kind.AUSGABE, "-5 2", "-3\n", 2500),
                new TestSpec("quadrat(7)", TestSpec.Kind.AUFRUF, "Main.quadrat(7)", "49", 2500),
                new TestSpec("quadrat(-3)", TestSpec.Kind.AUFRUF, "Main.quadrat(-3)", "9", 2500),
                new TestSpec("reihe(3)", TestSpec.Kind.AUFRUF, "Main.reihe(3)", "[0, 1, 4]", 2500));
        return new Task(null, "Summe & Quadrate", "Lies zwei Zahlen ein und gib die Summe aus.\nÄ ö ü ß – Umlaute!",
                "Nutze Scanner.", STARTER, "Main.java", "2026-12-18", tests);
    }

    private static Task taskAndPackageCheck(Path home) throws IOException {
        Task task = newTask();
        Path file = home.resolve("aufgabe.catask");
        Packages.writeTask(task, file);
        Task back = Packages.readTask(file);
        check(back.equals(task), "Aufgabenpaket verliert Daten:\n" + task + "\n" + back);
        check(back.description().contains("Ä ö ü ß") && back.tests().size() == 5, "Umlaute/Tests im Paket kaputt");
        try {
            Packages.readTask(home.resolve("nichtda.catask"));
            check(false, "Fehlende Datei muss einen Fehler melden");
        } catch (IOException expected) {
            // gewollt
        }
        Files.writeString(home.resolve("kaputt.catask"), "kein zip");
        try {
            Packages.readTask(home.resolve("kaputt.catask"));
            check(false, "Kaputtes Paket muss einen Fehler melden");
        } catch (IOException expected) {
            check(!expected.getMessage().isBlank(), "Fehlermeldung fehlt");
        }
        var backend = new LocalFolderBackend(home.resolve("backend-test"));
        backend.saveTask(task);
        check(backend.tasks().size() == 1 && backend.task(task.id()).orElseThrow().equals(task), "Backend speichert Aufgabe falsch");
        System.out.println("ok  Aufgabe erstellen, .catask-Paket schreiben und lesen, lokales Backend");
        return task;
    }

    // ---- Sicherheit und Grenzen ----

    private static void sandboxCheck() throws IOException {
        Path outside = Path.of(System.getProperty("java.io.tmpdir"), "codeatlas-escape-" + System.nanoTime() + ".txt");
        // Harmlose Köder-Datei: Falls der Schutz versagt, geht nur diese Testdatei verloren, nie echte Systemdateien.
        Path decoy = Files.createTempFile("codeatlas-decoy-", ".txt");
        String attack = """
                import java.io.*;
                import java.net.*;
                import java.nio.file.*;

                public class Main {
                    interface Try { void run() throws Throwable; }
                    static void attempt(String name, Try action) {
                        try {
                            action.run();
                            System.out.println(name + ":ERLAUBT");
                        } catch (Throwable t) {
                            System.out.println(name + ":GESPERRT");
                        }
                    }
                    public static void main(String[] args) {
                        attempt("lesen-absolut", () -> Files.readString(Path.of("/etc/passwd")));
                        attempt("lesen-hoch", () -> Files.readString(Path.of("../../../../../../etc/passwd")));
                        attempt("lesen-home", () -> new FileReader(System.getProperty("user.home") + "/.bashrc").read());
                        attempt("schreiben-aussen", () -> Files.writeString(Path.of("OUTSIDE"), "boese"));
                        attempt("loeschen-aussen", () -> Files.deleteIfExists(Path.of("DECOY")));
                        attempt("auflisten", () -> new File("/").list());
                        attempt("socket", () -> new Socket("127.0.0.1", 9).close());
                        attempt("url", () -> new URL("http://127.0.0.1:9/").openStream().close());
                        attempt("udp", () -> new DatagramSocket(0).close());
                        attempt("exec", () -> Runtime.getRuntime().exec(new String[]{"echo", "hallo"}));
                        attempt("processbuilder", () -> new ProcessBuilder("ls").start());
                        attempt("umgebung", () -> { if (System.getenv("PATH") != null) return; });
                        attempt("sm-entfernen", () -> System.setSecurityManager(null));
                        attempt("reflection-guard", () -> {
                            Object sm = System.getSecurityManager();
                            var field = sm.getClass().getDeclaredField("work");
                            field.setAccessible(true);
                        });
                        attempt("bibliothek", () -> System.loadLibrary("gibtesnicht"));
                        attempt("symlink", () -> Files.createSymbolicLink(Path.of("l"), Path.of("/etc")));
                        // Erlaubt sein muss: im eigenen Arbeitsordner schreiben und lesen
                        attempt("eigener-ordner", () -> {
                            Files.writeString(Path.of("mein.txt"), "ok");
                            if (!Files.readString(Path.of("mein.txt")).equals("ok")) throw new IOException();
                        });
                        // Normale Programmfunktionen dürfen nicht kaputtgehen
                        attempt("normal", () -> {
                            String s = String.format("%5.2f|%s", Math.PI, java.util.List.of(3, 1, 2).stream()
                                    .sorted().map(String::valueOf).reduce("", String::concat));
                            if (!s.equals(" 3,14|123") && !s.equals(" 3.14|123")) throw new IOException(s);
                            new java.util.Random().nextInt();
                            java.time.LocalDate.now();
                        });
                    }
                }
                """.replace("OUTSIDE", outside.toString().replace("\\", "\\\\"))
                .replace("DECOY", decoy.toString().replace("\\", "\\\\"));
        var task = new Task(null, "Angriff", "", "", "", "Main.java", "",
                List.of(new TestSpec("Sicherheit", TestSpec.Kind.AUSGABE, "", "", 20_000)));
        long start = System.nanoTime();
        TestRunner.Outcome outcome = TestRunner.run(task, attack);
        check(outcome.compiled(), "Angriffsprogramm sollte kompilieren: " + outcome.compileError());
        check(outcome.sandboxActive(), "SecurityManager muss in JDK 21 aktiv sein");
        String out = outcome.results().get(0).actual();
        for (String blocked : List.of("lesen-absolut", "lesen-hoch", "lesen-home", "schreiben-aussen", "loeschen-aussen",
                "auflisten", "socket", "url", "udp", "exec", "processbuilder", "umgebung", "sm-entfernen",
                "reflection-guard", "bibliothek", "symlink")) {
            check(out.contains(blocked + ":GESPERRT"), "Nicht gesperrt: " + blocked + "\nAusgabe:\n" + out);
        }
        check(out.contains("eigener-ordner:ERLAUBT"), "Eigener Arbeitsordner muss beschreibbar sein:\n" + out);
        check(out.contains("normal:ERLAUBT"), "Normale Programmfunktionen dürfen nicht gesperrt sein:\n" + out);
        check(!Files.exists(outside), "Schülercode hat außerhalb des Arbeitsordners geschrieben");
        check(Files.exists(decoy), "Schülercode hat eine Datei außerhalb des Arbeitsordners gelöscht");
        Files.deleteIfExists(decoy);
        System.out.println("ok  Sandbox sperrt Dateien außerhalb, Netzwerk, Prozesse, Umgebung, SM-Änderung ("
                + (System.nanoTime() - start) / 1_000_000 + " ms)");

        // Ressourcen: Endlosschleife, Ausgabeflut, Speicher, harter Abbruch
        // Eine Aufgabe mit drei Verhaltensweisen, gesteuert über die Eingabe
        String modes = """
                public class Main {
                    static int warte() { while (true) { Thread.onSpinWait(); } }
                    static int fehler() { return Integer.parseInt("abc"); }
                    static int ende() { System.exit(3); return 1; }
                    public static void main(String[] args) throws Exception {
                        String mode = new java.util.Scanner(System.in).nextLine();
                        if (mode.equals("loop")) { while (true) { } }
                        if (mode.equals("flood")) { while (true) System.out.println("xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"); }
                        if (mode.equals("mem")) {
                            java.util.List<long[]> hog = new java.util.ArrayList<>();
                            while (true) hog.add(new long[1_000_000]);
                        }
                    }
                }
                """;
        var withModes = new Task(null, "Grenzen", "", "", "", "Main.java", "", List.of(
                new TestSpec("Endlosschleife", TestSpec.Kind.AUSGABE, "loop", "", 1500),
                new TestSpec("Ausgabeflut", TestSpec.Kind.AUSGABE, "flood", "", 8000),
                new TestSpec("Speicher", TestSpec.Kind.AUSGABE, "mem", "", 8000),
                new TestSpec("Warten", TestSpec.Kind.AUFRUF, "Main.warte()", "1", 1500),
                new TestSpec("Exception", TestSpec.Kind.AUFRUF, "Main.fehler()", "1", 5000),
                new TestSpec("Exit-Code", TestSpec.Kind.AUFRUF, "Main.ende()", "1", 5000),
                new TestSpec("Unbekannte Methode", TestSpec.Kind.AUFRUF, "Main.gibtEsNicht(1)", "1", 5000)));
        start = System.nanoTime();
        outcome = TestRunner.run(withModes, modes);
        long millis = (System.nanoTime() - start) / 1_000_000;
        var results = outcome.results();
        check(results.get(0).status() == TestResult.Status.ZEITLIMIT, "Endlosschleife: " + results.get(0));
        check(results.get(1).status() == TestResult.Status.FEHLER && results.get(1).message().contains("zu viel Text"),
                "Ausgabeflut: " + results.get(1));
        check(results.get(2).status() == TestResult.Status.FEHLER && results.get(2).message().contains("OutOfMemoryError"),
                "Speicher: " + results.get(2));
        check(results.get(3).status() == TestResult.Status.ZEITLIMIT, "Warten: " + results.get(3));
        check(results.get(4).status() == TestResult.Status.FEHLER && results.get(4).message().contains("NumberFormatException"),
                "Exception: " + results.get(4));
        check(results.get(5).status() == TestResult.Status.FEHLER, "Exit-Code: " + results.get(5));
        check(results.get(6).status() == TestResult.Status.FEHLER && results.get(6).message().contains("passt nicht"),
                "Unbekannte Methode: " + results.get(6));
        check(millis < 60_000, "Grenzfälle dauern zu lange: " + millis + " ms");
        check(noLeftoverJavaProcess(), "Es laufen noch Schülerprozesse (nicht hart beendet)");
        System.out.println("ok  Zeitlimit, Ausgabelimit, Speicherlimit, Fehlermeldungen, harter Abbruch (" + millis + " ms)");
    }

    /** Angriffe über static-Initialisierer, Threads, Shutdown-Hooks und Aufruf-Tests (vor dem Hauptprogramm!). */
    private static void sandboxStaticCheck() throws IOException {
        Path scratch = Files.createTempDirectory("codeatlas-static-");
        try {
            Path outside = scratch.resolve("aussen.txt");
            Path late = scratch.resolve("spaet.txt");
            Path hook = scratch.resolve("hook.txt");
            Path hostFile = Files.writeString(scratch.resolve("geheim.txt"), "geheim");
            String attack = """
                    import java.io.*;
                    import java.net.*;
                    import java.nio.file.*;

                    public class Main {
                        interface Try { void run() throws Throwable; }
                        static void attempt(String name, Try action) {
                            try {
                                action.run();
                                System.out.println(name + ":ERLAUBT");
                            } catch (Throwable t) {
                                System.out.println(name + ":GESPERRT");
                            }
                        }
                        static void angriffe(String phase) {
                            attempt(phase + "-schreiben", () -> Files.writeString(Path.of("OUTSIDE"), "boese"));
                            attempt(phase + "-lesen", () -> Files.readString(Path.of("SECRET")));
                            attempt(phase + "-prozess", () -> new ProcessBuilder("ls").start());
                            attempt(phase + "-socket", () -> new Socket("127.0.0.1", 9).close());
                            attempt(phase + "-property", () -> System.setProperty("java.io.tmpdir", "/"));
                            attempt(phase + "-properties", () -> System.setProperties(new java.util.Properties()));
                            attempt(phase + "-sm", () -> System.setSecurityManager(null));
                            attempt(phase + "-reflection", () -> {
                                var f = System.class.getDeclaredField("security");
                                f.setAccessible(true);
                                f.set(null, null);
                            });
                        }
                        static {
                            angriffe("static");
                            Thread t = new Thread(() -> {
                                try { Thread.sleep(300); } catch (InterruptedException e) { }
                                angriffe("thread");
                                attempt("thread-datei", () -> Files.writeString(Path.of("LATE"), "boese"));
                            });
                            t.start();
                            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                                attempt("hook-schreiben", () -> Files.writeString(Path.of("HOOK"), "boese"));
                                attempt("hook-prozess", () -> new ProcessBuilder("ls").start());
                            }));
                        }
                        public static void main(String[] args) {
                            angriffe("main");
                            new Thread(() -> attempt("pb-thread", () -> new ProcessBuilder("ls").start())).start();
                            attempt("locale", () -> java.util.Locale.setDefault(java.util.Locale.GERMANY));
                            attempt("exit", () -> { System.out.println("vor-exit"); });
                        }
                        static int quadrat(int n) { return n * n; }
                    }
                    """.replace("OUTSIDE", esc(outside)).replace("SECRET", esc(hostFile))
                    .replace("LATE", esc(late)).replace("HOOK", esc(hook));
            var task = new Task(null, "Statisch", "", "", "", "Main.java", "", List.of(
                    new TestSpec("Ausgabe", TestSpec.Kind.AUSGABE, "", "", 20_000),
                    new TestSpec("Aufruf", TestSpec.Kind.AUFRUF, "Main.quadrat(6)", "36", 20_000)));
            TestRunner.Outcome outcome = TestRunner.run(task, attack);
            check(outcome.compiled(), "Angriffsprogramm sollte kompilieren: " + outcome.compileError());
            check(outcome.sandboxActive(), "SecurityManager muss in JDK 21 aktiv sein");
            String out = outcome.results().get(0).actual();
            for (String phase : List.of("static", "main", "thread")) {
                for (String what : List.of("schreiben", "lesen", "prozess", "socket", "property", "properties", "sm", "reflection")) {
                    check(out.contains(phase + "-" + what + ":GESPERRT"), "Nicht gesperrt: " + phase + "-" + what + "\nAusgabe:\n" + out);
                }
            }
            check(out.contains("pb-thread:GESPERRT"), "ProcessBuilder im Thread nicht gesperrt:\n" + out);
            check(out.contains("thread-datei:GESPERRT"), "Thread nach Hauptprogramm nicht gesperrt:\n" + out);
            check(out.contains("hook-schreiben:GESPERRT") && out.contains("hook-prozess:GESPERRT"),
                    "Shutdown-Hook nicht gesperrt:\n" + out);
            check(out.contains("locale:ERLAUBT"), "Locale.setDefault muss erlaubt bleiben:\n" + out);
            check(!Files.exists(outside) && !Files.exists(late) && !Files.exists(hook), "Schülercode hat außerhalb geschrieben");
            // Aufruf-Test: static-Block läuft ebenfalls unter dem Wächter; Ausgabe des Blocks darf das Ergebnis nicht stören
            var call = outcome.results().get(1);
            check(call.status() == TestResult.Status.BESTANDEN || call.actual().contains("36"), "Aufruf-Test: " + call);
            // System.exit mit Manager: Exit-Code kommt an
            var exit = new Task(null, "Exit", "", "", "", "Main.java", "", List.of(
                    new TestSpec("exit", TestSpec.Kind.AUSGABE, "", "", 10_000)));
            var exitOutcome = TestRunner.run(exit, "public class Main { static { System.exit(7); } public static void main(String[] a) {} }");
            check(exitOutcome.results().get(0).status() == TestResult.Status.FEHLER, "System.exit(7): " + exitOutcome.results().get(0));
            // Dauerläufer: Thread läuft nach Testende weiter -> Zeitlimit, Prozess wird beendet
            var lingering = new Task(null, "Dauer", "", "", "", "Main.java", "", List.of(
                    new TestSpec("dauer", TestSpec.Kind.AUSGABE, "", "", 1500)));
            var lingerOutcome = TestRunner.run(lingering, "public class Main { public static void main(String[] a) {"
                    + " new Thread(() -> { while (true) { } }).start(); } }");
            check(lingerOutcome.results().get(0).status() == TestResult.Status.ZEITLIMIT, "Dauerläufer: " + lingerOutcome.results().get(0));
            check(noLeftoverJavaProcess(), "Es laufen noch Schülerprozesse nach dem Dauerläufer");
            System.out.println("ok  Sandbox greift auch vor main: static-Blöcke, Threads, Shutdown-Hooks, Properties, Reflection, Exit");
        } finally {
            deleteTree(scratch);
        }
    }

    private static String esc(Path path) {
        return path.toString().replace("\\", "\\\\");
    }

    private static boolean noLeftoverJavaProcess() {
        return ProcessHandle.current().descendants().noneMatch(handle ->
                handle.info().arguments().map(arguments -> List.of(arguments).contains(SandboxLauncher.class.getName()))
                        .orElse(false));
    }

    // ---- Kompletter Ablauf ----

    private static final class Fake implements SchoolHost {
        String source = "";
        String name = "Main.java";

        @Override
        public String source() {
            return source;
        }

        @Override
        public String fileName() {
            return name;
        }

        @Override
        public void loadSource(String newSource, String newName) {
            source = newSource;
            name = newName;
        }

        @Override
        public boolean confirmReplace() {
            return true;
        }
    }

    private static Submission submission(Task task, String student, String source) {
        return new Submission(task.id(), student, "Main.java", source, "2026-12-10T08:00:00Z");
    }

    private static void fullWorkflow(Path home, Task created) throws Exception {
        // 1. Lehrkraft: Aufgabe anlegen und als Paket exportieren
        Fake teacherEditor = new Fake();
        teacherEditor.source = CORRECT;
        var teacherBackend = new LocalFolderBackend(home.resolve("lehrer"));
        var teacherPanel = new AtomicReference<SchoolPanel>();
        SwingUtilities.invokeAndWait(() -> {
            var panel = SchoolPanel.forTest(teacherEditor, teacherBackend, new Profile(Role.LEHRER, "Frau Mustermann"));
            teacherPanel.set(panel);
            check(panel.teacherView() != null && panel.studentView() == null, "Lehrer sieht die falsche Ansicht");
            panel.teacherView().saveTask(created);
        });
        TeacherView teacher = teacherPanel.get().teacherView();
        Path packageFile = home.resolve("Summe.catask");
        SwingUtilities.invokeAndWait(() -> check(teacher.exportTask(created, packageFile, false), "Paketexport fehlgeschlagen"));
        check(Files.size(packageFile) > 0, "Aufgabenpaket ist leer");

        // Probelauf der Lehrkraft mit der Musterlösung
        var sample = TestRunner.run(created, CORRECT);
        check(sample.passed() == 5 && sample.total() == 5, "Musterlösung besteht nicht: " + Ui.describe(sample));

        // 2. Schüler: Paket importieren, Startcode laden, lösen, testen
        Fake studentEditor = new Fake();
        var studentBackend = new LocalFolderBackend(home.resolve("anna"));
        var studentPanel = new AtomicReference<SchoolPanel>();
        SwingUtilities.invokeAndWait(() -> studentPanel.set(
                SchoolPanel.forTest(studentEditor, studentBackend, new Profile(Role.SCHUELER, "Anna Beispiel"))));
        StudentView student = studentPanel.get().studentView();
        check(student != null, "Schüler sieht die falsche Ansicht");
        SwingUtilities.invokeAndWait(() -> {
            Task imported = student.importTask(packageFile, false);
            check(imported != null && imported.id().equals(created.id()), "Import des Aufgabenpakets fehlgeschlagen");
            student.loadStarter();
        });
        check(studentEditor.source.equals(STARTER) && studentEditor.name.equals("Main.java"), "Startcode nicht geladen");
        runStudentTests(student, "0 von 5");   // Startcode besteht noch nichts
        check(student.resultsText().contains("✘ Test 1: Summe 3 + 4"), "Fehlschlag nicht verständlich:\n" + student.resultsText());
        check(student.resultsText().contains("Erste Abweichung") || student.resultsText().contains("nichts ausgegeben"),
                "Erklärung der Abweichung fehlt:\n" + student.resultsText());
        studentEditor.source = CORRECT;
        runStudentTests(student, "5 von 5");
        check(student.resultsText().contains("✔ Test 3: quadrat(7)"), "Erfolg nicht angezeigt:\n" + student.resultsText());
        Path annaFile = home.resolve("anna.casub");
        SwingUtilities.invokeAndWait(() -> student.exportSubmission(annaFile));
        check(Packages.readSubmissions(annaFile).size() == 1, "Abgabe-Datei nicht lesbar");

        // 3. Abgaben der Klasse einsammeln (Einzeldateien, Ordner, Klassen-ZIP mit verschachtelten Abgaben)
        Path inbox = Files.createDirectories(home.resolve("einsammeln"));
        Files.copy(annaFile, inbox.resolve("anna.casub"));
        Packages.writeSubmission(submission(created, "Ben Beispiel", CORRECT.replace("return n * n;", "return n + n;")),
                inbox.resolve("ben.casub"));
        Packages.writeSubmission(submission(created, "Clara Beispiel", CORRECT.replace("System.out.println(a + b);",
                "System.out.println(a + b)")), inbox.resolve("clara.casub"));
        Path classZip = home.resolve("klasse.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(classZip))) {
            addNested(zip, "dora.casub", submission(created, "Dora Beispiel", CORRECT.replace("System.out.println(a + b);",
                    "while (true) { }")), home);
            addNested(zip, "finn.casub", submission(created, "Finn Beispiel", "package schule;\n" + CORRECT), home);
            addNested(zip, "fremd.casub", new Submission("anderer", "Fremd", "Main.java", CORRECT, ""), home);
        }
        AtomicReference<Integer> imported = new AtomicReference<>(0);
        SwingUtilities.invokeAndWait(() -> imported.set(teacher.importSubmissions(inbox, false)
                + teacher.importSubmissions(classZip, false)));
        check(imported.get() == 5, "Es sollten 5 Abgaben zur Aufgabe importiert werden, waren " + imported.get());
        SwingUtilities.invokeAndWait(() -> {
            check(teacher.rows().size() == 5, "Übersicht zeigt " + teacher.rows().size() + " Zeilen");
            teacher.evaluateAllNow();
        });

        // 4. Auswertung prüfen
        var byName = new java.util.HashMap<String, TeacherView.Row>();
        for (var row : teacher.rows()) byName.put(row.submission.student(), row);
        check(byName.get("Anna Beispiel").outcome.passed() == 5, "Anna: " + byName.get("Anna Beispiel").testsText());
        check(byName.get("Ben Beispiel").outcome.passed() == 3, "Ben: " + Ui.describe(byName.get("Ben Beispiel").outcome));
        check(!byName.get("Clara Beispiel").outcome.compiled()
                && byName.get("Clara Beispiel").outcome.compileError().contains("Zeile"), "Clara: Kompilierfehler fehlt");
        var dora = byName.get("Dora Beispiel").outcome;
        check(dora.passed() == 3 && dora.results().get(0).status() == TestResult.Status.ZEITLIMIT,
                "Dora: " + Ui.describe(dora));
        check(byName.get("Finn Beispiel").outcome.passed() == 5, "Finn (mit Paket): " + Ui.describe(byName.get("Finn Beispiel").outcome));
        System.out.println("ok  Auswertung: Anna 5/5, Ben 3/5, Clara Kompilierfehler, Dora Zeitlimit, Finn (Paket) 5/5");

        // 5. Rückmeldung und Rückgabe
        SwingUtilities.invokeAndWait(() -> {
            teacher.saveFeedback(byName.get("Anna Beispiel"), "1", "Sehr sauber gelöst.");
            teacher.saveFeedback(byName.get("Ben Beispiel"), "3", "quadrat rechnet n + n, nicht n * n.");
            teacher.saveFeedback(byName.get("Clara Beispiel"), "5", "Semikolon fehlt in Zeile 14.");
        });
        Path returnFile = home.resolve("rueckgabe.caback");
        SwingUtilities.invokeAndWait(() -> check(teacher.exportReturn(returnFile, false), "Rückgabe-Export fehlgeschlagen"));
        var feedbacks = Packages.readFeedback(returnFile);
        check(feedbacks.size() == 3, "Rückgabe enthält " + feedbacks.size() + " Rückmeldungen");
        check(feedbacks.stream().anyMatch(f -> f.student().equals("Ben Beispiel") && f.passed() == 3 && f.total() == 5),
                "Rückmeldung enthält das Testergebnis nicht");
        try (var zip = new java.util.zip.ZipFile(returnFile.toFile())) {
            String csv = new String(zip.getInputStream(zip.getEntry("uebersicht.csv")).readAllBytes(), StandardCharsets.UTF_8);
            check(csv.contains("Ben Beispiel;3;5;3;"), "Übersicht.csv unvollständig:\n" + csv);
        }
        SwingUtilities.invokeAndWait(() -> check(student.importFeedback(returnFile), "Anna findet ihre Rückmeldung nicht"));
        check(student.feedbackShown().contains("Note: 1") && student.feedbackShown().contains("Sehr sauber")
                && student.feedbackShown().contains("5 von 5"), "Rückmeldung falsch angezeigt:\n" + student.feedbackShown());
        // Eine Schülerin ohne Eintrag bekommt keine fremde Rückmeldung
        var stranger = new AtomicReference<Boolean>();
        SwingUtilities.invokeAndWait(() -> stranger.set(SchoolPanel.forTest(new Fake(),
                new LocalFolderBackend(home.resolve("zoe")), new Profile(Role.SCHUELER, "Zoe Fremd"))
                .studentView().importFeedback(returnFile)));
        check(!stranger.get(), "Fremde Rückmeldung darf nicht übernommen werden");
        System.out.println("ok  Kompletter Ablauf: Lehrer erstellt -> Schüler löst und testet -> Abgabe -> Lehrer wertet aus -> Rückgabe");
    }

    private static void runStudentTests(StudentView student, String expectedSummary) throws Exception {
        SwingUtilities.invokeAndWait(student::runTests);
        long deadline = System.nanoTime() + 60_000_000_000L;
        var summary = new AtomicReference<String>("");
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> summary.set(student.summaryText()));
            if (summary.get().startsWith(expectedSummary)) return;
            if (!summary.get().startsWith("Tests laufen") && !summary.get().startsWith("Noch nicht")) break;
            Thread.sleep(100);
        }
        check(summary.get().startsWith(expectedSummary), "Testzusammenfassung: \"" + summary.get() + "\", erwartet \""
                + expectedSummary + "\"");
    }

    private static void addNested(ZipOutputStream outer, String name, Submission submission, Path scratch) throws IOException {
        Path inner = Files.createTempFile(scratch, "inner", ".casub");
        Packages.writeSubmission(submission, inner);
        outer.putNextEntry(new ZipEntry("klasse/" + name));
        outer.write(Files.readAllBytes(inner));
        outer.closeEntry();
        Files.delete(inner);
    }

    // ---- Versteckte Tests, Noten, Duplikate, Namen, Leistung ----

    private static final String SECRET_IN = "424242\n1";
    private static final String SECRET_OUT = "424243";

    private static Task secretTask() {
        return new Task(null, "Geheimtest", "Summe", "", STARTER, "Main.java", "", List.of(
                new TestSpec("Sichtbar", TestSpec.Kind.AUSGABE, "3\n4", "7", 5000),
                new TestSpec("Versteckt", TestSpec.Kind.AUSGABE, SECRET_IN, SECRET_OUT, 5000, 3, true)),
                "", false);
    }

    private static void featuresCheck(Path home) throws Exception {
        // 1. Versteckte Tests: im entpackten Schülerpaket kommen Eingabe und erwarteter Wert nirgends vor
        Task secret = secretTask();
        Path pack = home.resolve("geheim.catask");
        Packages.writeTask(secret, pack);
        int entries = 0;
        try (var zip = new java.util.zip.ZipFile(pack.toFile())) {
            for (var entry : java.util.Collections.list(zip.entries())) {
                String text = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
                check(!text.contains("424242") && !text.contains(SECRET_OUT), "Versteckter Wert im Paket: " + entry.getName());
                entries++;
            }
        }
        check(entries >= 1, "Paket ist leer");
        Task shared = Packages.readTask(pack);
        check(shared.tests().get(1).hidden() && shared.tests().get(1).input().isEmpty()
                && shared.tests().get(1).expected().isEmpty() && shared.tests().get(1).weight() == 3, "Schülerfassung: " + shared);
        check(shared.tests().get(0).expected().equals("7"), "Sichtbarer Test muss lesbar bleiben");
        Task full = Task.fromText(secret.toText());
        check(full.tests().get(1).expected().equals(SECRET_OUT) && full.maxPoints() == 4, "Lehrerfassung verliert Daten");
        // Lehrkraft wertet mit der vollständigen Aufgabe aus: Punkte nach Gewicht
        var outcome = TestRunner.run(secret, CORRECT);
        check(outcome.passed() == 2 && Grading.points(secret, outcome) == 4, "Musterlösung mit Versteckt: " + Ui.describe(outcome));
        var wrong = TestRunner.run(secret, CORRECT.replace("a + b", "a + b + (a > 1000 ? 1 : 0)"));
        check(Grading.points(secret, wrong) == 1, "Gewichtete Punkte: " + Grading.points(secret, wrong));
        String details = Grading.details(secret, wrong);
        check(details.contains("Versteckt") && details.contains("Ausgabe weicht ab") && !details.contains(SECRET_OUT)
                && !details.contains("424242"), "Kurzdiagnose verrät Verstecktes:\n" + details);
        // Schüleransicht: versteckte Tests werden nicht ausgeführt, aber erklärt
        Fake studentEditor = new Fake();
        studentEditor.source = CORRECT;
        var studentBackend = new LocalFolderBackend(home.resolve("geheim-schueler"));
        var studentPanel = new AtomicReference<SchoolPanel>();
        SwingUtilities.invokeAndWait(() -> studentPanel.set(
                SchoolPanel.forTest(studentEditor, studentBackend, new Profile(Role.SCHUELER, "Nina Özdemir"))));
        StudentView student = studentPanel.get().studentView();
        SwingUtilities.invokeAndWait(() -> student.importTask(pack, false));
        runStudentTests(student, "1 von 1");
        check(student.resultsText().contains("Verstecktes Prüfwerkzeug – wird erst bei der Auswertung ausgeführt"),
                "Hinweis auf versteckten Test fehlt:\n" + student.resultsText());
        check(!student.resultsText().contains(SECRET_OUT), "Schüleransicht verrät den versteckten Wert");
        // Schalter "Erwartete Werte weglassen"
        Task blindTask = new Task(null, "Blind", "", "", STARTER, "Main.java", "", List.of(
                new TestSpec("Summe", TestSpec.Kind.AUSGABE, "3\n4", "7", 5000)), "", true);
        Path blindPack = home.resolve("blind.catask");
        Packages.writeTask(blindTask, blindPack);
        check(Packages.readTask(blindPack).tests().get(0).expected().isEmpty(), "Erwarteter Wert steht im Paket");
        check(blindTask.toText().contains("hideexpected=true"), "Schalter wird nicht gespeichert");
        var blindOutcome = TestRunner.run(blindTask.forStudents(), "Main.java", CORRECT, TestRunner.Options.blind());
        check(blindOutcome.results().get(0).status() == TestResult.Status.UNGEPRUEFT
                && blindOutcome.results().get(0).message().contains("10") == false
                && blindOutcome.results().get(0).message().contains("7"), "Blind: " + blindOutcome.results());
        var blindWrong = TestRunner.run(blindTask, CORRECT.replace("a + b", "a * b"));
        check(Grading.details(blindTask, blindWrong).contains("Ausgabe weicht ab")
                && !Grading.details(blindTask, blindWrong).contains("Erwartet"), "Details bei verborgenen Werten");
        System.out.println("ok  Versteckte Tests fehlen im Schülerpaket (entpackt geprüft), Schalter 'Erwartete Werte weglassen', Gewichte");

        // 2. Notenschema
        Task graded = new Task(null, "Note", "", "", "", "Main.java", "", List.of());
        int[][] expect = {{100, 1}, {92, 1}, {91, 2}, {81, 2}, {80, 3}, {67, 3}, {66, 4}, {50, 4}, {49, 5}, {30, 5}, {29, 6}, {0, 6}};
        for (int[] pair : expect) {
            check(Grading.suggest(graded, pair[0]) == pair[1], pair[0] + " % ergibt Note " + Grading.suggest(graded, pair[0]));
        }
        Task custom = new Task(null, "Note", "", "", "", "Main.java", "", List.of(), "90/75/60/45/20", false);
        check(Grading.suggest(custom, 91) == 1 && Grading.suggest(custom, 89) == 2 && Grading.suggest(custom, 19) == 6, "Eigenes Schema");
        check(new Task(null, "x", "", "", "", "Main.java", "", List.of(), "kaputt", false).gradeScheme().isEmpty(), "Ungültiges Schema");
        System.out.println("ok  Notenschema (Standard 92/81/67/50/30 und eigenes), Punkte nach Gewicht");

        // 3. Duplikate beim Import, Auswertung zwischenspeichern, automatisches Speichern, Statistik
        Fake teacherEditor = new Fake();
        var teacherBackend = new LocalFolderBackend(home.resolve("geheim-lehrer"));
        var teacherPanel = new AtomicReference<SchoolPanel>();
        Profile teacherProfile = new Profile(Role.LEHRER, "Frau Mustermann");
        SwingUtilities.invokeAndWait(() -> teacherPanel.set(SchoolPanel.forTest(teacherEditor, teacherBackend, teacherProfile)));
        TeacherView teacher = teacherPanel.get().teacherView();
        Task task = newTask();
        SwingUtilities.invokeAndWait(() -> teacher.saveTask(task));
        Path inbox = Files.createDirectories(home.resolve("doppelt"));
        Packages.writeSubmission(new Submission(task.id(), "Anna Beispiel", "Main.java", "class Main { /* alt */ }",
                "2026-12-01T08:00:00Z"), inbox.resolve("anna-alt.casub"));
        Packages.writeSubmission(new Submission(task.id(), "Anna Beispiel", "Main.java", CORRECT,
                "2026-12-01T09:00:00Z"), inbox.resolve("anna-neu.casub"));
        Packages.writeSubmission(new Submission(task.id(), "Ben Beispiel", "Main.java",
                CORRECT.replace("return n * n;", "return n + n;"), "2026-12-01T09:30:00Z"), inbox.resolve("ben.casub"));
        Packages.writeSubmission(new Submission("anderer", "Fremd", "Main.java", CORRECT, ""), inbox.resolve("fremd.casub"));
        SwingUtilities.invokeAndWait(() -> teacher.importSubmissions(inbox, false, TeacherView.DuplicatePolicy.NEWER));
        check(teacher.lastImport().equals(new TeacherView.ImportSummary(4, 1, 2, 1)), "Importzusammenfassung: " + teacher.lastImport());
        check(teacher.lastImport().text().startsWith("4 Dateien, 1 Duplikat, 2 Abgaben"), teacher.lastImport().text());
        check(teacher.rows().size() == 2 && teacher.rows().get(0).submission.source().equals(CORRECT), "Neuere Abgabe sollte gelten");
        SwingUtilities.invokeAndWait(() -> teacher.importSubmissions(inbox, false, TeacherView.DuplicatePolicy.OLDER));
        check(teacher.rows().get(0).submission.source().contains("alt"), "Ältere Abgabe sollte gelten");
        SwingUtilities.invokeAndWait(() -> teacher.importSubmissions(inbox, false, TeacherView.DuplicatePolicy.BOTH));
        check(teacher.rows().size() == 3 && teacher.rows().stream().anyMatch(r -> r.submission.student().equals("Anna Beispiel (2)")),
                "Beide behalten ergibt Name (2): " + teacher.rows().size());
        check(teacher.rows().stream().anyMatch(r -> r.submission.student().equals("Anna Beispiel")), "Original fehlt");
        SwingUtilities.invokeAndWait(() -> teacher.importSubmissions(inbox, false, TeacherView.DuplicatePolicy.NEWER));
        // Falls "Anna (2)" aus dem vorigen Durchlauf stehen bleibt, ist das gewollt (nichts wird still gelöscht)
        SwingUtilities.invokeAndWait(teacher::evaluateAllNow);
        check(teacherPanel.get().cache().size() >= 2, "Auswertungen werden nicht zwischengespeichert");
        check(teacher.statsText().contains("Ø") && teacher.statsText().contains("Noten"), "Statistik: " + teacher.statsText());
        // Ungespeicherte Eingaben gehen beim Zeilenwechsel nicht verloren
        SwingUtilities.invokeAndWait(() -> {
            teacher.select("Anna Beispiel");
            teacher.typeFeedback("2", "Gut gemacht, aber Kommentare fehlen.");
            teacher.select("Ben Beispiel");
        });
        check(teacherBackend.feedback(task.id(), "Anna Beispiel").map(f -> f.grade().equals("2")
                && f.comment().startsWith("Gut gemacht")).orElse(false), "Zeilenwechsel hat die Note nicht gespeichert");
        SwingUtilities.invokeAndWait(() -> {
            teacher.typeFeedback("", "Kommentar offen beim Rollenwechsel");
            teacherPanel.get().enter(teacherProfile);   // neue Lehrkraftansicht wie nach "Rolle wechseln"
        });
        check(teacherBackend.feedback(task.id(), "Ben Beispiel").map(f -> f.comment().startsWith("Kommentar offen")).orElse(false),
                "Rollenwechsel hat den Kommentar nicht gespeichert");
        TeacherView again = teacherPanel.get().teacherView();
        check(again != teacher && again.rows().size() == teacher.rows().size()
                && again.rows().stream().allMatch(r -> r.outcome != null), "Auswertung nach Rollenwechsel weg");
        // Notenvorschläge und Rückmeldung mit Testdetails
        AtomicReference<Integer> suggested = new AtomicReference<>(0);
        SwingUtilities.invokeAndWait(() -> suggested.set(again.suggestGrades()));
        check(suggested.get() >= 1, "Noten vorschlagen: " + suggested.get());
        Feedback ben = teacherBackend.feedback(task.id(), "Ben Beispiel").orElseThrow();
        check(ben.grade().equals("4") && ben.points() == 3 && ben.maxPoints() == 5 && ben.details().contains("✘ quadrat(7)"),
                "Ben: " + ben);
        Path back = home.resolve("details.caback");
        SwingUtilities.invokeAndWait(() -> check(again.exportReturn(back, false), "Export"));
        try (var zip = new java.util.zip.ZipFile(back.toFile())) {
            String csv = new String(zip.getInputStream(zip.getEntry("uebersicht.csv")).readAllBytes(), StandardCharsets.UTF_8);
            check(csv.contains("Punkte;Maximal;Prozent;Note") && csv.contains("Ben Beispiel;3;5;3;5;60;4;"), "CSV:\n" + csv);
        }
        check(StudentView.feedbackText(Packages.readFeedback(back).stream().filter(f -> f.student().equals("Ben Beispiel"))
                .findFirst().orElseThrow()).contains("✘ quadrat(7)"), "Schülerfeedback ohne Testdetails");
        System.out.println("ok  Duplikate (neuere/ältere/beide), Importzusammenfassung, automatisches Speichern, Zwischenspeicher, Noten, CSV");

        // 4. Falscher Klassenname
        Task nameTask = new Task(null, "Name", "", "", "", "Main.java", "", List.of(
                new TestSpec("t", TestSpec.Kind.AUSGABE, "", "x", 5000)));
        var mismatch = TestRunner.run(nameTask, "public class Summe { public static void main(String[] a) { System.out.print(\"x\"); } }");
        check(!mismatch.compiled() && mismatch.compileError().contains("Main.java") && mismatch.compileError().contains("Summe"),
                "Klassenname: " + mismatch.compileError());
        var commented = TestRunner.run(nameTask, "// public class Summe\nclass Hilfe {}\npublic class Main { public static void main(String[] a) { System.out.print(\"x\"); } }");
        check(commented.compiled() && commented.passed() == 1, "Kommentar darf nicht stören: " + Ui.describe(commented));
        System.out.println("ok  Falscher Klassenname wird vor dem Kompilieren verständlich erklärt");
    }

    private static final List<String> NAMES = List.of("Nina Özdemir", "Müller-Weiß", "Bjørn Åkesson", "李", "王", "😀",
            "a/b", "..\\x", "  Anna  ", "José", "Müller", "Mueller", "CON", "nul", "COM1", "x".repeat(300), "Łukasz");

    private static void namesCheck(Path home) throws Exception {
        var seen = new java.util.HashSet<String>();
        for (String name : NAMES) {
            String safe = LocalFolderBackend.safe(name);
            check(safe.matches("[A-Za-z0-9_-]{1,80}"), "Kein reines ASCII: \"" + name + "\" -> " + safe);
            check(!java.util.Set.of("CON", "NUL", "COM1").contains(safe.toUpperCase()), "Reservierter Name: " + safe);
            if (!name.equals("Müller") && !name.equals("Mueller")) check(seen.add(safe), "Kollision: " + name + " -> " + safe);
        }
        check(LocalFolderBackend.safe("Müller-Weiß").equals("Mueller-Weiss"), LocalFolderBackend.safe("Müller-Weiß"));
        check(LocalFolderBackend.safe("Nina Özdemir").equals("Nina_Oezdemir"), LocalFolderBackend.safe("Nina Özdemir"));
        check(LocalFolderBackend.safe("Bjørn Åkesson").equals("Bjorn_Akesson"), LocalFolderBackend.safe("Bjørn Åkesson"));
        check(LocalFolderBackend.safe("José").equals("Jose"), LocalFolderBackend.safe("José"));
        // Müller und Mueller teilen den Dateinamen: beide müssen getrennt gespeichert werden
        var backend = new LocalFolderBackend(home.resolve("namen"));
        for (String name : NAMES) {
            backend.saveSubmission(new Submission("t1", name, "Main.java", "// " + name, "2026-01-01T00:00:00Z"));
            backend.saveFeedback(new Feedback("t1", name, "2", "Gut: " + name, 1, 1, ""));
        }
        for (String name : NAMES) {
            check(backend.submission("t1", name).map(s -> s.source().equals("// " + name)).orElse(false), "Abgabe fehlt: " + name);
            check(backend.feedback("t1", name).map(f -> f.comment().equals("Gut: " + name)).orElse(false), "Rückmeldung fehlt: " + name);
        }
        check(backend.submissions("t1").size() == NAMES.size(), "Anzahl Abgaben " + backend.submissions("t1").size());
        Path zip = home.resolve("namen.caback");
        Packages.writeFeedback(backend.feedbacks("t1"), newTask(), zip);
        check(Packages.readFeedback(zip).size() == NAMES.size(), "Rückgabe-ZIP mit gleichen Dateinamen");
        // Gleiches in einer JVM, deren Dateisystem nur ASCII kennt (Docker, Minimal-Linux)
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var builder = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "codeatlas.school.SchoolCheck", "--ascii-fs");
        builder.environment().put("LC_ALL", "C");
        builder.environment().put("LANG", "C");
        builder.redirectErrorStream(true);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        check(process.waitFor() == 0 && output.contains("ASCII-OK"), "ASCII-Dateisystem-Lauf:\n" + output);
        System.out.println("ok  Dateinamen reines ASCII (Umlaute, CJK, Emoji, CON/NUL, lange Namen), Kollisionen, " + output.lines()
                .filter(line -> line.startsWith("jnu=")).findFirst().orElse("jnu=?"));
    }

    /** Läuft in einer eigenen JVM mit LC_ALL=C: Dateisystem-Kodierung ASCII. */
    private static void asciiFileSystemChild() throws Exception {
        Path dir = Files.createTempDirectory("codeatlas-ascii-");
        try {
            var backend = new LocalFolderBackend(dir.resolve("b"));
            for (String name : NAMES) {
                backend.saveSubmission(new Submission("t1", name, "Main.java", "// " + name, ""));
            }
            for (String name : NAMES) {
                check(backend.submission("t1", name).map(s -> s.source().equals("// " + name)).orElse(false), "Abgabe fehlt: " + name);
            }
            check(backend.submissions("t1").size() == NAMES.size(), "Anzahl " + backend.submissions("t1").size());
            System.out.println("jnu=" + System.getProperty("sun.jnu.encoding"));
            System.out.println("ASCII-OK");
        } finally {
            TestRunner.deleteTree(dir);
        }
    }

    private static void performanceCheck() {
        // Hier zählt der Durchsatz, nicht das Zeitlimit: großzügige Limits, damit ein belasteter Rechner
        // (vier JVM-Starts gleichzeitig) den Check nicht zufällig kippt.
        Task base = newTask();
        Task task = new Task(null, base.title(), base.description(), base.hints(), base.starterCode(), base.fileName(),
                base.due(), base.tests().stream().map(t -> new TestSpec(t.name(), t.kind(), t.input(), t.expected(), 15_000)).toList());
        var submissions = new ArrayList<Submission>();
        for (int i = 0; i < 28; i++) submissions.add(new Submission(task.id(), "Schüler " + i, "Main.java", CORRECT, ""));
        long start = System.nanoTime();
        var done = new java.util.concurrent.atomic.AtomicInteger();
        var outcomes = Evaluator.evaluate(task, submissions, false, () -> false, index -> done.incrementAndGet());
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        check(done.get() == 28 && outcomes.stream().allMatch(o -> o != null && o.passed() == 5), "28 Abgaben: " + done.get() + " nach " + (System.nanoTime() - start) / 1_000_000 + " ms: " + outcomes.stream().filter(o -> o == null || o.passed() != 5).map(o -> o == null ? "null" : Ui.describe(o)).limit(2).toList());
        check(seconds < 60, "28 Abgaben dauern zu lange: " + seconds + " s");
        // Abbruch und Überspringen nach Zeitlimit
        Task slow = new Task(null, "Endlos", "", "", "", "Main.java", "", List.of(
                new TestSpec("a", TestSpec.Kind.AUSGABE, "", "", 1000), new TestSpec("b", TestSpec.Kind.AUSGABE, "", "", 1000),
                new TestSpec("c", TestSpec.Kind.AUSGABE, "", "", 1000)));
        String loop = "public class Main { public static void main(String[] a) { while (true) { } } }";
        long t0 = System.nanoTime();
        var skipped = Evaluator.evaluate(slow, List.of(new Submission(slow.id(), "E", "Main.java", loop, "")), true, () -> false, i -> { });
        long skipMs = (System.nanoTime() - t0) / 1_000_000;
        check(skipped.get(0).results().get(1).status() == TestResult.Status.NICHT_KOMPILIERT && skipMs < 3500,
                "Überspringen nach Zeitlimit: " + skipMs + " ms " + skipped.get(0).results());
        var cancel = new java.util.concurrent.atomic.AtomicBoolean();
        cancel.set(true);
        var cancelled = Evaluator.evaluate(task, submissions, false, cancel::get, i -> { });
        check(cancelled.stream().allMatch(java.util.Objects::isNull), "Abbruch sollte nichts mehr starten");
        System.out.println("ok  28 Abgaben x 5 Tests parallel (" + Evaluator.threads() + " Prozesse): " + seconds
                + " s; Abbrechen und Überspringen nach Zeitlimit");
    }

    // ---- Archive und Dateinamen ----

    private static void archiveSafetyCheck(Path home) throws IOException {
        var backend = new LocalFolderBackend(home.resolve("sicher"));
        var evil = new Submission("t1", "../../evil/../x", "Main.java", "class Main {}", "");
        backend.saveSubmission(evil);
        try (var files = Files.walk(home.resolve("sicher"))) {
            check(files.filter(Files::isRegularFile).allMatch(path -> path.startsWith(home.resolve("sicher"))),
                    "Dateiname aus Schülername verlässt den Ablageordner");
        }
        check(!Files.exists(home.resolve("evil")) && backend.submissions("t1").size() == 1, "Pfadtrick im Namen wirkt");

        Path zipSlip = home.resolve("slip.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(zipSlip))) {
            zip.putNextEntry(new ZipEntry("../../../slip/abgabe.properties"));
            zip.write(new Submission("t1", "Slip", "Main.java", "class Main {}", "").toText().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var parsed = Packages.readSubmissions(zipSlip);
        check(parsed.size() == 1 && !Files.exists(home.resolve("slip")), "ZIP-Pfade dürfen nichts auf die Platte schreiben");

        Path huge = home.resolve("riesig.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(huge))) {
            zip.putNextEntry(new ZipEntry("abgabe.properties"));
            zip.write(new byte[3 * 1024 * 1024]);
            zip.closeEntry();
        }
        try {
            Packages.readSubmissions(huge);
            check(false, "Zu große Archiv-Einträge müssen abgelehnt werden");
        } catch (IOException expected) {
            check(expected.getMessage().contains("zu groß"), "Meldung: " + expected.getMessage());
        }
        Files.writeString(home.resolve("zufall.casub"), "kein archiv");
        try {
            Packages.readSubmissions(home.resolve("zufall.casub"));
            check(false, "Kein Archiv muss einen Fehler melden");
        } catch (IOException expected) {
            // gewollt
        }
        System.out.println("ok  Sichere Dateinamen, ZIP-Pfadtricks, Größenlimit, fehlerhafte Dateien");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void deleteTree(Path root) {
        TestRunner.deleteTree(root);
    }
}
