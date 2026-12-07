import codeatlas.model.GraphSpec;
import codeatlas.model.Problem;
import codeatlas.trace.ErrorExplainer;
import codeatlas.trace.RunRequest;
import codeatlas.trace.TraceRunner;

import java.util.LinkedHashMap;
import java.util.Map;

/** Mehrdatei-Projekte, Eingabe über System.in sowie verständliche Fehlermeldungen. */
public class ProjectCheck {
    private static final GraphSpec GRAPH = GraphSpec.sample();

    public static void main(String[] args) {
        multiFile();
        packages();
        input();
        compileErrors();
        runtimeErrors();
        limits();
        System.out.println("OK — Mehrdatei-Projekt (Schritt in andere Datei, Pakete, Main wählbar), Eingabe über Scanner, "
                + "Compilerfehler mit Datei/Zeile, Laufzeitfehler mit Erklärung, Endlosschleife und Rekursion.");
    }

    private static void multiFile() {
        var files = new LinkedHashMap<String, String>();
        files.put("Main.java", """
                public class Main {
                    public static void main(String[] args) {
                        Konto konto = new Konto(100);
                        konto.einzahlen(50);
                        System.out.println(konto.stand());
                    }
                }
                """);
        files.put("Konto.java", """
                public class Konto {
                    private int stand;
                    Konto(int start) {
                        stand = start;
                    }
                    void einzahlen(int betrag) {
                        stand = stand + betrag;
                    }
                    int stand() {
                        return stand;
                    }
                }
                """);
        var result = new TraceRunner().run(new RunRequest(files, "Main.java", "", GRAPH));
        check(result.output().strip().equals("150"), result.message() + " | " + result.output());
        check(result.steps().stream().anyMatch(step -> step.file().equals("Main.java")), "Schritte in Main.java fehlen");
        check(result.steps().stream().anyMatch(step -> step.file().equals("Konto.java") && step.line() == 7),
                "Kein Schritt in Konto.java Zeile 7 (Schritt in Methode einer anderen Datei)");
        check(result.steps().stream().anyMatch(step -> step.callStack().size() == 2
                && step.callStack().getFirst().startsWith("Konto.")), "Aufrufstapel ohne Klassennamen: " + result.steps().getLast());
        check(result.problems().isEmpty(), result.problems().toString());

        var other = new LinkedHashMap<String, String>();
        other.put("Alt.java", "public class Alt { public static void main(String[] a) { System.out.println(\"anderes Main\"); } }");
        other.putAll(files);
        var chosen = new TraceRunner().run(new RunRequest(other, "Alt.java", "", GRAPH));
        check(chosen.output().strip().equals("anderes Main"), "Main-Datei nicht wählbar: " + chosen.output());
    }

    private static void packages() {
        var files = new LinkedHashMap<String, String>();
        files.put("schule/Start.java", """
                package schule;
                import schule.modell.Hilfe;
                public class Start {
                    public static void main(String[] args) {
                        System.out.println(Hilfe.verdoppeln(21));
                    }
                }
                """);
        files.put("schule/modell/Hilfe.java", """
                package schule.modell;
                public class Hilfe {
                    public static int verdoppeln(int x) {
                        return x * 2;
                    }
                }
                """);
        var result = new TraceRunner().run(new RunRequest(files, "schule/Start.java", "", GRAPH));
        check(result.output().strip().equals("42"), result.message() + result.output());
        check(result.steps().stream().anyMatch(step -> step.file().equals("schule/modell/Hilfe.java")),
                "Datei in Unterpaket nicht zugeordnet");
    }

    private static void input() {
        String program = """
                import java.util.Scanner;
                public class Main {
                    public static void main(String[] args) {
                        Scanner scanner = new Scanner(System.in);
                        int a = scanner.nextInt();
                        int b = scanner.nextInt();
                        System.out.println("Summe: " + (a + b));
                    }
                }
                """;
        var result = new TraceRunner().run(new RunRequest(Map.of("Main.java", program), "Main.java", "3\n4", GRAPH));
        check(result.output().strip().equals("Summe: 7"), result.message() + " | " + result.output());
        check(result.steps().stream().anyMatch(step -> step.variable("b") != null && step.variable("b").value().equals("4")),
                "Eingabe nicht in der Aufzeichnung");

        var missing = new TraceRunner().run(new RunRequest(Map.of("Main.java", program), "Main.java", "5", GRAPH));
        check(missing.problems().size() == 1 && missing.problems().getFirst().line() == 6
                && missing.problems().getFirst().explanation().contains("Eingabe"),
                "Fehlende Eingabe nicht erklärt: " + missing.problems());
    }

