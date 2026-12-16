package codeatlas.ui;

import codeatlas.model.GraphDraft;
import codeatlas.model.GraphSpec;
import codeatlas.model.GraphSpec.Mode;
import codeatlas.model.Trees;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Abnahmetest Baum-Editor: Baumprüfung, Layout, Suchbaum-Operationen, Textformat und Bedienung. */
public class TreeCheck {
    private static java.awt.Component canvas;

    public static void main(String[] args) throws Exception {
        validation();
        textFormat();
        layout();
        treeEditing();
        bst();
        avl();
        heap();
        SwingUtilities.invokeAndWait(() -> {
            try {
                Theme.apply();
                ui();
                avlAndHeapUi();
                String folder = System.getProperty("codeatlas.treeShots");
                if (folder != null) screenshots(Path.of(folder));
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        System.out.println("OK — Baum-Editor (Baumprüfung, Layout, Kindreihenfolge, Suchbaum einfügen/suchen/löschen, "
                + "AVL, Rotationen, Heap/Heapsort, Textformat, Modi, Java-Code).");
    }

    private static void validation() {
        expectProblem("modus baum\nknoten A\nknoten B\nknoten C\nknoten D\nkante A B\nkante A C\nkante B D\nkante C D\n",
                "Knoten D hat zwei Eltern: B und C");
        expectProblem("modus baum\nstart A\nknoten A\nknoten B\nknoten C\nkante A C\nkante B A\n", "Wurzel A");
        expectProblem("modus baum\nknoten A\nknoten B\nknoten C\nkante B C\nkante C B\n", "Zyklus");
        String cycle = problemOf("modus baum\nknoten R\nknoten A\nknoten B\nkante A B\nkante B A\n");
        check(cycle.contains("A → B → A") || cycle.contains("B → A → B"), "Zyklus benannt: " + cycle);
        expectProblem("modus baum\nknoten A\nknoten B\nknoten C\nkante A B\n", "nicht zusammenhängend: C");
        expectProblem("modus bst\nknoten 50\nknoten 60\nkante 50 60\nkante 50 70\nknoten 70\n", "Suchbaum-Regel");
        expectProblem("modus bst\nknoten 50\nknoten X\nkante 50 X\n", "ganze Zahlen");
        // Führende Nullen führten früher zu einer NullPointerException statt einer Meldung.
        expectProblem("modus bst\nknoten 007\nknoten 3\nkante 007 3\n", "führende Nullen");
        expectProblem("modus bst\nknoten 50\nknoten 60\nkante 50 60\nkante 50 -\n", "Platzhalter");
        // Ungerichteter Graph als Baum: Kanten werden von der Wurzel weg ausgerichtet, Kreise erkannt.
        var undirected = GraphSpec.parse("A B C D", "B-A A-C C-D", "A", false);
        check(Trees.Tree.of(undirected).children("A").equals(List.of("B", "C")), "Ungerichtet ausgerichtet");
        try {
            Trees.Tree.of(GraphSpec.parse("A B C", "A-B B-C C-A", "A", false));
            throw new AssertionError("Kreis im ungerichteten Graphen nicht erkannt");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Zyklus"), expected.getMessage());
        }
        check(GraphSpec.parse("A B", "A-B", "A", true).mode() == Mode.GRAPH, "Graph bleibt Graph");
    }

    private static void textFormat() {
        // Alte Texte ohne „modus“ bleiben gültige Graphen, Kodierung unverändert.
        var old = GraphSpec.fromText("gerichtet nein\nstart A\nknoten A\nknoten B\nkante A B 3\n");
        check(old.mode() == Mode.GRAPH && !old.toText().contains("modus"), "Altes Format: " + old.toText());
        check(GraphSpec.decode(old.encode()).equals(old.withPositions(Map.of())), "Alte Kodierung");
        check(GraphSpec.decode(GraphSpec.sample().encode()).equals(GraphSpec.sample()), "Beispiel-Kodierung");

        var tree = GraphSpec.fromText("modus baum\nstart A\nknoten A\nknoten B\nknoten C\nkante A C\nkante A B\n");
        check(tree.mode() == Mode.TREE && tree.directed(), "Baum ist gerichtet");
        check(tree.toText().contains("modus baum\n") && tree.toText().indexOf("kante A C") < tree.toText().indexOf("kante A B"),
                "Kindreihenfolge im Text: " + tree.toText());
        var decoded = GraphSpec.decode(tree.encode());
        check(decoded.mode() == Mode.TREE && decoded.edges().equals(tree.edges()) && decoded.start().equals("A"),
                "Baum-Kodierung: " + decoded);

        var bst = new Trees.Bst();
        for (int v : new int[] {50, 70, 60}) bst.insert(v);
        var spec = bst.toSpec();
        check(spec.toText().contains("kante 50 -\nkante 50 70\n") && spec.toText().contains("kante 70 60\n"),
                "Platzhalter im Text: " + spec.toText());
        var back = GraphSpec.decode(spec.encode());
        check(back.mode() == Mode.BST && back.edges().equals(spec.edges()), "BST-Kodierung");
        var reread = Trees.Bst.of(GraphSpec.fromText(spec.toText()));
        check(reread.right(50) == 70 && reread.left(50) == null && reread.left(70) == 60, "BST aus Text");
        check(GraphSpec.fromText("knoten A\n", Mode.TREE).mode() == Mode.TREE, "Fallback-Modus");
        try {
            GraphSpec.fromText("modus wald\nknoten A\n");
            throw new AssertionError("Unbekannter Modus akzeptiert");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("modus"), expected.getMessage());
        }
    }

    private static void layout() {
        var random = new Random(7);
        for (int round = 0; round < 40; round++) {
            var tree = new Trees.Tree();
            var names = new ArrayList<String>();
            names.add(tree.addChild(null));
            int size = 2 + random.nextInt(GraphSpec.MAX_NODES - 1);
            while (names.size() < size) names.add(tree.addChild(names.get(random.nextInt(names.size()))));
            noOverlap(tree.toSpec(), tree);
            var bst = new Trees.Bst();
            while (bst.size() < size) {
                int value = random.nextInt(200);
                if (!bst.contains(value)) bst.insert(value);
            }
            var spec = bst.toSpec();
            var pos = spec.positions();
            for (int node : bst.preorder()) {
                Integer l = bst.left(node);
                Integer r = bst.right(node);
                if (l != null) check(pos.get("" + l).x() < pos.get("" + node).x(), "Linkes Kind links");
                if (r != null) check(pos.get("" + r).x() > pos.get("" + node).x(), "Rechtes Kind rechts");
            }
            for (String a : spec.nodes()) {
                for (String b : spec.nodes()) {
                    if (!a.equals(b)) check(distinct(pos.get(a), pos.get(b)), "BST-Überlappung " + a + "/" + b);
                }
            }
        }
        // Eltern mittig über den Kindern, Ebenen nach Tiefe.
        var tree = new Trees.Tree();
        String a = tree.addChild(null);
        String b = tree.addChild(a);
        String c = tree.addChild(a);
        var pos = tree.layout();
        check(Math.abs(pos.get(a).x() - (pos.get(b).x() + pos.get(c).x()) / 2) < 1e-9, "Mittig");
        check(pos.get(b).y() > pos.get(a).y() && pos.get(b).y() == pos.get(c).y(), "Ebenen");
    }

    private static void noOverlap(GraphSpec spec, Trees.Tree tree) {
        var pos = spec.positions();
        check(pos.size() == spec.nodes().size(), "Alle Knoten platziert");
        for (String a : spec.nodes()) {
            for (String b : spec.nodes()) {
                if (!a.equals(b)) check(distinct(pos.get(a), pos.get(b)), "Überlappung " + a + "/" + b);
            }
            for (String child : tree.children(a)) check(pos.get(child).y() > pos.get(a).y(), "Kind unter Eltern");
        }
    }

    private static boolean distinct(GraphSpec.Pos a, GraphSpec.Pos b) {
        return Math.abs(a.y() - b.y()) > 1e-9 || Math.abs(a.x() - b.x()) > 0.02;
    }

    private static void treeEditing() {
        var tree = new Trees.Tree();
        String a = tree.addChild(null);
        String b = tree.addChild(a);
        String c = tree.addChild(a);
        String d = tree.addChild(b);
        check(tree.nodes().equals(List.of("A", "B", "D", "C")), "Preorder " + tree.nodes());
        check(tree.moveChild(c, -1) && tree.children(a).equals(List.of("C", "B")), "Umordnen");
        check(!tree.moveChild(c, -1), "Rand");
        var spec = tree.toSpec();
        check(spec.edges().getFirst().to().equals("C") && spec.start().equals("A"), "Kanten in Kindreihenfolge " + spec.edges());
        check(Trees.Tree.of(spec).children("A").equals(List.of("C", "B")), "Reihenfolge bleibt erhalten");
        var shape = tree.shape();
        check(shape.nodes() == 4 && shape.height() == 2 && shape.leaves() == 2, "Kennzahlen " + shape);
        check(tree.depth(d) == 2, "Tiefe");
        tree.makeRoot(b);
        check(tree.root().equals("B") && tree.children("B").equals(List.of("D", "A")) && tree.parent("A").equals("B"),
                "Neue Wurzel " + tree.children("B"));
        tree.rename("D", "Ziel");
        check(tree.children("B").contains("Ziel"), "Umbenennen");
        check(tree.removeSubtree("A") == 2 && tree.nodes().equals(List.of("B", "Ziel")), "Teilbaum löschen " + tree.nodes());
        var full = new Trees.Tree();
        full.addChild(null);
        for (int i = 1; i < GraphSpec.MAX_NODES; i++) full.addChild("A");
        try {
            full.addChild("A");
            throw new AssertionError("Knotenlimit");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("höchstens"), expected.getMessage());
        }
    }

    private static void bst() {
        var bst = new Trees.Bst();
        check(bst.insert(50).equals(List.of(50)), "Wurzel");
        for (int v : new int[] {30, 70, 20, 40, 60, 80, 65}) bst.insert(v);
        check(bst.insert(35).equals(List.of(50, 30, 40, 35)), "Suchpfad beim Einfügen");
        check(bst.inorder().equals(List.of(20, 30, 35, 40, 50, 60, 65, 70, 80)), "Inorder sortiert");
        try {
            bst.insert(40);
            throw new AssertionError("Duplikat");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("schon"), expected.getMessage());
        }
        var search = bst.search(65);
        check(search.found() && search.path().equals(List.of(50, 70, 60, 65)), "Suchen " + search);
        check(!bst.search(66).found() && bst.search(66).path().getLast() == 65, "Nicht gefunden");
        check(bst.height() == 3 && bst.avlViolation() == null, "AVL erfüllt");
        check(bst.javaCode().contains("int[] werte = {50, 30, 70, 20, 40, 60, 80, 65, 35};")
                && bst.javaCode().contains("class Knoten") && bst.javaCode().contains("Knoten links, rechts;"),
                "Java-Code: Reihenfolge der Eingaben");

        check(bst.delete(20).contains("Blatt") && !bst.contains(20), "Blatt löschen");
        check(bst.delete(30).contains("nur ein Kind") && bst.left(50) == 40, "Ein Kind löschen");
        String two = bst.delete(50);
        check(two.contains("Nachfolger 60") && bst.root() == 60 && bst.left(70) == 65 && bst.left(60) == 40
                && bst.right(60) == 70, "Zwei Kinder (Nachfolger tiefer) " + two);
        check(bst.inorder().equals(List.of(35, 40, 60, 65, 70, 80)), "Inorder nach Löschen " + bst.inorder());
        check(bst.delete(60).contains("Nachfolger 65") && bst.root() == 65 && bst.right(65) == 70 && bst.left(70) == null,
                "Zwei Kinder (Nachfolger direkt rechts) " + bst.inorder());
        check(bst.delete(65).contains("zwei Kinder") && bst.root() == 70 && bst.right(70) == 80, "Wurzel mit Nachfolger direkt rechts");
        try {
            bst.delete(99);
            throw new AssertionError("Fehlender Wert");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("nicht im Baum"), expected.getMessage());
        }
        // Nach dem Löschen muss der Java-Code weiterhin genau diesen Baum ergeben.
        var rebuilt = new Trees.Bst();
        for (int v : bst.insertionOrder()) rebuilt.insert(v);
        check(rebuilt.preorder().equals(bst.preorder()), "Code-Reihenfolge ergibt denselben Baum");
        var single = new Trees.Bst();
        single.insert(5);
        check(single.delete(5).contains("Blatt") && single.isEmpty(), "Letzten Knoten löschen");
        single.insert(5);
        single.insert(9);
        check(single.delete(5).contains("Wurzel") && single.root() == 9, "Wurzel mit einem Kind");

