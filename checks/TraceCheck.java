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
        check(loop.steps().size() == 600 && loop.message().contains("Schrittlimit"), loop.message());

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

    private static void check(boolean passed, String details) {
        if (!passed) {
            throw new AssertionError(details);
        }
    }
}
