import codeatlas.lesson.Examples;
import codeatlas.model.FileSettings;
import codeatlas.model.GraphDraft;
import codeatlas.model.GraphRoles;
import codeatlas.model.GraphRoles.Direction;
import codeatlas.model.GraphRoles.EdgeFormat;
import codeatlas.model.GraphRoles.Role;
import codeatlas.model.GraphSpec;
import codeatlas.model.RoleGraph;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.trace.TraceRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Abnahmetests Graphen: Modell, Textformat, Algorithmen-Beispiele und frei zugeordnete Rollen. */
public class GraphCheck {
    public static void main(String[] args) throws Exception {
        weightsAndText();
        draft();
        algorithms();
        roles();
        ownGraphClass();
        unreadableReferences();
        settings();
        System.out.println("OK — Gewichte, Textformat, Graph-Entwurf, Dijkstra, topologische Sortierung, Komponenten, "
                + "Kruskal, Prim, Rollen (Adjazenzliste, Matrix, Objekte, Felder), eigene Graphklasse "
                + "(this.adj, g.adj, Map, Matrix, Aufrufer-Frames), Geisterknoten, Speicherung pro Datei.");
    }

    // ---- Modell -------------------------------------------------------------------------

    private static void weightsAndText() {
        var spec = GraphSpec.parse("A B C", "A-B:7 B-C", "A", true);
        check(spec.edges().get(0).weight() == 7 && spec.edges().get(1).weight() == 1, "Gewichte werden nicht gelesen");
        check(spec.weighted() && spec.edgeText().equals("A-B:7 B-C"), spec.edgeText());
        check(GraphSpec.decode(spec.encode()).equals(spec), "Kodierung für das Schülerprogramm geht verloren");

        var placed = spec.withPositions(Map.of("A", new GraphSpec.Pos(0.1, 0.2), "B", new GraphSpec.Pos(0.5, 0.5)));
        var again = GraphSpec.fromText(placed.toText());
        check(again.equals(placed), "Textformat verliert Daten:\n" + placed.toText() + "\n" + again);
        check(GraphSpec.fromText("knoten X\nknoten Y\nkante X Y 5\n").edges().getFirst().weight() == 5, "Kurzer Text");
        expectFailure(() -> GraphSpec.fromText("knoten A\nkante A B\n"), "Kante", "Kante zu unbekanntem Knoten");
        expectFailure(() -> GraphSpec.fromText("knoten A\nfoo bar\n"), "Zeile 2", "Unbekanntes Stichwort");
        expectFailure(() -> GraphSpec.fromText("knoten A\nknoten B\nkante A B x\n"), "Zeile 3", "Gewicht ohne Zahl");
        expectFailure(() -> GraphSpec.fromText("# nur Kommentar\n"), "keine Knoten", "Leerer Text");
        expectFailure(() -> GraphSpec.parse("A B", "A-B:x", "A", false), "Gewicht", "Ungültiges Gewicht");
        expectFailure(() -> GraphSpec.parse("A B", "A-B:99999", "A", false), "Gewicht", "Zu großes Gewicht");
        expectFailure(() -> GraphSpec.fromText("knoten A\nknoten B\nkante A B -2147483648\n"), "Gewicht", "Kleinstes int als Gewicht");
    }

    private static void draft() {
        var draft = GraphDraft.of(GraphSpec.parse("A B", "A-B", "A", false));
        String c = draft.addNode(0.8, 0.8);
        check(c.equals("C") && draft.nodes().size() == 3, "Neuer Knoten bekommt nächsten freien Namen");
        draft.addEdge("B", "C", 4);
        expectFailure(() -> draft.addEdge("C", "B", 1), "schon", "Doppelte ungerichtete Kante");
        draft.rename("C", "Ziel");
        check(draft.hasEdge("B", "Ziel") && draft.nodes().contains("Ziel"), "Umbenennen übernimmt Kanten");
        expectFailure(() -> draft.rename("Ziel", "A"), "vergeben", "Doppelter Name");
        expectFailure(() -> draft.rename("Ziel", "ungültig!"), "ungültig", "Ungültiger Name");
        draft.move("A", 2, -1);
        check(draft.position("A").x() <= 0.98 && draft.position("A").y() >= 0.02, "Position bleibt im Bild");
        draft.setDirected(true);
        draft.addEdge("Ziel", "B", 2);
        check(draft.edges().size() == 3, "Gegenkante bei gerichtetem Graphen erlaubt");
        draft.setDirected(false);
        check(draft.edges().size() == 2, "Gegenläufige Kanten verschmelzen beim Wechsel zu ungerichtet");
        draft.setStart("B");
        draft.removeNode("B");
        check(draft.nodes().equals(List.of("A", "Ziel")) && draft.edges().isEmpty() && draft.start().equals("A"),
                "Löschen entfernt Kanten und verschiebt den Startknoten");
        var spec = draft.toSpec();
        check(spec.positions().size() == 2 && spec.start().equals("A"), "Entwurf wird zum gültigen Graphen");
        for (int i = 0; i < GraphSpec.MAX_NODES; i++) {
            try {
                draft.addNode(0.5, 0.5);
            } catch (IllegalArgumentException limit) {
                check(limit.getMessage().contains("höchstens"), limit.getMessage());
                return;
            }
        }
        throw new AssertionError("Knotengrenze fehlt");
    }