        // Negative Zahlen lassen sich nicht als Knotennamen speichern: sofort ablehnen, Baum bleibt unverändert.
        var negative = new Trees.Bst();
        negative.insert(4);
        try {
            negative.insert(-5);
            throw new AssertionError("Negative Zahl angenommen");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Negative") && negative.size() == 1, expected.getMessage());
        }
        check(negative.toSpec().nodes().equals(List.of("4")), "Baum nach abgelehnter negativer Zahl gültig");

        var sorted = new Trees.Bst();
        for (int v = 1; v <= 5; v++) sorted.insert(v);
        check(sorted.height() == 4 && sorted.avlViolation() == 3, "AVL verletzt an tiefstem Knoten: " + sorted.avlViolation());
        check(sorted.balanceText().contains("verletzt an Knoten 3"), sorted.balanceText());
        check(sorted.shape().leaves() == 1, "Entartet: ein Blatt");
    }

    // ---- Oberfläche -------------------------------------------------------------------------

    private static void ui() throws Exception {
        var editor = new GraphEditor(GraphSpec.parse("A", "", "A", false));
        editor.setSize(1000, 620);
        layout(editor);
        canvas = editor.canvas();
        var answers = new java.util.ArrayDeque<String>();
        editor.prompter((title, initial) -> answers.isEmpty() ? null : answers.remove());

        // Baum-Modus: Kinder per Knopf, Doppelklick und Taste.
        editor.switchMode(Mode.TREE);
        check(editor.mode() == Mode.TREE && editor.info().contains("Wurzel A"), "Baum-Modus " + editor.info());
        editor.select("A");
        editor.addChild();
        check(editor.draft().nodes().equals(List.of("A", "B")) && "B".equals(editor.selectedNode()), "Kind per Knopf");
        editor.select("A");
        click(new Point2D.Double(canvas.getWidth() - 40, canvas.getHeight() - 40), 2);
        check(editor.draft().nodes().size() == 3 && editor.draft().hasEdge("A", "C"), "Doppelklick hängt Kind an " + editor.draft().edges());
        editor.select("B");
        ((javax.swing.JComponent) canvas).getActionMap().get("child").actionPerformed(null);
        check(editor.draft().hasEdge("B", "D"), "Einfg hängt Kind an");
        check(editor.info().contains("4 Knoten") && editor.info().contains("Höhe 2") && editor.info().contains("2 Blätter"),
                "Infozeile " + editor.info());
        check(editor.pixel("B").getX() < editor.pixel("C").getX(), "B links von C");
        editor.select("C");
        editor.moveChild(-1);
        check(editor.result().edges().getFirst().to().equals("C") && editor.pixel("C").getX() < editor.pixel("B").getX(),
                "Umordnen ändert Kanten und Layout " + editor.result().edges());
        check(editor.textArea().getText().startsWith("# CodeAtlas-Graph\nmodus baum\n"), editor.textArea().getText());

        // Baum erhalten: Umschalt+Ziehen legt keine Kante an.
        int edges = editor.draft().edges().size();
        mouse(MouseEvent.MOUSE_PRESSED, editor.pixel("D"), InputEvent.SHIFT_DOWN_MASK, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, editor.pixel("C"), InputEvent.SHIFT_DOWN_MASK, 0);
        mouse(MouseEvent.MOUSE_RELEASED, editor.pixel("C"), InputEvent.SHIFT_DOWN_MASK, 1);
        check(editor.draft().edges().size() == edges, "Keine freie Kante im Baum-Modus");

        editor.select("B");
        editor.deleteSelected();
        check(editor.draft().nodes().equals(List.of("A", "C")), "Teilbaum löschen " + editor.draft().nodes());
        editor.undo();
        check(editor.draft().nodes().size() == 4 && editor.mode() == Mode.TREE, "Rückgängig");

        // Import eines Nicht-Baums
        editor.textArea().setText("knoten A\nknoten B\nknoten C\nknoten D\nkante A B\nkante A C\nkante B D\nkante C D\n");
        editor.applyText();
        check(editor.message().contains("Knoten D hat zwei Eltern: B und C") && editor.draft().nodes().size() == 4,
                "Meldung bei Nicht-Baum: " + editor.message());
        // Graph-Modus mit Kreis → Baum-Modus abgelehnt
        editor.switchMode(Mode.GRAPH);
        editor.textArea().setText("knoten A\nknoten B\nknoten C\nkante A B\nkante B C\nkante C A\n");
        editor.applyText();
        editor.switchMode(Mode.TREE);
        check(editor.mode() == Mode.GRAPH && editor.message().contains("kein Baum") && editor.message().contains("Zyklus"),
                "Kreis verhindert Baum-Modus: " + editor.message());

        // Suchbaum
        editor.switchMode(Mode.BST);
        check(editor.mode() == Mode.BST && editor.draft().nodes().isEmpty(), "Leerer Suchbaum");
        editor.valueField().setText("50 30 70 20 40");
        editor.insertValues();
        check(editor.result().mode() == Mode.BST && editor.draft().nodes().size() == 5, "Einfügen " + editor.draft().nodes());
        check(editor.highlight().equals(List.of("50", "30", "40")), "Suchpfad hervorgehoben " + editor.highlight());
        editor.valueField().setText("30 99");
        editor.insertValues();
        check(editor.message().contains("schon im Baum") && editor.draft().nodes().contains("99"), "Duplikat gemeldet " + editor.message());
        editor.valueField().setText("45");
        editor.searchValue();
        check(editor.message().contains("nicht gefunden") && editor.message().contains("rechtes Kind von 40"), editor.message());
        editor.valueField().setText("30");
        editor.deleteValues();
        check(editor.message().contains("zwei Kinder") && editor.message().contains("40"), "Löschen erklärt " + editor.message());
        check(editor.info().contains("ausgeglichen?"), "AVL-Infozeile " + editor.info());
        editor.degenerateTree();
        check(editor.info().contains("verletzt"), "Entartet " + editor.info());
        editor.clearBst();
        check(editor.draft().nodes().isEmpty(), "Leeren");
        editor.valueField().setText("x");
        editor.insertValues();
        check(editor.message().contains("keine ganze Zahl"), editor.message());
        editor.valueField().setText("-5 8");
        editor.insertValues();
        check(editor.message().contains("Negative") && editor.draft().nodes().equals(List.of("8")),
                "Negative Zahl gemeldet, 8 eingefügt " + editor.message() + " " + editor.draft().nodes());
        editor.clearBst();
        editor.valueField().setText("50 30 70 60");
        editor.insertValues();
        var taken = new ArrayList<String>();
        editor.codeSink(code -> taken.add(code));
        editor.transferCode();
        check(taken.size() == 1 && taken.getFirst().contains("{50, 30, 70, 60}") && editor.message().contains("übernommen"),
                "Als Java-Code übernehmen " + editor.message());
        // Der übernommene Code muss kompilieren und im Tracer laufen (Werte sortiert ausgeben).
        var traced = new codeatlas.trace.TraceRunner().run(taken.getFirst(), "Main.java", editor.result());
        check(traced.output().strip().equals("30 50 60 70") && !traced.steps().isEmpty(),
                "Übernommener Code läuft: " + traced.message() + " / " + traced.output());
        editor.codeSink(code -> false);
        editor.transferCode();
        check(editor.message().contains("nicht ersetzt"), "Abgelehnt " + editor.message());
        check(Trees.Bst.of(editor.result()).left(50) == 30, "Ergebnis ist Suchbaum");

        // Zurück in den Graph-Modus: Platzhalter verschwinden, Graph bleibt gültig.
        editor.switchMode(Mode.GRAPH);
        check(editor.result().mode() == Mode.GRAPH && editor.result().edges().stream()
                .noneMatch(edge -> edge.to().equals(GraphSpec.PLACEHOLDER)), "Graph-Modus ohne Platzhalter");

        // Laden eines gespeicherten Suchbaums mit Platzhalter.
        var loaded = new GraphEditor(GraphSpec.fromText("modus bst\nknoten 50\nknoten 70\nkante 50 -\nkante 50 70\n"));
        check(loaded.mode() == Mode.BST && loaded.bst().right(50) == 70, "BST laden");
        check(GraphDraft.of(loaded.result()).mode() == Mode.BST, "Draft behält Modus");
        render(loaded, 900, 520);

        // Echte Werkbank: Code übernehmen ersetzt den Editorinhalt.
        var bench = new Workbench();
        check(bench.takeTreeCode(taken.getFirst()), "Werkbank übernimmt Code");
    }

    private static void avl() {
        // Die vier Grundfälle
        String[][] cases = {{"30 20 10", "RECHTS", "20"}, {"10 20 30", "LINKS", "20"},
                {"30 10 20", "LINKS_RECHTS", "20"}, {"10 30 20", "RECHTS_LINKS", "20"}};
        for (String[] c : cases) {
            var bst = new Trees.Bst();
            for (String v : c[0].split(" ")) bst.insert(Integer.parseInt(v));
            check(bst.plannedRotation() == Trees.Bst.Rotation.valueOf(c[1]), "Fall " + c[0] + ": " + bst.plannedRotation());
            check(bst.plannedText().contains("Balancefaktor"), bst.plannedText());
            var steps = bst.rebalance();
            boolean dbl = c[1].contains("_");
            check(steps.size() == (dbl ? 2 : 1) && steps.getFirst().firstHalf() == dbl, "Schritte " + c[0] + ": " + steps);
            check(bst.root() == Integer.parseInt(c[2]) && bst.left(20) == 10 && bst.right(20) == 30, "Ergebnis " + c[0] + " " + bst.preorder());
            check(bst.avlViolation() == null && bst.balance(20) == 0, "ausgeglichen " + c[0]);
        }
        // Rotation tiefer im Baum hängt korrekt am Elternknoten
        var deep = new Trees.Bst();
        for (int v : new int[] {50, 30, 70, 80, 90}) deep.insert(v);
        check(deep.avlViolation() == 70, "Verletzung bei 70");
        deep.rebalance();
        check(deep.right(50) == 80 && deep.left(80) == 70 && deep.right(80) == 90, "Teilbaum rotiert " + deep.preorder());
        // Zufallsfolgen: BST- und AVL-Invariante nach jedem Einfügen und Löschen
        var random = new Random(7);
        for (int round = 0; round < 300; round++) {
            var bst = new Trees.Bst();
            var present = new java.util.TreeSet<Integer>();
            for (int i = 0; i < 30; i++) {
                int v = random.nextInt(60);
                if (present.contains(v)) {
                    bst.deleteAvl(v);
                    present.remove(v);
                } else if (present.size() < GraphSpec.MAX_NODES - 1) {
                    bst.insertAvl(v);
                    present.add(v);
                }
                if (!bst.inorder().equals(new ArrayList<>(present)) || bst.avlViolation() != null) {
                    throw new AssertionError("Invariante verletzt in Runde " + round + ": " + bst.preorder());
                }
                for (int node : bst.preorder()) {
                    if (Math.abs(bst.balance(node)) > 1) throw new AssertionError("Balancefaktor " + node);
                }
                if (!bst.isEmpty()) {
                    // Höhe eines AVL-Baums: höchstens etwa 1,44·log₂(n+2)
                    check(bst.height() <= 1.45 * Math.log(bst.size() + 2) / Math.log(2), "AVL-Höhe " + bst.height() + " bei " + bst.size());
                    Trees.Bst.of(bst.toSpec());
                }
            }
        }
        check(true, "Zufallsfolgen AVL");
        // Sortiertes Einfügen bleibt flach
        var sorted = new Trees.Bst();
        for (int v = 1; v <= 15; v++) sorted.insertAvl(v);
        check(sorted.height() == 3 && sorted.root() == 8, "1..15 sortiert ergibt vollen Baum: " + sorted.height());
        try {
            new Trees.Bst().rotateLeft(5);
            throw new AssertionError("Rotation ohne Kind");
        } catch (IllegalArgumentException expected) {
            check(true, "Rotation ohne Kind abgelehnt");
        }
    }

    private static void heap() {
        var heap = new codeatlas.model.BinaryHeap(true);
        var random = new Random(11);
        for (int i = 0; i < 25; i++) {
            var steps = heap.insert(random.nextInt(100));
            check(heap.isHeap() && !steps.isEmpty(), "Max-Heap nach Einfügen");
            for (var s : steps) check(s.array().length == heap.size(), "Schrittarray vollständig");
        }
        var removed = new ArrayList<Integer>();
        while (!heap.isEmpty()) {
            int top = heap.array()[0];
            int max = java.util.Arrays.stream(heap.array()).max().getAsInt();
            check(top == max, "Wurzel ist Maximum");
            heap.removeTop();
            removed.add(top);
            check(heap.isHeap(), "Heap nach Entfernen");
        }
        for (int i = 1; i < removed.size(); i++) check(removed.get(i - 1) >= removed.get(i), "absteigend entnommen");
        var min = new codeatlas.model.BinaryHeap(false);
        for (int v : new int[] {5, 3, 8, 1, 9, 2}) min.insert(v);
        check(min.isHeap() && min.array()[0] == 1, "Min-Heap");
        var hoch = new codeatlas.model.BinaryHeap(true);
        for (int v : new int[] {10, 20}) hoch.insert(v);
        var up = hoch.insert(30);
        check(up.stream().anyMatch(s -> s.swapped()) && up.getLast().text().contains("Wurzel"), "Hochsickern erklärt " + up.getLast().text());
        var swap = min.setMax(true);
        check(min.isHeap() && min.isMax() && min.array()[0] == 9 && !swap.isEmpty(), "Umschalten auf Max-Heap");
        for (int round = 0; round < 200; round++) {
            int[] input = random.ints(random.nextInt(20) + 1, 0, 50).toArray();
            for (boolean maxHeap : new boolean[] {true, false}) {
                var steps = codeatlas.model.BinaryHeap.heapsort(input, maxHeap);
                int[] result = steps.getLast().array();
                int[] expected = input.clone();
                java.util.Arrays.sort(expected);
                if (!maxHeap) for (int i = 0; i < expected.length / 2; i++) {
                    int t = expected[i];
                    expected[i] = expected[expected.length - 1 - i];
                    expected[expected.length - 1 - i] = t;
                }
                if (!java.util.Arrays.equals(result, expected)) throw new AssertionError("Heapsort " + java.util.Arrays.toString(input));
                for (var s : steps) {
                    if (s.heapSize() > 0 && !codeatlas.model.BinaryHeap.isHeap(s.array(), s.heapSize(), maxHeap)
                            && !s.text().contains("aufbauen") && !s.text().contains("Versickern") && !s.text().contains("tauscht")
                            && !s.text().contains("Heapsort")) {
                        throw new AssertionError("Heap-Bereich verletzt: " + s.text());
                    }
                }
            }
        }
        check(true, "Heapsort-Zufallsfolgen");
        String code = codeatlas.model.BinaryHeap.javaCode(new int[] {5, 2, 9, 1});
        var traced = new codeatlas.trace.TraceRunner().run(code, "Main.java", GraphSpec.parse("A", "", "A", false));
        check(traced.output().strip().equals("1 2 5 9"), "Heapsort-Programm läuft: " + traced.message() + " / " + traced.output());
    }

    private static void avlAndHeapUi() throws Exception {
        var editor = new GraphEditor(GraphSpec.parse("A", "", "A", false));
        editor.setSize(1000, 620);
        layout(editor);
        editor.switchMode(Mode.BST);
        editor.setAvl(true);
        editor.valueField().setText("10 20 30 25 27");
        editor.insertValues();
        check(editor.avlPending() && editor.message().contains("Linksrotation um 10"), "AVL wartet auf Rotation: " + editor.message());
        check(editor.bst().root() == 10, "noch nicht rotiert");
        editor.avlStep();
        check(editor.bst().root() == 20 && editor.bst().avlViolation() == null || editor.avlPending(), "nach Rotation " + editor.bst().preorder());
        int guard = 0;
        while (editor.avlPending() && guard++ < 10) editor.avlStep();
        check(!editor.avlPending() && editor.bst().avlViolation() == null && editor.message().contains("AVL-ausgeglichen"),
                "fertig: " + editor.message());
        check(editor.bst().inorder().equals(List.of(10, 20, 25, 27, 30)), "Werte erhalten " + editor.bst().inorder());
        Trees.Bst.of(editor.result());
        render(editor, 1000, 620);
        editor.valueField().setText("10");
        editor.deleteValues();
        while (editor.avlPending()) editor.avlStep();
        check(!editor.bst().contains(10) && editor.bst().avlViolation() == null, "AVL-Löschen " + editor.bst().preorder());
        editor.undo();
        check(editor.bst().contains(10), "Rückgängig nach AVL-Löschen");
        editor.degenerateTree();
        while (editor.avlPending()) editor.avlStep();
        check(editor.bst().size() == 8 && editor.bst().height() == 3, "Sortiert eingefügt bleibt im AVL-Modus flach: " + editor.bst().height());
        // Rechts-Links-Fall in Teilschritten
        editor.clearBst();
        editor.valueField().setText("10 30 20");
        editor.insertValues();
        check(editor.message().contains("Rechts-Links"), editor.message());
        editor.avlStep();
        check(editor.message().contains("Teil 1") && editor.bst().right(10) == 20, "Teil 1: " + editor.message());
        editor.avlStep();
        check(editor.bst().root() == 20 && !editor.avlPending(), "Teil 2");

        var heap = new HeapPanel(null);
        heap.setSize(860, 600);
        layout(heap);
        heap.valueField().setText("40 10 70 30 90");
        heap.insertValues();
        check(heap.heap().array()[0] == 90 && heap.heap().isHeap(), "Heap-Panel einfügen");
        heap.timeline().go(heap.timeline().last());
        check(heap.statusText().contains("/"), heap.statusText());
        render(heap, 860, 600);
        heap.removeTop();
        check(heap.heap().array()[0] == 70, "Maximum entfernt");
        heap.heapsort();
        heap.timeline().go(heap.timeline().last());
        check(heap.statusText().contains("aufsteigend sortiert"), heap.statusText());
        heap.useMin();
        check(heap.heap().array()[0] == 10 && !heap.heap().isMax(), "Min-Heap umgeschaltet");
        var taken = new ArrayList<String>();
        var withSink = new HeapPanel(code -> taken.add(code));
        withSink.valueField().setText("3 1 2");
        withSink.insertValues();
        withSink.transferCode();
        check(taken.size() == 1 && taken.getFirst().contains("heapsort(werte)"), "Heapsort-Code übernommen");
    }

    private static BufferedImage render(Component component, int width, int height) {
        component.setSize(width, height);
        layout((Container) component);
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        component.printAll(g);
        g.dispose();
        return image;
    }

    private static void screenshots(Path folder) throws Exception {
        Files.createDirectories(folder);
        for (boolean light : new boolean[] {true, false}) {
            Theme.useLight(light, null);
            var tree = new GraphEditor(GraphSpec.fromText("modus baum\nstart A\nknoten A\nknoten B\nknoten C\nknoten D\n"
                    + "knoten E\nknoten F\nknoten G\nkante A B\nkante A C\nkante A D\nkante B E\nkante B F\nkante D G\n"));
            tree.setBorder(Theme.padding(12, 12, 12));
            tree.select("B");
            tree.setSize(1100, 640);
            layout(tree);
            tree.select("B");
            javax.imageio.ImageIO.write(render(tree, 1100, 640), "png",
                    folder.resolve("baum-" + (light ? "hell" : "dunkel") + ".png").toFile());
            var bst = new GraphEditor(GraphSpec.parse("A", "", "A", false));
            bst.setBorder(Theme.padding(12, 12, 12));
            bst.switchMode(Mode.BST);
            bst.valueField().setText("50 30 70 20 40 80 75 35");
            bst.insertValues();
            bst.valueField().setText("45");
            bst.searchValue();
            bst.finishAnimation();
            javax.imageio.ImageIO.write(render(bst, 1100, 640), "png",
                    folder.resolve("bst-" + (light ? "hell" : "dunkel") + ".png").toFile());
            var avl = new GraphEditor(GraphSpec.parse("A", "", "A", false));
            avl.setBorder(Theme.padding(12, 12, 12));
            avl.switchMode(Mode.BST);
            avl.setAvl(true);
            avl.valueField().setText("50 30 70 20 40 35");
            avl.insertValues();
            javax.imageio.ImageIO.write(render(avl, 1100, 640), "png",
                    folder.resolve("avl-" + (light ? "hell" : "dunkel") + ".png").toFile());
            var heap = new HeapPanel(null);
            heap.valueField().setText("40 10 70 30 90 20 60");
            heap.insertValues();
            heap.heapsort();
            heap.timeline().go(9);
            javax.imageio.ImageIO.write(render(heap, 900, 600), "png",
                    folder.resolve("heap-" + (light ? "hell" : "dunkel") + ".png").toFile());
        }
    }

    // ---- Hilfen -------------------------------------------------------------------------

    private static String problemOf(String text) {
        try {
            GraphSpec.fromText(text);
        } catch (IllegalArgumentException expected) {
            return expected.getMessage();
        }
        throw new AssertionError("Kein Fehler für: " + text);
    }

    private static void expectProblem(String text, String part) {
        String message = problemOf(text);
        check(message.contains(part), "Erwartet „" + part + "“, erhalten: " + message);
    }

    private static void click(Point2D point, int count) {
        for (int i = 1; i <= count; i++) {
            mouse(MouseEvent.MOUSE_PRESSED, point, 0, i);
            mouse(MouseEvent.MOUSE_RELEASED, point, 0, i);
            mouse(MouseEvent.MOUSE_CLICKED, point, 0, i);
        }
    }

    private static void mouse(int id, Point2D point, int modifiers, int clicks) {
        int button = id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1;
        int mods = modifiers | (id == MouseEvent.MOUSE_DRAGGED || id == MouseEvent.MOUSE_PRESSED
                ? InputEvent.BUTTON1_DOWN_MASK : 0);
        canvas.dispatchEvent(new MouseEvent(canvas, id, System.currentTimeMillis(), mods,
                (int) Math.round(point.getX()), (int) Math.round(point.getY()), clicks, false, button));
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layout(container);
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
