import codeatlas.lesson.Abitur;
import codeatlas.lesson.Examples;
import codeatlas.model.GraphRoles;
import codeatlas.model.GraphSpec;
import codeatlas.model.RoleGraph;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import codeatlas.trace.TraceRunner;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Abnahmetests NRW-Abiturklassen: Erkennung (wann werden sie dazukompiliert), Verhalten jeder Klasse gegen die
 * Schnittstellenbeschreibung samt Randfällen, und JDI-Läufe der Beispiele mit Visualisierungsdaten.
 */
public class AbiturClassesCheck {
    private static final GraphSpec GRAPH = GraphSpec.parse("A B", "A-B", "A", false);

    public static void main(String[] args) {
        detection();
        list();
        queueAndStack();
        binaryTree();
        searchTree();
        graph();
        database();
        examples();
        System.out.println("OK — NRW-Abiturklassen: Erkennung ohne Konflikt mit java.util, List/Queue/Stack/"
                + "BinaryTree/BinarySearchTree/Graph/DatabaseConnector nach Spezifikation inkl. Randfällen, "
                + "Beispiele mit Sequenzkarten, Baum, Graphansicht und Tabelle.");
    }

    private static void detection() {
        check(Abitur.needed(Map.of("Main.java", "public class Main { List<String> l = new List<>(); }"), false)
                .equals(Set.of("List")), "List ohne import wird ergänzt");
        check(Abitur.needed(Map.of("Main.java", "import java.util.*; public class Main { List<String> l = new ArrayList<>(); }"),
                false).isEmpty(), "java.util.* mit ArrayList bleibt unberührt");
        check(Abitur.needed(Map.of("Main.java", "import java.util.*; public class Main { void f(List<String> l) { l.toFirst(); } }"),
                false).contains("List"), "java.util.* mit toFirst nutzt Abitur-List");
        check(Abitur.needed(Map.of("Main.java", "import java.util.List; public class Main { List<String> l; }"),
                true).isEmpty() == false && !Abitur.needed(Map.of("Main.java",
                "import java.util.List; public class Main { List<String> l; }"), true).contains("List"),
                "Einzelimport schließt List auch bei eingeschaltetem Schalter aus");
        check(Abitur.needed(Map.of("Main.java", "public class Main {}", "List.java", "public class List {}"), true)
                .stream().noneMatch(name -> name.equals("List")), "Eigene Klasse List hat Vorrang");
        check(Abitur.needed(Map.of("Main.java", "public class Main { Graph g = new Graph(); }"), false)
                .containsAll(Set.of("Graph", "List", "Vertex", "Edge")), "Graph zieht List, Vertex, Edge nach");
        check(Abitur.needed(Map.of("Main.java", Examples.KRUSKAL.source()), false).isEmpty(),
                "Lehr-API-Beispiele (codeatlas.lesson.Graph, Graph.Edge) bleiben unberührt");
        check(Abitur.needed(Map.of("Main.java", "// List und Stack nur im Kommentar\npublic class Main {}"), false)
                .isEmpty(), "Kommentare zählen nicht");
        check(Abitur.needed(Map.of("Main.java", "public class Main {}"), true).size() == Abitur.names().size(),
                "Schalter stellt alle Klassen bereit");
        for (Examples example : Examples.values()) {
            if (!example.group().equals("NRW-Abitur")) {
                check(!Abitur.needed(Map.of("Main.java", example.source()), false).contains("List"),
                        "Beispiel " + example + " bekommt keine Abitur-List");
            }
        }
    }