    // ---- Algorithmen --------------------------------------------------------------------

    private static void algorithms() {
        var dijkstra = run(Examples.DIJKSTRA);
        check(dijkstra.output().lines().toList().equals(List.of("Fertig: A mit Abstand 0", "Fertig: B mit Abstand 7",
                "Fertig: C mit Abstand 9", "Fertig: F mit Abstand 11", "Fertig: D mit Abstand 20",
                "Fertig: E mit Abstand 20")), dijkstra.output());
        Step finished = last(dijkstra, step -> step.variable("visited") != null && step.variable("dist") != null
                && step.variable("visited").items().size() == 6);
        check(finished.variable("dist").kind() == Kind.MAP, "Map-Ansicht fehlt");
        check(finished.variable("dist").items().equals(List.of("\"A\" → 0", "\"B\" → 7", "\"C\" → 9",
                "\"D\" → 20", "\"E\" → 20", "\"F\" → 11")), finished.variable("dist").items().toString());
        var view = RoleGraph.resolve(Examples.DIJKSTRA.graph(), GraphRoles.AUTO, finished);
        check(view.values().equals(Map.of("A", "0", "B", "7", "C", "9", "D", "20", "E", "20", "F", "11")),
                "Distanzen am Knoten: " + view.values());
        check(view.weighted() && !view.derived() && view.visited().size() == 6, "Automatische Rollen Dijkstra");
        Step early = dijkstra.steps().stream().filter(step -> step.variable("dist") != null
                && step.variable("dist").items().contains("\"A\" → 0")
                && step.variable("dist").items().contains("\"B\" → 2147483647")).findFirst().orElseThrow();
        check(RoleGraph.resolve(Examples.DIJKSTRA.graph(), GraphRoles.AUTO, early).values().get("B").equals("∞"),
                "Unendlich wird als ∞ gezeigt");

        var topo = run(Examples.TOPOLOGISCH);
        check(topo.output().strip().equals("Reihenfolge: [A, F, B, C, D, E]"), topo.output());
        check(topo.steps().stream().anyMatch(step -> step.variable("queue") != null
                && step.variable("inDegree") != null && step.variable("inDegree").items().contains("\"D\" → 2")),
                "Eingangsgrade fehlen");
        var cycle = new TraceRunner().run(Examples.TOPOLOGISCH.source(), "Main.java",
                GraphSpec.parse("A B C", "A-B B-C C-A", "A", true));
        check(cycle.output().contains("Zyklus"), "Zyklus nicht erkannt: " + cycle.output());

        var components = run(Examples.KOMPONENTEN);
        check(components.output().lines().toList().equals(List.of("3 Zusammenhangskomponenten",
                "Komponente 1: [A, B, C]", "Komponente 2: [D, E]", "Komponente 3: [F, G]")), components.output());
        var isolated = new TraceRunner().run(Examples.KOMPONENTEN.source(), "Main.java",
                GraphSpec.parse("P Q R", "", "P", false));
        check(isolated.output().startsWith("3 Zusammenhangskomponenten"), isolated.output());

        for (Examples example : List.of(Examples.KRUSKAL, Examples.PRIM)) {
            var result = run(example);
            check(result.output().strip().equals("Spannbaum: 6 Kanten, Gesamtgewicht 39"), example + ": " + result.output());
            Step tree = last(result, step -> step.variable("tree") != null && step.variable("tree").items().size() == 6);
            var mst = RoleGraph.resolve(example.graph(), GraphRoles.AUTO, tree);
            check(mst.markedEdges().contains("A:D") && mst.markedEdges().contains("E:G")
                    && !mst.markedEdges().contains("B:D"), example + " Spannbaum: " + mst.markedEdges());
        }
        var kruskal = run(Examples.KRUSKAL);
        Step considered = kruskal.steps().stream().filter(step -> step.variable("edge") != null
                && step.variable("edge").value().contains("D") && step.variable("edge").value().contains("F")).findFirst().orElseThrow();
        var current = RoleGraph.resolve(Examples.KRUSKAL.graph(), GraphRoles.AUTO, considered);
        check(current.currentEdge() != null && current.currentEdge().from().equals("D")
                && current.currentEdge().to().equals("F") && current.currentEdge().weight() == 6,
                "Aktuelle Kante: " + current.currentEdge());
        var disconnected = new TraceRunner().run(Examples.PRIM.source(), "Main.java",
                GraphSpec.parse("A B C", "A-B:2", "A", false));
        check(disconnected.output().strip().equals("Spannbaum: 1 Kanten, Gesamtgewicht 2"), disconnected.output());
    }

