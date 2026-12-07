import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace.Kind;
import codeatlas.trace.TraceRunner;

import java.util.List;

public class TraceCheck {
    private static final GraphSpec GRAPH = GraphSpec.sample();

    public static void main(String[] args) {
        var bfs = new TraceRunner().run(Examples.BFS.source(), "Main.java", GRAPH);
        check(bfs.steps().size() > 25 && bfs.message().endsWith("Schritte aufgezeichnet."), bfs.message());
        check(bfs.output().lines().toList().equals(List.of(
                "Besuche A", "Besuche B", "Besuche C", "Besuche D", "Besuche E")), bfs.output());
        check(bfs.steps().stream().anyMatch(step -> step.graph().from().equals("A")
                && step.graph().to().equals("C")
                && step.variable("visited") != null && step.variable("queue") != null
                && step.variable("visited").items().equals(List.of("\"A\"", "\"B\"", "\"C\""))
                && step.variable("queue").items().equals(List.of("\"B\""))), "Moment aus der Skizze fehlt");
        check(bfs.steps().stream().anyMatch(step -> step.callStack().size() == 2), "Aufrufstapel fehlt");

        var dfs = new TraceRunner().run(Examples.DFS.source(), "Main.java", GRAPH);
        check(dfs.output().lines().toList().equals(List.of(
                "Besuche A", "Besuche C", "Besuche E", "Besuche B", "Besuche D")), dfs.output());
        check(dfs.steps().stream().anyMatch(step -> step.variable("stack") != null
                && step.variable("stack").kind() == Kind.STACK
                && step.variable("stack").items().equals(List.of("\"B\"", "\"C\""))), "Stack fehlt");

        var changed = new TraceRunner().run(Examples.BFS.source().replace("queue.remove()", "((Deque<String>) queue).removeLast()"),
                "Main.java", GRAPH);
        check(changed.output().lines().toList().equals(dfs.output().lines().toList()), changed.output());

        var directed = GraphSpec.parse("S T U", "S-T U-T", "S", true);
        var custom = new TraceRunner().run(Examples.BFS.source(), "Main.java", directed);
        check(custom.output().lines().toList().equals(List.of("Besuche S", "Besuche T")), custom.output());
        check(custom.steps().getLast().graph().testedEdges().equals(java.util.Set.of("S:T")), "Richtung falsch");

        var array = new TraceRunner().run(Examples.ARRAY.source(), "Main.java", GRAPH);
        check(array.output().strip().equals("[1, 3, 5, 7]"), array.output());
        check(array.steps().stream().anyMatch(step -> step.variable("werte") != null
                && step.variable("werte").items().equals(List.of("7", "3", "5", "1"))), "Array fehlt");
        check(array.steps().stream().anyMatch(step -> step.variable("sortiert") != null
                && step.variable("sortiert").items().equals(List.of("1", "3", "5", "7"))), "Liste fehlt");

        var packaged = new TraceRunner().run("package schule;\n" + Examples.ARRAY.source().replace("class Main", "class Aufgabe"),
                "Aufgabe.java", GRAPH);
        check(packaged.output().strip().equals("[1, 3, 5, 7]"), packaged.message() + " " + packaged.output());
        var ownLessonPackage = new TraceRunner().run(
                "package codeatlas.lesson;\n" + Examples.ARRAY.source().replace("class Main", "class Aufgabe"),
                "Aufgabe.java", GRAPH);
        check(ownLessonPackage.steps().size() > 10 && ownLessonPackage.output().strip().equals("[1, 3, 5, 7]"),
                "Eigenes Paket codeatlas.lesson wird versteckt: " + ownLessonPackage.message());
        var notices = new TraceRunner().run("""
                public class Main {
                    public static void main(String[] args) {
                        System.err.println("Picked up JAVA_TOOL_OPTIONS: -Dbeispiel=1");
                        System.err.println("Eigene Fehlermeldung");
                    }
                }
                """, "Main.java", GRAPH);
        check(notices.output().strip().equals("Eigene Fehlermeldung"),
                "JVM-Hinweis oder Fehlermeldung falsch behandelt: " + notices.output());
        var invalid = new TraceRunner().run("public class Main { Fehler }", "Main.java", GRAPH);
        check(invalid.steps().isEmpty() && invalid.output().contains("Zeile 1"), invalid.output());
        var error = new TraceRunner().run("""
                public class Main {
                    public static void main(String[] args) {
                        throw new IllegalStateException("Fehler im Beispiel");
                    }
                }
                """, "Main.java", GRAPH);
        check(error.message().contains("IllegalStateException") && error.output().contains("Fehler im Beispiel"), error.message());
        var loop = new TraceRunner().run("""
                public class Main {
                    public static void main(String[] args) {
                        int zahl = 0;
                        while (true) {
                            zahl++;
                            zahl %= 5;
                        }
                    }
                }
                """, "Main.java", GRAPH);
        check(loop.steps().size() == 3000 && loop.message().contains("länger als 3000 Schritte")
                && loop.problems().size() == 1, loop.message());

        more();
        boolean duplicate = false;
        try {
            GraphSpec.parse("A B", "A-B B-A", "A", false);
        } catch (IllegalArgumentException expected) {
            duplicate = true;
        }
        check(duplicate, "Doppelte ungerichtete Kante akzeptiert");
        System.out.println("OK — BFS, DFS, Codeänderung, gerichteter Graph, Variablen, Array/Liste, Paketname, "
                + "eigenes Paket codeatlas.lesson, JVM-Hinweise, Fehler, Schrittlimit.");
    }

