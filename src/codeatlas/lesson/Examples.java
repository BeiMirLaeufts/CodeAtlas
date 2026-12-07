package codeatlas.lesson;

import codeatlas.model.GraphSpec;

public enum Examples {
    BFS("Breitensuche (BFS)", """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    String start = Lesson.start(args);
                    bfs(graph, start);
                }

                static void bfs(Graph graph, String start) {
                    Queue<String> queue = new ArrayDeque<>();
                    Set<String> visited = new LinkedHashSet<>();
                    visited.add(start);
                    queue.add(start);

                    while (!queue.isEmpty()) {
                        String node = queue.remove();
                        System.out.println("Besuche " + node);
                        for (String next : graph.neighbors(node)) {
                            if (visited.add(next)) {
                                queue.add(next);
                            }
                        }
                    }
                }
            }
            """),
    DFS("Tiefensuche (DFS)", """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    Stack<String> stack = new Stack<>();
                    Set<String> visited = new LinkedHashSet<>();
                    stack.push(Lesson.start(args));

                    while (!stack.isEmpty()) {
                        String node = stack.pop();
                        if (!visited.add(node)) {
                            continue;
                        }
                        System.out.println("Besuche " + node);
                        for (String next : graph.neighbors(node)) {
                            if (!visited.contains(next)) {
                                stack.push(next);
                            }
                        }
                    }
                }
            }
            """),
    DIJKSTRA("Kürzeste Wege (Dijkstra)", "A B C D E F",
            "A-B:7 A-C:9 A-F:14 B-C:10 B-D:15 C-D:11 C-F:2 D-E:6 E-F:9", "A", false, """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    dijkstra(graph, Lesson.start(args));
                }

                static void dijkstra(Graph graph, String start) {
                    Map<String, Integer> dist = new LinkedHashMap<>();
                    for (String name : graph.nodes()) {
                        dist.put(name, Integer.MAX_VALUE);
                    }
                    dist.put(start, 0);
                    Set<String> visited = new LinkedHashSet<>();

                    while (visited.size() < dist.size()) {
                        String node = null;
                        for (String candidate : dist.keySet()) {
                            if (!visited.contains(candidate) && dist.get(candidate) != Integer.MAX_VALUE
                                    && (node == null || dist.get(candidate) < dist.get(node))) {
                                node = candidate;
                            }
                        }
                        if (node == null) {
                            break;
                        }
                        visited.add(node);
                        System.out.println("Fertig: " + node + " mit Abstand " + dist.get(node));
                        for (String next : graph.neighbors(node)) {
                            int neu = dist.get(node) + graph.weight(node, next);
                            if (neu < dist.get(next)) {
                                dist.put(next, neu);
                            }
                        }
                    }
                }
            }
            """),
    TOPOLOGISCH("Topologische Sortierung", "A B C D E F", "A-B A-C B-D C-D D-E F-C", "A", true, """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    sortiere(graph);
                }

                static void sortiere(Graph graph) {
                    Map<String, Integer> inDegree = new LinkedHashMap<>();
                    for (String name : graph.nodes()) {
                        inDegree.put(name, 0);
                    }
                    for (Graph.Edge edge : graph.edges()) {
                        inDegree.put(edge.to(), inDegree.get(edge.to()) + 1);
                    }
                    Queue<String> queue = new ArrayDeque<>();
                    for (String name : graph.nodes()) {
                        if (inDegree.get(name) == 0) {
                            queue.add(name);
                        }
                    }

                    List<String> order = new ArrayList<>();
                    while (!queue.isEmpty()) {
                        String node = queue.remove();
                        order.add(node);
                        for (String next : graph.neighbors(node)) {
                            inDegree.put(next, inDegree.get(next) - 1);
                            if (inDegree.get(next) == 0) {
                                queue.add(next);
                            }
                        }
                    }
                    if (order.size() < graph.nodes().size()) {
                        System.out.println("Der Graph enthält einen Zyklus, keine Sortierung möglich.");
                    } else {
                        System.out.println("Reihenfolge: " + order);
                    }
                }
            }
            """),
    KOMPONENTEN("Zusammenhangskomponenten", "A B C D E F G", "A-B B-C D-E F-G", "A", false, """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    komponenten(graph);
                }

                static void komponenten(Graph graph) {
                    Map<String, Integer> component = new LinkedHashMap<>();
                    Set<String> visited = new LinkedHashSet<>();
                    int count = 0;
                    for (String start : graph.nodes()) {
                        if (visited.contains(start)) {
                            continue;
                        }
                        count++;
                        Stack<String> stack = new Stack<>();
                        stack.push(start);
                        visited.add(start);
                        while (!stack.isEmpty()) {
                            String node = stack.pop();
                            component.put(node, count);
                            for (String next : graph.neighbors(node)) {
                                if (visited.add(next)) {
                                    stack.push(next);
                                }
                            }
                        }
                    }
                    System.out.println(count + " Zusammenhangskomponenten");
                    for (int nummer = 1; nummer <= count; nummer++) {
                        List<String> mitglieder = new ArrayList<>();
                        for (String name : graph.nodes()) {
                            if (component.get(name) == nummer) {
                                mitglieder.add(name);
                            }
                        }
                        System.out.println("Komponente " + nummer + ": " + mitglieder);
                    }
                }
            }
            """),
    KRUSKAL("Minimaler Spannbaum (Kruskal)", "A B C D E F G",
            "A-B:7 A-D:5 B-C:8 B-D:9 B-E:7 C-E:5 D-E:15 D-F:6 E-F:8 E-G:9 F-G:11", "A", false, """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    kruskal(graph);
                }

                static void kruskal(Graph graph) {
                    List<Graph.Edge> edges = new ArrayList<>(graph.edges());
                    Collections.sort(edges, Comparator.comparingInt(Graph.Edge::weight));

                    Map<String, String> parent = new LinkedHashMap<>();
                    for (String name : graph.nodes()) {
                        parent.put(name, name);
                    }
                    List<Graph.Edge> tree = new ArrayList<>();
                    int total = 0;
                    for (Graph.Edge edge : edges) {
                        String a = edge.from();
                        while (!parent.get(a).equals(a)) {
                            a = parent.get(a);
                        }
                        String b = edge.to();
                        while (!parent.get(b).equals(b)) {
                            b = parent.get(b);
                        }
                        if (!a.equals(b)) {
                            parent.put(a, b);
                            tree.add(edge);
                            total += edge.weight();
                        }
                    }
                    System.out.println("Spannbaum: " + tree.size() + " Kanten, Gesamtgewicht " + total);
                }
            }
            """),
    PRIM("Minimaler Spannbaum (Prim)", "A B C D E F G",
            "A-B:7 A-D:5 B-C:8 B-D:9 B-E:7 C-E:5 D-E:15 D-F:6 E-F:8 E-G:9 F-G:11", "A", false, """
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph graph = Lesson.graph(args);
                    prim(graph, Lesson.start(args));
                }

                static void prim(Graph graph, String start) {
                    Set<String> visited = new LinkedHashSet<>();
                    List<Graph.Edge> tree = new ArrayList<>();
                    visited.add(start);
                    int total = 0;
                    while (visited.size() < graph.nodes().size()) {
                        Graph.Edge best = null;
                        for (String node : visited) {
                            for (String next : graph.neighbors(node)) {
                                int w = graph.weight(node, next);
                                if (!visited.contains(next) && (best == null || w < best.weight())) {
                                    best = new Graph.Edge(node, next, w);
                                }
                            }
                        }
                        if (best == null) {
                            break;
                        }
                        visited.add(best.to());
                        tree.add(best);
                        total += best.weight();
                    }
                    System.out.println("Spannbaum: " + tree.size() + " Kanten, Gesamtgewicht " + total);
                }
            }
            """),
    ARRAY("Array und Liste", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    int[] werte = { 7, 3, 5, 1 };
                    List<Integer> sortiert = new ArrayList<>();
                    for (int i = 0; i < werte.length; i++) {
                        int zahl = werte[i];
                        int position = 0;
                        while (position < sortiert.size() && sortiert.get(position) < zahl) {
                            position++;
                        }
                        sortiert.add(position, zahl);
                    }
                    System.out.println(sortiert);
                }
            }
            """);

    private final String title;
    private final String source;
    private final GraphSpec graph;

    Examples(String title, String source) {
        this(title, null, null, null, false, source);
    }

    Examples(String title, String nodes, String edges, String start, boolean directed, String source) {
        this.title = title;
        this.source = source;
        this.graph = nodes == null ? null : GraphSpec.parse(nodes, edges, start, directed);
    }

    /** Passender Testgraph für das Beispiel, oder null, wenn der bisherige Graph bleiben soll. */
    public GraphSpec graph() {
        return graph;
    }

    public String source() {
        return source;
    }

    @Override
    public String toString() {
        return title;
    }
}