    // ---- frei zugeordnete Rollen --------------------------------------------------------

    private static void roles() {
        var test = GraphSpec.sample();

        var adjacency = trace("""
                import java.util.*;
                public class Main {
                    public static void main(String[] args) {
                        Map<String, List<String>> adj = new LinkedHashMap<>();
                        adj.put("S", new ArrayList<>(List.of("T", "U")));
                        adj.put("T", new ArrayList<>(List.of("V")));
                        adj.put("U", new ArrayList<>(List.of("V")));
                        adj.put("V", new ArrayList<>());
                        Set<String> gesehen = new LinkedHashSet<>();
                        Deque<String> warte = new ArrayDeque<>();
                        warte.add("S");
                        gesehen.add("S");
                        String aktuell = "";
                        while (!warte.isEmpty()) {
                            aktuell = warte.poll();
                            for (String n : adj.get(aktuell)) {
                                if (gesehen.add(n)) {
                                    warte.add(n);
                                }
                            }
                        }
                    }
                }
                """);
        var roles = GraphRoles.AUTO.with(Role.EDGES, "adj").withFormat(EdgeFormat.ADJACENCY_LIST)
                .with(Role.VISITED, "gesehen").with(Role.FRONTIER, "warte").with(Role.CURRENT, "aktuell");
        check(roles.derivesStructure(), "Zuordnung von Kanten schaltet auf Programmgraph");
        Step both = last(adjacency, step -> step.variable("gesehen") != null && step.variable("gesehen").items().size() == 3
                && step.variable("warte") != null && step.variable("warte").items().equals(List.of("\"U\""))
                && step.variable("aktuell") != null && step.variable("aktuell").value().equals("\"T\""));
        var view = RoleGraph.resolve(test, roles, both);
        check(view.derived() && view.directed() && view.nodes().equals(List.of("S", "T", "U", "V")), "Knoten: " + view.nodes());
        check(Set.copyOf(view.edges().stream().map(GraphSpec.Edge::key).toList())
                .equals(Set.of("S:T", "S:U", "T:V", "U:V")), "Kanten: " + view.edges());
        check(view.current().equals("T") && view.visited().equals(Set.of("S", "T", "U"))
                && view.frontier().equals(List.of("U")), "Rollen: " + view.current() + view.visited() + view.frontier());
        var withoutCurrent = RoleGraph.resolve(test, roles.with(Role.CURRENT, GraphRoles.NONE), both);
        check(withoutCurrent.current() == null, "Rolle „keine“ schaltet ab");
        check(!RoleGraph.resolve(test, GraphRoles.AUTO, both).derived(), "Ohne Zuordnung bleibt der Testgraph");

        var matrix = trace("""
                public class Main {
                    public static void main(String[] args) {
                        String[] namen = {"A", "B", "C"};
                        int[][] m = { {0, 4, 1}, {4, 0, 2}, {1, 2, 0} };
                        boolean[] besucht = new boolean[3];
                        int aktuell = 0;
                        besucht[aktuell] = true;
                        aktuell = 2;
                        besucht[aktuell] = true;
                        System.out.println(m[0][1]);
                    }
                }
                """);
        var matrixRoles = GraphRoles.AUTO.with(Role.NODES, "namen").with(Role.EDGES, "m").withFormat(EdgeFormat.MATRIX)
                .with(Role.VISITED, "besucht").with(Role.CURRENT, "aktuell");
        var matrixView = RoleGraph.resolve(test, matrixRoles, matrix.steps().getLast());
        check(matrixView.nodes().equals(List.of("A", "B", "C")) && !matrixView.directed() && matrixView.weighted(),
                "Matrix: " + matrixView);
        check(Set.copyOf(matrixView.edges().stream().map(e -> e.key() + "=" + e.weight()).toList())
                .equals(Set.of("A:B=4", "A:C=1", "B:C=2")), "Matrixkanten: " + matrixView.edges());
        check(matrixView.visited().equals(Set.of("A", "C")) && matrixView.current().equals("C"),
                "Matrix Rollen: " + matrixView.visited() + matrixView.current());
        var directedMatrix = RoleGraph.resolve(test, matrixRoles.withDirection(Direction.DIRECTED), matrix.steps().getLast());
        check(directedMatrix.directed() && directedMatrix.edges().size() == 6, "Richtung erzwingen");

        var objects = trace("""
                import java.util.*;
                class Kante {
                    Knoten ziel;
                    int gewicht;
                    Kante(Knoten z, int g) { ziel = z; gewicht = g; }
                }
                class Knoten {
                    String name;
                    List<Kante> kanten = new ArrayList<>();
                    Knoten(String n) { name = n; }
                }
                public class Main {
                    static List<Knoten> alle = new ArrayList<>();
                    public static void main(String[] args) {
                        Knoten a = new Knoten("A");
                        Knoten b = new Knoten("B");
                        Knoten c = new Knoten("C");
                        alle.add(a);
                        alle.add(b);
                        alle.add(c);
                        a.kanten.add(new Kante(b, 3));
                        b.kanten.add(new Kante(c, 5));
                        a.kanten.add(new Kante(c, 9));
                        Knoten aktuell = a;
                        aktuell = b;
                        System.out.println(aktuell.name);
                    }
                }
                """);
        check(objects.steps().getLast().statics().stream().anyMatch(variable -> variable.name().equals("alle")),
                "Statisches Feld Main.alle fehlt in den statischen Feldern");
        var objectRoles = GraphRoles.AUTO.with(Role.NODES, "alle").with(Role.EDGES, "alle")
                .withFormat(EdgeFormat.ADJACENCY_LIST).with(Role.CURRENT, "aktuell");
        var objectView = RoleGraph.resolve(test, objectRoles, objects.steps().getLast());
        check(objectView.nodes().equals(List.of("A", "B", "C")) && objectView.directed()
                && Set.copyOf(objectView.edges().stream().map(e -> e.key() + "=" + e.weight()).toList())
                .equals(Set.of("A:B=3", "B:C=5", "A:C=9")), "Objektgraph: " + objectView.nodes() + objectView.edges());
        check("B".equals(objectView.current()), "Aktuelles Knotenobjekt: " + objectView.current());

        var fields = trace("""
                import java.util.*;
                record Strecke(String von, String nach, int laenge) {}
                class Netz {
                    List<Strecke> strecken = new ArrayList<>();
                    Set<String> fertig = new LinkedHashSet<>();
                    void bauen() {
                        strecken.add(new Strecke("X", "Y", 4));
                        strecken.add(new Strecke("Y", "Z", 6));
                        fertig.add("X");
                        fertig.add("Z");
                    }
                }
                public class Main {
                    public static void main(String[] args) {
                        Netz netz = new Netz();
                        netz.bauen();
                        System.out.println(netz.strecken.size());
                    }
                }
                """);
        var fieldRoles = GraphRoles.AUTO.with(Role.EDGES, "this.strecken").with(Role.VISITED, "this.fertig")
                .with(Role.MARKED_EDGES, "this.strecken");
        Step inside = last(fields, step -> RoleGraph.visibleVariables(step).stream()
                .anyMatch(variable -> variable.name().equals("this.fertig") && variable.items().size() == 2));
        var fieldView = RoleGraph.resolve(test, fieldRoles, inside);
        check(fieldView.nodes().equals(List.of("X", "Y", "Z")) && fieldView.weighted()
                && fieldView.visited().equals(Set.of("X", "Z")) && fieldView.markedEdges().contains("Y:Z"),
                "Felder this.x: " + fieldView);
        var byShortName = RoleGraph.resolve(test, fieldRoles.with(Role.EDGES, "strecken"), inside);
        check(byShortName.edges().size() == 2, "Feld auch ohne this. zuordenbar");

        var pairs = trace("""
                public class Main {
                    public static void main(String[] args) {
                        int[][] kanten = { {0, 1, 5}, {1, 2, 7} };
                        int n = 3;
                        System.out.println(kanten.length + n);
                    }
                }
                """);
        var pairView = RoleGraph.resolve(test, GraphRoles.AUTO.with(Role.EDGES, "kanten").with(Role.NODES, "n"),
                pairs.steps().getLast());
        check(pairView.nodes().equals(List.of("0", "1", "2")) && pairView.edges().get(1).weight() == 7,
                "Kantenliste aus int-Feldern: " + pairView);

        var missing = RoleGraph.resolve(test, GraphRoles.AUTO.with(Role.EDGES, "gibtEsNicht"), objects.steps().getFirst());
        check(missing.derived() && missing.nodes().isEmpty() && !missing.notes().isEmpty(),
                "Fehlende Variable erzeugt Hinweis statt Fehler: " + missing);

        var reread = GraphRoles.fromProperties(roles.toProperties());
        check(reread.equals(roles), "Rollen überstehen Speichern und Laden");
    }