    private static String main(String body) {
        return "import java.util.*;\npublic class Main {\n" + body + "\n}\n";
    }

    private static codeatlas.model.Trace.Result run(String source) {
        return new TraceRunner().run(source, "Main.java", GRAPH);
    }

    private static void more() {
        // 1: args ist leer, der Graph kommt trotzdem an
        var noArgs = run(main("public static void main(String[] args) { System.out.println(args.length); }"));
        check(noArgs.output().strip().equals("0"), "args nicht leer: " + noArgs.output());

        // 2: unveränderliche Sammlungen erscheinen mit Inhalt
        var lists = run(main("""
                public static void main(String[] args) {
                    List<Integer> a = List.of(1, 2);
                    List<Integer> b = List.of(7);
                    List<Integer> c = List.copyOf(new ArrayList<>(List.of(4, 5, 6, 7)));
                    List<Integer> d = c.subList(1, 3);
                    Set<String> e = Set.of("x");
                    Set<String> f = Set.of("p", "q", "r");
                    Map<String, Integer> g = Map.of("k", 1);
                    Map<String, Integer> h = Map.of("a", 1, "b", 2);
                    List<Integer> i = Collections.unmodifiableList(new ArrayList<>(List.of(9, 8)));
                    Set<Integer> j = Collections.unmodifiableSet(new TreeSet<>(List.of(3, 1)));
                    Map<String, Integer> k = Collections.unmodifiableMap(new TreeMap<>(Map.of("z", 26)));
                    List<Integer> l = Arrays.asList(1, 2);
                    List<Integer> m = Collections.emptyList();
                    List<Integer> n = Collections.singletonList(5);
                    List<Integer> o = new ArrayList<>(List.of(1, 2, 3, 4)).subList(1, 3);
                    System.out.println(a.size() + b.size() + c.size() + d.size() + e.size() + f.size() + g.size()
                            + h.size() + i.size() + j.size() + k.size() + l.size() + m.size() + n.size() + o.size());
                }"""));
        var last = lists.steps().getLast();
        check(last.variable("a").kind() == Kind.LIST && last.variable("a").items().equals(List.of("1", "2")), "List12: " + last.variable("a"));
        check(last.variable("b").items().equals(List.of("7")), "List12 einzeln: " + last.variable("b"));
        check(last.variable("c").items().equals(List.of("4", "5", "6", "7")), "copyOf: " + last.variable("c"));
        check(last.variable("d").items().equals(List.of("5", "6")), "subList: " + last.variable("d"));
        check(last.variable("e").kind() == Kind.SET && last.variable("e").items().equals(List.of("\"x\"")), "Set12: " + last.variable("e"));
        check(last.variable("f").kind() == Kind.SET && last.variable("f").items().size() == 3, "SetN: " + last.variable("f"));
        check(last.variable("g").kind() == Kind.MAP && last.variable("g").rows().equals(List.of(List.of("\"k\"", "1"))), "Map1: " + last.variable("g"));
        check(last.variable("h").kind() == Kind.MAP && last.variable("h").rows().size() == 2, "MapN: " + last.variable("h"));
        check(last.variable("i").items().equals(List.of("9", "8")), "unmodifiableList: " + last.variable("i"));
        check(last.variable("j").kind() == Kind.SET && last.variable("j").items().equals(List.of("1", "3")), "unmodifiableSet: " + last.variable("j"));
        check(last.variable("k").kind() == Kind.MAP && last.variable("k").rows().size() == 1, "unmodifiableMap: " + last.variable("k"));
        check(last.variable("l").items().equals(List.of("1", "2")), "asList: " + last.variable("l"));
        check(last.variable("m").kind() == Kind.LIST && last.variable("m").items().isEmpty(), "emptyList: " + last.variable("m"));
        check(last.variable("n").items().equals(List.of("5")), "singletonList: " + last.variable("n"));
        check(last.variable("o").items().equals(List.of("2", "3")), "ArrayList.subList: " + last.variable("o"));

        // 3: endliche Programme brauchen das Schrittlimit nicht
        var life = run(main("""
                public static void main(String[] args) {
                    boolean[][] w = new boolean[5][5];
                    w[1][2] = true; w[2][2] = true; w[3][2] = true;
                    for (int g = 0; g < 2; g++) {
                        boolean[][] n = new boolean[5][5];
                        for (int y = 0; y < 5; y++) {
                            for (int x = 0; x < 5; x++) {
                                int c = 0;
                                for (int dy = -1; dy <= 1; dy++) {
                                    for (int dx = -1; dx <= 1; dx++) {
                                        int yy = y + dy, xx = x + dx;
                                        if ((dy != 0 || dx != 0) && yy >= 0 && yy < 5 && xx >= 0 && xx < 5 && w[yy][xx]) c++;
                                    }
                                }
                                n[y][x] = w[y][x] ? (c == 2 || c == 3) : c == 3;
                            }
                        }
                        w = n;
                        System.out.println("Generation " + (g + 1));
                    }
                }"""));
        System.out.println("Game of Life 5x5, 2 Generationen: " + life.steps().size() + " Schritte, " + life.message());
        check(life.message().endsWith("aufgezeichnet.") && life.output().contains("Generation 2"),
                "Game of Life: " + life.message() + " " + life.steps().size());
        var queens = run(main("""
                static int count = 0;
                static void place(int[] cols, int row) {
                    if (row == cols.length) { count++; return; }
                    for (int c = 0; c < cols.length; c++) {
                        boolean ok = true;
                        for (int r = 0; r < row; r++) {
                            if (cols[r] == c || Math.abs(cols[r] - c) == row - r) ok = false;
                        }
                        if (ok) { cols[row] = c; place(cols, row + 1); }
                    }
                }
                public static void main(String[] args) {
                    place(new int[5], 0);
                    System.out.println("Lösungen: " + count);
                }"""));
        System.out.println("N-Damen n=5: " + queens.steps().size() + " Schritte, " + queens.message());
        check(queens.output().strip().equals("Lösungen: 10"),
                "N-Damen: " + queens.message() + queens.output());
        var sorting = run(main("""
                public static void main(String[] args) {
                    int[] a = new int[20];
                    for (int i = 0; i < a.length; i++) a[i] = (i * 7 + 3) % 20;
                    for (int i = 0; i < a.length - 1; i++) {
                        for (int j = 0; j < a.length - 1 - i; j++) {
                            if (a[j] > a[j + 1]) { int t = a[j]; a[j] = a[j + 1]; a[j + 1] = t; }
                        }
                    }
                    System.out.println(Arrays.toString(a));
                }"""));
        System.out.println("Sortieren von 20: " + sorting.steps().size() + " Schritte, " + sorting.message());
        check(sorting.output().startsWith("[0, 1, 2"), "Sortieren: " + sorting.message() + sorting.output());
        var limited = new TraceRunner().run(codeatlas.trace.RunRequest.single(Examples.BFS.source(), "Main.java", GRAPH)
                .withLimits(10, 0));
        check(limited.steps().size() == 10 && limited.message().contains("länger als 10 Schritte"), limited.message());

        // 4: Ausgabe wächst Schritt für Schritt
        var growing = run(main("""
                public static void main(String[] args) {
                    System.out.println("eins");
                    System.out.println("zwei");
                    System.out.println("drei");
                }"""));
        check(growing.steps().size() == 4, "Schritte: " + growing.steps().size());
        check(growing.outputUpTo(0).isEmpty() && growing.outputUpTo(1).equals("eins\n")
                && growing.outputUpTo(2).equals("eins\nzwei\n") && growing.outputUpTo(3).equals("eins\nzwei\ndrei\n"),
                "outputUpTo: [" + growing.outputUpTo(0) + "|" + growing.outputUpTo(1) + "|" + growing.outputUpTo(2) + "]");

        // 5: this-Felder und statische Felder
        var fields = run("""
                public class Main {
                    static int zaehler = 3;
                    int wert = 4;
                    void zeige() {
                        int lokal = 1;
                        System.out.println(lokal + wert + zaehler);
                    }
                    public static void main(String[] args) { new Main().zeige(); }
                }
                """);
        var inside = fields.steps().stream().filter(step -> step.method().equals("zeige")).reduce((a, b) -> b).orElseThrow();
        var seen = inside.visibleVariables().stream().map(codeatlas.model.Trace.Variable::name).toList();
        check(seen.contains("lokal") && seen.contains("this.wert"), "this-Feld fehlt: " + seen);

        // 6: Konstruktor, Einzahl
        var constructor = run("""
                public class Main {
                    int x;
                    Main() { x = 1; }
                    public static void main(String[] args) { new Main(); }
                }
                """);
        check(constructor.steps().stream().anyMatch(step -> step.method().equals("Konstruktor Main")
                && step.callStack().getFirst().startsWith("Konstruktor Main")), "Konstruktorname: " + constructor.steps());
        var single = run("public class Main { public static void main(String[] args) { } }");
        check(single.message().equals("1 Schritt aufgezeichnet."), single.message());

        // 7: JDK-Zeilen im Fehlertext
        var scanner = new TraceRunner().run(new codeatlas.trace.RunRequest(java.util.Map.of("Main.java", main("""
                public static void main(String[] args) {
                    Scanner s = new Scanner(System.in);
                    int zahl = s.nextInt();
                }""")), "Main.java", "", GRAPH));
        check(scanner.output().contains("NoSuchElementException") && !scanner.output().contains("Scanner.java")
                && scanner.output().contains("Main.main"), "Fehlertext: " + scanner.output());

        // B: leerer Quelltext
        for (String empty : List.of("", "   \n", "// nur Kommentar", "int x;")) {
            var result = run(empty);
            check(result.steps().isEmpty() && !result.problems().isEmpty()
                    && !result.output().contains("Could not find"), "leer [" + empty + "]: " + result.output());
        }
        check(run("").problems().getFirst().title().contains("leer"), "Text leer");

        // C: Endlosschleife in einer Zeile, endlose Rekursion, offener Thread
        long start = System.nanoTime();
        var oneLine = run(main("public static void main(String[] args) { int i = 0; while (true) { i++; } }"));
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        check(seconds < 8 && oneLine.message().contains("Zeile") && oneLine.problems().size() == 1,
                "Einzeilige Schleife: " + seconds + " s " + oneLine.message());
        start = System.nanoTime();
        var recursion = run(main("""
                static int f(int n) { return f(n + 1) + 1; }
                public static void main(String[] args) { f(0); }"""));
        seconds = (System.nanoTime() - start) / 1_000_000_000L;
        check(seconds < 8 && recursion.message().contains("Rekursion") && recursion.problems().size() == 1,
                "Rekursion: " + seconds + " s " + recursion.message());
        var thread = run(main("""
                public static void main(String[] args) {
                    new Thread(() -> { while (true) { } }).start();
                    System.out.println("fertig");
                }"""));
        check(thread.message().contains("main ist beendet") && thread.output().contains("fertig"),
                "Thread: " + thread.message());

        // A: Watchdog beendet die Ziel-JVM, wenn der Elternprozess fehlt
        try {
            var dead = new ProcessBuilder("java", "-version").redirectErrorStream(true).start();
            dead.getInputStream().readAllBytes();
            dead.waitFor();
            var dir = java.nio.file.Files.createTempDirectory("watchdog-check");
            var jar = dir.resolve("w.jar");
            var manifest = new java.util.jar.Manifest();
            manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0");
            manifest.getMainAttributes().putValue("Premain-Class", "codeatlas.trace.Watchdog");
            try (var out = new java.util.jar.JarOutputStream(java.nio.file.Files.newOutputStream(jar), manifest);
                 var in = codeatlas.trace.Watchdog.class.getResourceAsStream("Watchdog.class")) {
                out.putNextEntry(new java.util.jar.JarEntry("codeatlas/trace/Watchdog.class"));
                in.transferTo(out);
            }
            java.nio.file.Files.writeString(dir.resolve("Loop.java"),
                    "public class Loop { public static void main(String[] a) { while (true) { } } }");
            var child = new ProcessBuilder("java", "-javaagent:" + jar + "=" + dead.pid(), dir.resolve("Loop.java").toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            boolean ended = child.waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
            if (!ended) {
                child.destroyForcibly();
            }
            check(ended && child.exitValue() == 137, "Watchdog beendet die Ziel-JVM nicht");
        } catch (java.io.IOException | InterruptedException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) {
            throw new AssertionError(details);
        }
    }
}
