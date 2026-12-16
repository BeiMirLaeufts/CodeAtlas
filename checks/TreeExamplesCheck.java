import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.GraphSpec.Mode;
import codeatlas.trace.TraceRunner;

import java.util.List;

/** Abnahmetests Bäume: Textformat (modus, Platzhalter „-“) und echte Läufe der Baum-Beispiele. */
public class TreeExamplesCheck {
    // Zweiter, selbst gebauter Baum (ungleichmäßig tief).
    private static final String OWN = """
            modus baum
            start R
            knoten R
            knoten X
            knoten Y
            knoten Z
            knoten W
            kante R X
            kante R Y
            kante X Z
            kante Z W
            """;

    public static void main(String[] args) {
        format();
        apiProgram();
        examples();
        groups();
        System.out.println("OK — Baum-Textformat (modus, Platzhalter, Rückwärtskompatibilität), Graph.root/children/"
                + "left/right/isTree, Preorder, Inorder, Postorder, Ebenen-Breitensuche, Höhe für zwei Bäume "
                + "und umgeordnete Kinder.");
    }

    /** Jedes Beispiel gehört zu einem Thema des Beispielmenüs, kein Thema bleibt leer. */
    private static void groups() {
        for (Examples example : Examples.values()) {
            check(Examples.GROUPS.contains(example.group()), "Unbekanntes Thema: " + example.group());
        }
        for (String group : Examples.GROUPS) {
            check(java.util.Arrays.stream(Examples.values()).anyMatch(e -> e.group().equals(group)), "Leeres Thema " + group);
        }
        check(Examples.TREE.group().equals("Bäume") && Examples.INORDER.group().equals("Bäume"), "Baum-Beispiele gruppiert");
    }

    private static void format() {
        var bst = Examples.INORDER.graph();
        check(bst.mode() == Mode.BST, "Modus bst nicht gelesen");
        check(bst.leftGaps().equals(List.of("10")), "Platzhalter: " + bst.leftGaps());
        check(!bst.nodes().contains("-") && bst.edges().stream().noneMatch(e -> e.to().equals("-")),
                "Platzhalter wurde zum Knoten oder zur Kante");
        check(bst.directed(), "Baum muss gerichtet sein");
        String text = bst.toText();
        check(text.contains("modus bst\n") && text.contains("kante 10 -\nkante 10 14\n"), text);
        check(GraphSpec.fromText(text).equals(bst), "Textformat verliert Baumdaten");
        check(GraphSpec.decode(bst.encode()).equals(bst), "Kodierung verliert Baumdaten");
        // Stabile Kantenreihenfolge.
        var own = GraphSpec.fromText(OWN);
        check(own.edgeText().equals("R-X R-Y X-Z Z-W"), own.edgeText());
        check(GraphSpec.fromText(swapped(OWN)).edgeText().equals("R-Y R-X X-Z Z-W"), "Reihenfolge nach Umordnen");
        // Rückwärtskompatibel: alte Dateien ohne modus sind Graphen.
        var old = GraphSpec.fromText("gerichtet nein\nstart A\nknoten A\nknoten B\nkante A B\n");
        check(old.mode() == Mode.GRAPH && old.leftGaps().isEmpty() && !old.toText().contains("modus"), "Altformat");
        var plain = GraphSpec.parse("A B C", "A-B:7 B-C", "A", true);
        check(GraphSpec.decode(plain.encode()).equals(plain), "Altkodierung");
        check(GraphSpec.fromText("modus BAUM\nknoten A\n").mode() == Mode.TREE, "Groß-/Kleinschreibung");
        expectFailure(() -> GraphSpec.fromText("knoten A\nknoten B\nkante A -\nkante A B\n"), "bst", "Platzhalter ohne bst");
        expectFailure(() -> GraphSpec.fromText("modus bst\nknoten A\nknoten B\nkante A B\nkante A -\n"), "vor den Kindern",
                "Platzhalter nach dem Kind");
        expectFailure(() -> GraphSpec.fromText("modus wald\nknoten A\n"), "modus", "Unbekannter Modus");
        check(bst.withMode(Mode.GRAPH).leftGaps().isEmpty(), "withMode verwirft Platzhalter");
    }