    // ---- eigene Graphklasse: Felder, Objektpfade, Aufrufer-Frames ------------------------

    private static void ownGraphClass() {
        var test = GraphSpec.sample();
        var list = trace("""
                import java.util.*;
                class Graph {
                    int n;
                    List<List<Integer>> adj = new ArrayList<>();
                    Graph(int n) {
                        this.n = n;
                        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
                    }
                    void edge(int a, int b) { adj.get(a).add(b); adj.get(b).add(a); }
                    int bfs(int start) {
                        boolean[] seen = new boolean[n];
                        Deque<Integer> queue = new ArrayDeque<>();
                        queue.add(start);
                        seen[start] = true;
                        int count = 0;
                        while (!queue.isEmpty()) {
                            int u = queue.poll();
                            count++;
                            for (int v : adj.get(u)) {
                                if (!seen[v]) { seen[v] = true; queue.add(v); }
                            }
                        }
                        return count;
                    }
                }
                public class Main {
                    public static void main(String[] args) {
                        Graph g = new Graph(4);
                        g.edge(0, 1);
                        g.edge(0, 2);
                        g.edge(2, 3);
                        int reached = g.bfs(0);
                        System.out.println(reached);
                    }
                }
                """);
        var inMain = GraphRoles.AUTO.with(Role.NODES, "g.n").with(Role.EDGES, "g.adj").withFormat(EdgeFormat.ADJACENCY_LIST);
        Step mainEnd = list.steps().getLast();
        var mainView = RoleGraph.resolve(test, inMain, mainEnd);
        check(mainView.derived() && mainView.nodes().equals(List.of("0", "1", "2", "3"))
                && edgeKeys(mainView).equals(Set.of("0:1", "0:2", "2:3")), "g.adj in main: " + mainView);
        Step inBfs = last(list, step -> step.method().equals("bfs") && step.variable("count") != null
                && step.variable("queue") != null && step.variable("seen") != null);
        var viaThis = RoleGraph.resolve(test, inMain.with(Role.EDGES, "this.adj").with(Role.NODES, "this.n"), inBfs);
        var viaCaller = RoleGraph.resolve(test, inMain, inBfs);
        check(edgeKeys(viaThis).equals(Set.of("0:1", "0:2", "2:3")) && viaThis.nodes().size() == 4,
                "this.adj in bfs: " + viaThis);
        check(edgeKeys(viaCaller).equals(edgeKeys(viaThis)) && viaCaller.nodes().equals(viaThis.nodes()),
                "g.adj aus dem Aufrufer-Frame: " + viaCaller);
        var names = RoleGraph.variableNames(inBfs);
        check(names.contains("this.adj") && names.contains("g.adj") && names.contains("g.n"), "Namen: " + names);
        check(RoleGraph.variableNames(mainEnd).contains("g.adj"), "Namen in main: " + RoleGraph.variableNames(mainEnd));
        var wrong = RoleGraph.resolve(test, inMain.with(Role.EDGES, "g"), mainEnd);
        check(wrong.notes().stream().anyMatch(note -> note.contains("keine Sammlung") && note.contains("Meintest du g.adj")),
                "Hinweis bei g: " + wrong.notes());

        var map = trace("""
                import java.util.*;
                class Graph {
                    Map<Integer, List<Integer>> adj = new LinkedHashMap<>();
                    void edge(int a, int b) {
                        adj.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
                        adj.computeIfAbsent(b, k -> new ArrayList<>());
                    }
                    void walk(int start) {
                        Set<Integer> seen = new LinkedHashSet<>();
                        seen.add(start);
                        System.out.println(adj.size() + seen.size());
                    }
                }
                public class Main {
                    public static void main(String[] args) {
                        Graph g = new Graph();
                        g.edge(1, 2);
                        g.edge(2, 3);
                        g.walk(1);
                    }
                }
                """);
        var mapRoles = GraphRoles.AUTO.with(Role.EDGES, "g.adj").withFormat(EdgeFormat.ADJACENCY_LIST);
        var mapMain = RoleGraph.resolve(test, mapRoles, map.steps().getLast());
        check(edgeKeys(mapMain).equals(Set.of("1:2", "2:3")) && mapMain.nodes().containsAll(List.of("1", "2", "3")),
                "Map-Feld g.adj in main: " + mapMain);
        Step walking = last(map, step -> step.method().equals("walk") && step.variable("seen") != null
                && !step.variable("seen").items().isEmpty());
        var mapWalk = RoleGraph.resolve(test, mapRoles.with(Role.VISITED, "seen"), walking);
        check(edgeKeys(mapWalk).equals(Set.of("1:2", "2:3")) && mapWalk.visited().equals(Set.of("1")),
                "Map-Feld über den Aufrufer-Frame: " + mapWalk);
        var mapThis = RoleGraph.resolve(test, mapRoles.with(Role.EDGES, "this.adj"), walking);
        check(edgeKeys(mapThis).equals(Set.of("1:2", "2:3")), "this.adj als Map: " + mapThis);

        var matrix = trace("""
                class Graph {
                    int[][] m = new int[3][3];
                    void edge(int a, int b, int w) { m[a][b] = w; m[b][a] = w; }
                    int total() {
                        int s = 0;
                        for (int[] row : m) for (int c : row) s += c;
                        return s;
                    }
                }
                public class Main {
                    public static void main(String[] args) {
                        Graph g = new Graph();
                        g.edge(0, 1, 4);
                        g.edge(1, 2, 6);
                        int t = g.total();
                        System.out.println(t);
                    }
                }
                """);
        var matrixRoles = GraphRoles.AUTO.with(Role.EDGES, "g.m").withFormat(EdgeFormat.MATRIX);
        var matrixMain = RoleGraph.resolve(test, matrixRoles, matrix.steps().getLast());
        check(matrixMain.edges().size() == 2 && matrixMain.weighted() && !matrixMain.directed()
                && matrixMain.edges().stream().anyMatch(edge -> edge.weight() == 6), "Matrix-Feld g.m: " + matrixMain);
        Step total = last(matrix, step -> step.method().equals("total") && step.variable("s") != null);
        check(RoleGraph.resolve(test, matrixRoles.with(Role.EDGES, "this.m"), total).edges().size() == 2,
                "this.m in einer Methode");
        check(RoleGraph.resolve(test, matrixRoles, total).edges().size() == 2, "g.m aus dem Aufrufer in total()");

        var deep = trace("""
                import java.util.*;
                class Graph { List<List<Integer>> adj = new ArrayList<>(); }
                class Welt { Graph netz = new Graph(); }
                public class Main {
                    public static void main(String[] args) {
                        Welt w = new Welt();
                        w.netz.adj.add(new ArrayList<>(List.of(1)));
                        w.netz.adj.add(new ArrayList<>());
                        System.out.println(w.netz.adj.size());
                    }
                }
                """);
        var deepView = RoleGraph.resolve(test, GraphRoles.AUTO.with(Role.EDGES, "w.netz.adj")
                .withFormat(EdgeFormat.ADJACENCY_LIST), deep.steps().getLast());
        check(edgeKeys(deepView).equals(Set.of("0:1")), "Pfad w.netz.adj: " + deepView);
    }