    private static void compileErrors() {
        var files = new LinkedHashMap<String, String>();
        files.put("Main.java", "public class Main {\n    public static void main(String[] args) {\n        Hilfe.los();\n    }\n}\n");
        files.put("Hilfe.java", "public class Hilfe {\n    static void los() {\n        int x = \"text\";\n        System.out.println(y)\n    }\n}\n");
        var result = new TraceRunner().run(new RunRequest(files, "Main.java", "", GRAPH));
        check(result.steps().isEmpty() && !result.problems().isEmpty(), "Compilerfehler nicht gemeldet");
        check(result.problems().stream().allMatch(p -> p.kind() == Problem.Kind.COMPILE && p.file().equals("Hilfe.java")
                && p.line() > 0 && !p.explanation().isEmpty()), result.problems().toString());
        check(result.problems().stream().anyMatch(p -> p.line() == 4 || p.line() == 3), "Zeile fehlt: " + result.problems());
        check(result.output().contains("Hilfe.java"), "Datei fehlt in der Fehlerausgabe: " + result.output());

        var undefined = new TraceRunner().run(RunRequest.single(
                "public class Main {\n    public static void main(String[] args) {\n        int x = y + 1;\n    }\n}\n",
                "Main.java", GRAPH));
        var p = undefined.problems().getFirst();
        check(p.line() == 3 && p.explanation().contains("Tippfehler"), p.toString());
        check(ErrorExplainer.compile("compiler.err.expected", "';' erwartet").contains("Semikolon"), "Semikolon-Erklärung");
        check(ErrorExplainer.compile("compiler.err.premature.eof", "").contains("}"), "EOF-Erklärung");
    }

    private static void runtimeErrors() {
        check(explained("String s = null;\n        System.out.println(s.length());", "null", 4), "NullPointerException");
        check(explained("int[] feld = new int[3];\n        feld[3] = 1;", "Position 3", 4), "ArrayIndexOutOfBounds");
        check(explained("int x = 0;\n        System.out.println(5 / x);", "durch 0", 4), "ArithmeticException");
        check(explained("int n = Integer.parseInt(\"abc\");", "abc", 3), "NumberFormatException");
        check(explained("Object o = \"text\";\n        Integer i = (Integer) o;", "Cast", 4), "ClassCastException");
        check(explained("java.util.List<Integer> l = new java.util.ArrayList<>();\n        l.get(2);", "Liste", 4),
                "IndexOutOfBounds");

        var recursion = new TraceRunner().run(RunRequest.single("""
                public class Main {
                    static int f(int n) {
                        return f(n + 1);
                    }
                    public static void main(String[] args) {
                        f(1);
                    }
                }
                """, "Main.java", GRAPH));
        check(recursion.problems().size() == 1 && recursion.problems().getFirst().line() == 3
                && recursion.problems().getFirst().explanation().contains("Rekursion"),
                "StackOverflow/Rekursion nicht erklärt: " + recursion.message() + recursion.problems());
        var overflow = ErrorExplainer.runtime("java.lang.StackOverflowError", "", "Main.java", 3);
        check(overflow.explanation().contains("Rekursion"), "StackOverflowError-Text");
    }

    /** Führt Code in main aus und prüft Typ, Zeile und ein Stichwort der Erklärung. */
    private static boolean explained(String body, String keyword, int line) {
        String source = "public class Main {\n    public static void main(String[] args) {\n        " + body + "\n    }\n}\n";
        var result = new TraceRunner().run(RunRequest.single(source, "Main.java", GRAPH));
        if (result.problems().size() != 1) throw new AssertionError(body + " -> " + result.problems() + result.message());
        Problem problem = result.problems().getFirst();
        check(problem.kind() == Problem.Kind.RUNTIME && problem.line() == line && problem.file().equals("Main.java"),
                body + " -> " + problem);
        check(problem.explanation().contains(keyword), body + " -> " + problem.explanation());
        return true;
    }

    private static void limits() {
        var loop = new TraceRunner().run(RunRequest.single("""
                public class Main {
                    public static void main(String[] args) {
                        int i = 0;
                        while (i < 10) {
                            System.out.print("");
                        }
                    }
                }
                """, "Main.java", GRAPH));
        check(loop.problems().size() == 1 && loop.problems().getFirst().kind() == Problem.Kind.LIMIT
                && loop.problems().getFirst().explanation().contains("Endlosschleife")
                && loop.problems().getFirst().line() > 0, "Endlosschleife nicht erkannt: " + loop.problems());
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