    private static void list() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        List<Integer> l = new List<>();
                        p(l.isEmpty(), l.hasAccess(), l.getContent());
                        l.next(); l.remove(); l.setContent(5); l.toFirst();
                        p(l.hasAccess());
                        l.insert(1);                 // leere Liste: insert hängt an
                        l.insert(7);                 // kein aktuelles Element, nicht leer: nichts
                        l.append(3); l.append(null);
                        p(text(l));
                        l.toFirst(); l.insert(0);    // vor dem aktuellen Element
                        p(text(l), l.getContent());
                        l.toLast(); l.next();
                        p(l.hasAccess());            // hinter dem letzten: kein Zugriff
                        l.toLast(); l.remove();      // remove am Ende
                        p(text(l), l.hasAccess());
                        l.append(9); l.toLast(); p(l.getContent());
                        l.toFirst(); l.remove(); p(text(l), l.getContent());
                        l.setContent(null); l.setContent(4); p(text(l));
                        List<Integer> other = new List<>(); other.append(10); other.append(11);
                        l.toFirst(); l.concat(other); l.concat(l); l.concat(null);
                        p(text(l), other.isEmpty(), l.getContent());
                        l.toLast(); l.append(12); p(l.getContent());
                        while (!l.isEmpty()) { l.toFirst(); l.remove(); }
                        p(l.isEmpty(), l.hasAccess()); l.append(1); l.toLast(); p(l.getContent());
                    }
                    static String text(List<Integer> l) {
                        String s = "";
                        for (l.toFirst(); l.hasAccess(); l.next()) s += l.getContent() + ",";
                        return s;
                    }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                """);
        // text() verschiebt das aktuelle Element ans Ende; danach zeigt getContent null.
        expect(output, """
                [true, false, null]
                [false]
                [1,3,]
                [0,1,3,, null]
                [false]
                [0,1,, false]
                [9]
                [1,9,, null]
                [1,9,]
                [1,9,10,11,, true, null]
                [11]
                [true, false]
                [1]
                """, "List");
    }

    private static void queueAndStack() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        Queue<String> q = new Queue<>();
                        p(q.isEmpty(), q.front()); q.dequeue();
                        q.enqueue("a"); q.enqueue(null); q.enqueue("b");
                        p(q.front()); q.dequeue(); p(q.front()); q.dequeue(); p(q.isEmpty(), q.front());
                        q.enqueue("c"); p(q.front());
                        Stack<String> s = new Stack<>();
                        p(s.isEmpty(), s.top()); s.pop();
                        s.push("x"); s.push(null); s.push("y");
                        p(s.top()); s.pop(); p(s.top()); s.pop(); p(s.isEmpty(), s.top());
                    }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                """);
        expect(output, """
                [true, null]
                [a]
                [b]
                [true, null]
                [c]
                [true, null]
                [y]
                [x]
                [true, null]
                """, "Queue/Stack");
    }

    private static void binaryTree() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        BinaryTree<String> empty = new BinaryTree<>();
                        p(empty.isEmpty(), empty.getContent(), empty.getLeftTree(), empty.getRightTree());
                        empty.setLeftTree(new BinaryTree<>("x")); p(empty.getLeftTree());
                        p(new BinaryTree<String>((String) null).isEmpty());
                        BinaryTree<String> leaf = new BinaryTree<>("b");
                        p(leaf.getLeftTree().isEmpty(), leaf.getRightTree().isEmpty());
                        BinaryTree<String> t = new BinaryTree<>("a", leaf, null);
                        p(t.getLeftTree().getContent(), t.getRightTree().isEmpty());
                        t.setRightTree(null); p(t.getRightTree() != null);
                        t.setRightTree(new BinaryTree<>("c")); p(t.getRightTree().getContent());
                        empty.setContent(null); p(empty.isEmpty());
                        empty.setContent("r"); p(empty.getContent(), empty.getLeftTree().isEmpty());
                        p(new BinaryTree<String>(null, leaf, leaf).isEmpty());
                    }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                """);
        expect(output, """
                [true, null, null, null]
                [null]
                [true]
                [true, true]
                [b, true]
                [true]
                [c]
                [true]
                [r, true]
                [true]
                """, "BinaryTree");
    }

    private static void searchTree() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        BinarySearchTree<Z> t = new BinarySearchTree<>();
                        p(t.isEmpty(), t.getContent(), t.getLeftTree(), t.search(new Z(1)));
                        t.remove(new Z(1)); t.insert(null);
                        for (int v : new int[] {50, 30, 70, 20, 40, 60, 80, 30}) t.insert(new Z(v));
                        p(in(t), t.search(new Z(40)) != null, t.search(new Z(45)), t.search(null));
                        t.remove(new Z(20)); p(in(t));          // Blatt
                        t.remove(new Z(30)); p(in(t));          // ein Kind
                        t.remove(new Z(50)); p(in(t), t.getContent().v); // zwei Kinder, Wurzel
                        t.remove(new Z(99)); p(in(t));
                        for (int v : new int[] {40, 60, 70, 80}) t.remove(new Z(v));
                        p(t.isEmpty(), in(t));
                    }
                    static String in(BinarySearchTree<Z> t) {
                        return t.isEmpty() ? "" : in(t.getLeftTree()) + t.getContent().v + " " + in(t.getRightTree());
                    }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                class Z implements ComparableContent<Z> {
                    final int v;
                    Z(int v) { this.v = v; }
                    public boolean isGreater(Z o) { return v > o.v; }
                    public boolean isEqual(Z o) { return v == o.v; }
                    public boolean isLess(Z o) { return v < o.v; }
                }
                """);
        expect(output, """
                [true, null, null, null]
                [20 30 40 50 60 70 80 , true, null, null]
                [30 40 50 60 70 80 ]
                [40 50 60 70 80 ]
                [40 60 70 80 , 60]
                [40 60 70 80 ]
                [true, ]
                """, "BinarySearchTree");
    }

    private static void graph() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        Graph g = new Graph();
                        p(g.isEmpty(), g.getVertex("A"), g.getVertices().isEmpty(), g.allVerticesMarked());
                        Vertex a = new Vertex("A"), b = new Vertex("B"), c = new Vertex("C");
                        g.addVertex(a); g.addVertex(b); g.addVertex(c); g.addVertex(new Vertex("A")); g.addVertex(null);
                        p(count(g.getVertices()), g.getVertex("B") == b);
                        Edge ab = new Edge(a, b, 2.5);
                        g.addEdge(ab); g.addEdge(new Edge(b, a, 1)); g.addEdge(new Edge(a, a, 1));
                        g.addEdge(new Edge(a, new Vertex("X"), 1)); g.addEdge(new Edge(b, c, 4));
                        p(count(g.getEdges()), g.getEdge(b, a) == ab, g.getEdge(a, c), ab.getWeight());
                        p(count(g.getNeighbours(b)), count(g.getEdges(a)), ab.getVertices().length);
                        g.getVertices().toFirst();
                        List<Vertex> copy = g.getVertices(); copy.toFirst(); copy.remove();
                        p(count(g.getVertices()));
                        a.setMark(true); p(g.allVerticesMarked()); g.setAllVertexMarks(true); p(g.allVerticesMarked());
                        g.setAllEdgeMarks(true); p(g.allEdgesMarked(), ab.isMarked());
                        ab.setWeight(7); p(ab.getWeight());
                        g.removeEdge(ab); p(count(g.getEdges()), g.getEdge(a, b));
                        g.removeVertex(c); p(count(g.getVertices()), count(g.getEdges()));
                    }
                    static int count(List<?> l) { int n = 0; for (l.toFirst(); l.hasAccess(); l.next()) n++; return n; }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                """);
        expect(output, """
                [true, null, true, true]
                [3, true]
                [2, true, null, 2.5]
                [2, 1, 2]
                [3]
                [false]
                [true]
                [true, true]
                [7.0]
                [1, null]
                [2, 0]
                """, "Graph");
    }

    private static void database() {
        String output = output("""
                public class Main {
                    public static void main(String[] args) {
                        DatabaseConnector db = new DatabaseConnector("", 0, "bibliothek.db", "", "");
                        p(db.getCurrentQueryResult(), db.getErrorMessage());
                        db.executeStatement("CREATE TABLE t (id INTEGER, name TEXT)");
                        p(db.getCurrentQueryResult(), db.getErrorMessage());
                        db.executeStatement("INSERT INTO t VALUES (1, 'a'); INSERT INTO t VALUES (2, NULL)");
                        db.executeStatement("SELECT id, name FROM t ORDER BY id");
                        QueryResult r = db.getCurrentQueryResult();
                        p(r.getRowCount(), r.getColumnCount(), String.join(",", r.getColumnNames()),
                          String.join(",", r.getColumnTypes()), r.getData()[0][1], r.getData()[1][1]);
                        db.executeStatement("SELECT * FROM t WHERE id > 5");
                        p(db.getCurrentQueryResult().getRowCount(), db.getErrorMessage());
                        db.executeStatement("SELEC kaputt");
                        p(db.getCurrentQueryResult(), db.getErrorMessage() != null);
                        db.close();
                    }
                    static void p(Object... v) { System.out.println(java.util.Arrays.toString(v)); }
                }
                """);
        expect(output, """
                [null, null]
                [null, null]
                [2, 2, id,name, INTEGER,VARCHAR, a, null]
                [0, null]
                [null, true]
                """, "DatabaseConnector");
    }

    private static void examples() {
        var list = run(Examples.ABI_LIST);
        check(list.output().contains("Ada\nAlan\nGrace\nLinus") && list.output().contains("nach remove am Ende: false"),
                "List-Beispiel Ausgabe: " + list.output());
        check(list.steps().stream().allMatch(step -> step.file().equals("Main.java")),
                "Keine Schritte in den Abiturklassen");
        Variable names = last(list, "namen");
        check(names.kind() == Kind.LIST, "List erscheint als Sequenzkarte");
        check(list.steps().stream().map(step -> variable(step, "namen")).anyMatch(variable -> variable != null
                        && variable.items().equals(List.of("\"Ada\"", "\"Alan\"", "▸ \"Grace\"", "\"Linus\""))),
                "Aktuelles Element der List ist markiert");

        var stack = run(Examples.ABI_STACK);
        check(stack.output().equals("true\nfalse\n"), "Stack-Beispiel: " + stack.output());
        check(stack.steps().stream().map(step -> variable(step, "stapel")).anyMatch(variable -> variable != null
                        && variable.kind() == Kind.STACK && variable.items().equals(List.of("(", "{"))),
                "Stack als Stapelkarte (unten → oben)");

        var queue = run(Examples.ABI_QUEUE);
        check(queue.output().startsWith("Bedient: Mia\nBedient: Tom"), "Queue-Beispiel");
        check(queue.steps().stream().map(step -> variable(step, "kasse")).anyMatch(variable -> variable != null
                        && variable.kind() == Kind.QUEUE && variable.items().equals(List.of("\"Mia\"", "\"Tom\"", "\"Ela\""))),
                "Queue als Warteschlangenkarte");

        var bst = run(Examples.ABI_BST);
        check(bst.output().contains("60 gefunden: true") && bst.output().contains("55 gefunden: false")
                && bst.output().contains("Inorder: 20 30 40 50 60 70 80"), "BST-Beispiel: " + bst.output());
        Step end = bst.steps().getLast();
        var trees = end.heap().stream().filter(object -> object.type().equals("BinarySearchTree")).toList();
        check(trees.size() == 7, "Sieben nicht leere Teilbäume im Heap (leere erscheinen als null): " + trees.size());
        var root = trees.stream().filter(object -> field(object, "content").value().equals("50")).findFirst();
        check(root.isPresent() && field(root.get(), "left").ref() != 0 && field(root.get(), "content").ref() == 0,
                "Baumknoten tragen den Inhalt als Text und zeigen auf Teilbäume");
        var leaf = trees.stream().filter(object -> field(object, "content").value().equals("20")).findFirst();
        check(leaf.isPresent() && field(leaf.get(), "left").ref() == 0 && field(leaf.get(), "left").value().equals("null"),
                "Leere Teilbäume eines Blatts erscheinen als null");

        var graph = run(Examples.ABI_GRAPH);
        check(graph.output().contains("Besuche A\nBesuche B\nBesuche D\nBesuche C\nBesuche E")
                && graph.output().contains("Alle besucht: true"), "Graph-Beispiel: " + graph.output());
        RoleGraph.View view = RoleGraph.resolve(GRAPH, GraphRoles.AUTO, graph.steps().getLast());
        check(view.nodes().equals(List.of("A", "B", "C", "D", "E")), "Graphansicht zeigt Abitur-Knoten: " + view.nodes());
        check(view.edges().size() == 5 && view.weighted() && view.hasEdge("C", "D")
                && view.edges().stream().anyMatch(edge -> edge.weight() == 8), "Kanten mit Gewichten");
        check(view.visited().containsAll(List.of("A", "B", "C", "D", "E")), "Markierte Knoten = besucht");
        check(view.markedEdges().contains("A:B") && view.markedEdges().contains("B:A")
                && !view.markedEdges().contains("A:C"), "Markierte Kanten: " + view.markedEdges());
        boolean partly = graph.steps().stream().map(step -> RoleGraph.resolve(GRAPH, GraphRoles.AUTO, step))
                .anyMatch(v -> v.visited().equals(Set.of("A")) && v.nodes().size() == 5);
        check(partly, "Zwischenschritt: nur A markiert");

        var db = run(Examples.ABI_DB);
        check(db.output().startsWith("name | klasse\n") && db.output().contains("Fehlermeldung: ")
                && !db.output().contains("Fehlermeldung: null"), "Datenbank-Beispiel: " + db.output());
        Variable table = last(db, "ergebnis");
        check(table.kind() == Kind.GRID && table.rows().getFirst().equals(List.of("name", "klasse"))
                && table.rows().size() > 1, "QueryResult als Tabelle: " + table);
    }

    // ---- Hilfen -------------------------------------------------------------------------

    private static String output(String program) {
        var result = new TraceRunner().run(program, "Main.java", GRAPH);
        check(result.problems().isEmpty(), "Kompiliert nicht: " + result.output() + " " + result.problems());
        return result.output();
    }

    private static Trace.Result run(Examples example) {
        var result = new TraceRunner().run(example.source(), "Main.java", GRAPH);
        check(result.problems().isEmpty() && !result.steps().isEmpty(), example + ": " + result.message() + " " + result.output());
        return result;
    }

    private static Variable last(Trace.Result result, String name) {
        for (int i = result.steps().size() - 1; i >= 0; i--) {
            Variable variable = variable(result.steps().get(i), name);
            if (variable != null) return variable;
        }
        throw new AssertionError("Variable fehlt: " + name);
    }

    private static Variable variable(Step step, String name) {
        return step.variables().stream().filter(variable -> variable.name().equals(name)).findFirst().orElse(null);
    }

    private static Trace.Field field(Trace.HeapObject object, String name) {
        return object.fields().stream().filter(field -> field.name().equals(name)).findFirst().orElseThrow();
    }

    private static void expect(String actual, String expected, String what) {
        check(actual.equals(expected), what + " – erwartet:\n" + expected + "\nerhalten:\n" + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
