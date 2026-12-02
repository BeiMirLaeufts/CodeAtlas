import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace.Kind;
import codeatlas.model.TreeSpec;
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
        checkTrees();
        checkChildIdentity();
        System.out.println("OK — BFS, DFS, Codeänderung, gerichteter Graph, Variablen, Array/Liste, Fehler, "
                + "Schrittlimit, Binärbaum, Rekursion und eigene Baumfelder.");
    }

    private static void checkTrees() {
        var recursion = new TraceRunner().run(Examples.TREE.source(), "Main.java", GRAPH);
        check(recursion.output().strip().equals("Summe: 28"), recursion.message() + " " + recursion.output());
        var first = recursion.steps().stream().map(step -> step.tree())
                .filter(tree -> tree.nodes().size() == 7).findFirst().orElseThrow();
        check(first.visited().isEmpty(), "Die Wurzel vor dem ersten Aufruf ist noch unbesucht");
        var root = first.nodes().get(first.root());
        check(root.label().equals("4") && first.nodes().get(root.left()).label().equals("2")
                && first.nodes().get(root.right()).label().equals("6"), "Baumform stimmt nicht");
        check(recursion.steps().stream().anyMatch(step -> step.tree().stackNodes().size() == 3
                && step.callStack().getFirst().startsWith("sum(1)")
                && step.variable("node").value().startsWith("1 · #")
                && step.tree().nodes().get(step.tree().active()).label().equals("1")), "Rekursionspfad fehlt");
        check(recursion.steps().stream().anyMatch(step -> step.tree().nullActive()
                && step.callStack().getFirst().startsWith("sum(null)")), "Basisfall fehlt");
        check(recursion.steps().getLast().tree().visited().size() == 7 && first.visited().isEmpty(),
                "Besuchsstatus bleibt beim Zurückspulen nicht erhalten");

        var custom = new TraceRunner().run("""
                public class Main {
                    static class Knoten {
                        int zahl;
                        Knoten links, rechts;
                        Knoten(int zahl) { this.zahl = zahl; }
                    }
                    public static void main(String[] args) {
                        Knoten baum = new Knoten(9);
                        baum.links = baum;
                        baum.rechts = new Knoten(11);
                        ausgabe(baum.rechts);
                        baum.rechts.zahl = 12;
                        ausgabe(baum.rechts);
                    }
                    static void ausgabe(Knoten aktuell) {
                        System.out.println(aktuell.zahl);
                    }
                }
                """, "Main.java", GRAPH, new TreeSpec("baum", "links", "rechts", "zahl", "aktuell"));
        check(custom.output().lines().toList().equals(List.of("11", "12")), custom.message());
        var changed = custom.steps().stream().filter(step -> step.callStack().getFirst().startsWith("ausgabe(12)"))
                .findFirst().orElseThrow().tree();
        var changedRoot = changed.nodes().get(changed.root());
        check(changed.nodes().size() == 2 && changed.root().equals(changedRoot.left())
                && changed.nodes().get(changedRoot.right()).label().equals("12"),
                "Mutierter Knoten oder zyklische Referenz fehlt");

        var empty = new TraceRunner().run(Examples.TREE.source().replaceAll(
                "(?s)new Node\\(4,.*?;","null;"), "Main.java", GRAPH);
        check(empty.output().strip().equals("Summe: 0"), empty.output());
        check(empty.steps().stream().anyMatch(step -> step.tree().rootVisible() && step.tree().root() == null
                && step.tree().nullActive()), "Leerer Baum wird nicht von fehlender Wurzel unterschieden");
    }

    private static void checkChildIdentity() {
        var trace = new TraceRunner().run("""
                public class Main {
                    static class Node {
                        int value = 7;
                        Node left, right;
                    }
                    public static void main(String[] args) {
                        Node root = new Node();
                        root.left = new Node();
                        root.right = root.left;
                        System.out.println("geteilt");
                        root.right = new Node();
                        System.out.println("getrennt");
                    }
                }
                """, "Main.java", GRAPH);
        check(trace.output().lines().toList().equals(List.of("geteilt", "getrennt")), trace.message());
        boolean shared = false;
        boolean separatedAfterwards = false;
        for (var step : trace.steps()) {
            var tree = step.tree();
            if (tree.root() == null) continue;
            var root = tree.nodes().get(tree.root());
            if (root.left() == null || root.right() == null) continue;
            if (root.left().equals(root.right())) {
                check(tree.nodes().size() == 2, "Gemeinsames Kind erscheint doppelt");
                shared = true;
            } else if (shared) {
                check(tree.nodes().size() == 3, "Zwei gleichwertige Kindobjekte müssen getrennt erscheinen");
                separatedAfterwards = true;
            }
        }
        check(separatedAfterwards, "Wechsel vom gemeinsamen Kind zu zwei Kindern mit gleichem Wert fehlt");
    }

    private static void check(boolean passed, String details) {
        if (!passed) {
            throw new AssertionError(details);
        }
    }
}