    private static void apiProgram() {
        String source = """
                import codeatlas.lesson.Graph;
                import codeatlas.lesson.Lesson;

                public class Main {
                    public static void main(String[] args) {
                        Graph g = Lesson.graph(args);
                        System.out.println(g.root() + " " + g.children("8") + " " + g.left("10") + " " + g.right("10")
                                + " " + g.left("1") + " " + g.isTree() + " " + g.neighbors("8"));
                    }
                }
                """;
        String out = run(source, Examples.INORDER.graph());
        check(out.equals("8 [3, 10] null 14 null true [3, 10]"), out);
        String cyc = run(source.replace("\"8\"", "\"A\"").replace("\"10\"", "\"B\"").replace("\"1\"", "\"C\""),
                GraphSpec.parse("A B C", "A-B B-C C-A", "A", true));
        check(cyc.endsWith("false [B]"), "Kreis ist kein Baum: " + cyc);
    }

    private static void examples() {
        var tree = Examples.PREORDER.graph();
        var own = GraphSpec.fromText(OWN);
        var ownSwapped = GraphSpec.fromText(swapped(OWN));
        expectVisits(Examples.PREORDER, tree, "A B E F C D G");
        expectVisits(Examples.PREORDER, own, "R X Z W Y");
        expectVisits(Examples.PREORDER, ownSwapped, "R Y X Z W");
        expectVisits(Examples.POSTORDER, tree, "E F B C G D A");
        expectVisits(Examples.POSTORDER, own, "W Z X Y R");
        expectVisits(Examples.POSTORDER, ownSwapped, "Y W Z X R");
        expectVisits(Examples.LEVELORDER, tree, "A B C D E F G");
        expectVisits(Examples.LEVELORDER, own, "R X Y Z W");
        expectVisits(Examples.LEVELORDER, ownSwapped, "R Y X Z W");
        check(run(Examples.LEVELORDER.source(), own).contains("Besuche W (Ebene 3)"), "Ebenen falsch");
        check(run(Examples.HOEHE.source(), tree).equals("Höhe: 2"), "Höhe Beispielbaum");
        check(run(Examples.HOEHE.source(), own).equals("Höhe: 3"), "Höhe eigener Baum");
        check(run(Examples.HOEHE.source(), ownSwapped).equals("Höhe: 3"), "Höhe umgeordnet");

        expectVisits(Examples.INORDER, Examples.INORDER.graph(), "1 3 4 6 7 8 10 13 14");
        // Kinder von 8 vertauscht: verletzt die Suchbaum-Regel und wird beim Einlesen abgewiesen.
        try {
            GraphSpec.fromText(Examples.INORDER.graph().toText()
                    .replace("kante 8 3\nkante 8 10\n", "kante 8 10\nkante 8 3\n"));
            check(false, "Vertauschter BST müsste abgewiesen werden");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Suchbaum-Regel"), expected.getMessage());
        }
        // Entarteter BST (nur rechte Kinder) als zweiter Baum.
        var chain = GraphSpec.fromText("""
                modus bst
                start 1
                knoten 1
                knoten 2
                knoten 3
                kante 1 -
                kante 1 2
                kante 2 -
                kante 2 3
                """);
        expectVisits(Examples.INORDER, chain, "1 2 3");
    }

    private static String swapped(String text) {
        return text.replace("kante R X\nkante R Y\n", "kante R Y\nkante R X\n");
    }

    private static void expectVisits(Examples example, GraphSpec graph, String expected) {
        String out = run(example.source(), graph);
        String visits = String.join(" ", out.lines().filter(l -> l.startsWith("Besuche "))
                .map(l -> l.split(" ")[1]).toList());
        check(visits.equals(expected), example + " auf " + graph.edgeText() + ": " + visits + " statt " + expected);
    }

    private static String run(String source, GraphSpec graph) {
        var result = new TraceRunner().run(source, "Main.java", graph);
        check(result.message().endsWith("Schritte aufgezeichnet."), result.message() + "\n" + result.output());
        return result.output().strip();
    }

    private static void expectFailure(Runnable action, String contains, String what) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains(contains)) {
                throw new AssertionError(what + ": falsche Meldung " + expected.getMessage());
            }
            return;
        }
        throw new AssertionError(what + ": keine Fehlermeldung");
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