    private static Set<String> edgeKeys(RoleGraph.View view) {
        return Set.copyOf(view.edges().stream().map(GraphSpec.Edge::key).toList());
    }

    // ---- Geisterknoten ------------------------------------------------------------------

    private static void unreadableReferences() {
        var test = GraphSpec.sample();
        var ghost = new Step(10, "main", List.of("main"), List.of(
                new Trace.Variable("kanten", "List", Kind.LIST, "[]", List.of("[1, List12 #57]", "[2, 113]", "[0, 1]")),
                new Trace.Variable("besucht", "Set", Kind.SET, "[]", List.of("1", "List12 #57", "#113"))),
                Trace.GraphState.EMPTY, List.of(new Trace.HeapObject(113, "Foo", false, List.of())), List.of(), List.of());
        var roles = GraphRoles.AUTO.with(Role.EDGES, "kanten").withFormat(EdgeFormat.EDGE_LIST).with(Role.VISITED, "besucht");
        var view = RoleGraph.resolve(test, roles, ghost);
        check(Set.copyOf(view.nodes()).equals(Set.of("0", "1", "2")) && edgeKeys(view).equals(Set.of("0:1")),
                "Geisterknoten bleiben draußen: " + view.nodes() + view.edges());
        check(view.visited().equals(Set.of("1")), "Besucht ohne Geister: " + view.visited());
        check(view.notes().contains("Verweis #57 nicht lesbar") && view.notes().contains("Verweis #113 nicht lesbar"),
                "Notiz: " + view.notes());
    }

    private static void settings() throws Exception {
        Path directory = Files.createTempDirectory("codeatlas-check");
        try {
            Path java = directory.resolve("Beispiel.java");
            Files.writeString(java, "class Beispiel {}");
            check(FileSettings.load(java).isEmpty(), "Ohne Datei keine Einstellungen");
            var graph = GraphSpec.parse("A B C", "A-B:3 B-C:4", "B", true)
                    .withPositions(Map.of("A", new GraphSpec.Pos(0.1, 0.1), "B", new GraphSpec.Pos(0.5, 0.5),
                            "C", new GraphSpec.Pos(0.9, 0.2)));
            var roles = GraphRoles.AUTO.with(Role.NODES, "knoten").with(Role.EDGES, "Main.adj")
                    .withFormat(EdgeFormat.ADJACENCY_LIST).with(Role.DISTANCE, GraphRoles.NONE)
                    .withDirection(Direction.UNDIRECTED);
            new FileSettings(graph, roles).save(java);
            check(Files.exists(FileSettings.sidecar(java)) && FileSettings.sidecar(java).getFileName().toString()
                    .equals("Beispiel.java.atlas"), "Sidecar-Datei");
            var loaded = FileSettings.load(java).orElseThrow();
            check(loaded.graph().equals(graph) && loaded.roles().equals(roles), "Einstellungen pro Datei: " + loaded);
            new FileSettings(GraphSpec.sample(), GraphRoles.AUTO).save(java);
            check(!Files.exists(FileSettings.sidecar(java)), "Standardwerte hinterlassen keine Datei");
            Files.writeString(FileSettings.sidecar(java), "graph=kaputt\nrolle.NODES=x\n");
            var damaged = FileSettings.load(java).orElseThrow();
            check(damaged.graph() == null && "x".equals(damaged.roles().binding(Role.NODES)), "Beschädigte Datei bleibt lesbar");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    // ---- Hilfen -------------------------------------------------------------------------

    private static Trace.Result run(Examples example) {
        var result = new TraceRunner().run(example.source(), "Main.java", example.graph());
        check(result.message().endsWith("Schritte aufgezeichnet."), example + ": " + result.message());
        return result;
    }

    private static Trace.Result trace(String source) {
        var result = new TraceRunner().run(source, "Main.java", GraphSpec.sample());
        check(result.message().endsWith("Schritte aufgezeichnet."), result.message() + "\n" + result.output());
        return result;
    }

    private static Step last(Trace.Result result, Predicate<Step> match) {
        Step found = null;
        for (Step step : result.steps()) {
            if (match.test(step)) found = step;
        }
        if (found == null) throw new AssertionError("Kein passender Schritt in " + result.steps().size() + " Schritten");
        return found;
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
        throw new AssertionError(what + " wurde akzeptiert");
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
