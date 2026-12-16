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
    PREORDER("Bäume: Tiefensuche im Baum (Preorder)", """
            modus baum
            start A
            knoten A
            knoten B
            knoten C
            knoten D
            knoten E
            knoten F
            knoten G
            kante A B
            kante A C
            kante A D
            kante B E
            kante B F
            kante D G
            """, """
            // Preorder: erst den Knoten selbst, dann rekursiv alle Kinder von links nach rechts.
            // Tipp: Ordne im Testgraph-Editor die Kinder um und sage die neue Reihenfolge vorher.
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph baum = Lesson.graph(args);
                    preorder(baum, baum.root());
                }

                static void preorder(Graph baum, String knoten) {
                    System.out.println("Besuche " + knoten);
                    for (String kind : baum.children(knoten)) {
                        preorder(baum, kind);
                    }
                }
            }
            """),
    INORDER("Bäume: Inorder (Binärbaum)", """
            modus bst
            start 8
            knoten 8
            knoten 3
            knoten 10
            knoten 1
            knoten 6
            knoten 4
            knoten 7
            knoten 14
            knoten 13
            kante 8 3
            kante 8 10
            kante 3 1
            kante 3 6
            kante 6 4
            kante 6 7
            kante 10 -
            kante 10 14
            kante 14 13
            """, """
            // Inorder: linker Teilbaum, Knoten, rechter Teilbaum.
            // In einem binären Suchbaum kommen die Werte so sortiert heraus.
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph baum = Lesson.graph(args);
                    inorder(baum, baum.root());
                }

                static void inorder(Graph baum, String knoten) {
                    if (knoten == null) {
                        return;
                    }
                    inorder(baum, baum.left(knoten));
                    System.out.println("Besuche " + knoten);
                    inorder(baum, baum.right(knoten));
                }
            }
            """),
    POSTORDER("Bäume: Postorder", """
            modus baum
            start A
            knoten A
            knoten B
            knoten C
            knoten D
            knoten E
            knoten F
            knoten G
            kante A B
            kante A C
            kante A D
            kante B E
            kante B F
            kante D G
            """, """
            // Postorder: erst alle Kinder (rekursiv), zuletzt der Knoten selbst.
            // So arbeitet man z. B. beim Löschen eines Baums oder Ausrechnen eines Termbaums.
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph baum = Lesson.graph(args);
                    postorder(baum, baum.root());
                }

                static void postorder(Graph baum, String knoten) {
                    for (String kind : baum.children(knoten)) {
                        postorder(baum, kind);
                    }
                    System.out.println("Besuche " + knoten);
                }
            }
            """),
    LEVELORDER("Bäume: Breitensuche im Baum (Ebenen)", """
            modus baum
            start A
            knoten A
            knoten B
            knoten C
            knoten D
            knoten E
            knoten F
            knoten G
            kante A B
            kante A C
            kante A D
            kante B E
            kante B F
            kante D G
            """, """
            // Breitensuche: Ebene für Ebene mit einer Warteschlange.
            // Ein Baum hat keine Kreise, deshalb braucht man keine besucht-Menge.
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph baum = Lesson.graph(args);
                    Queue<String> schlange = new ArrayDeque<>();
                    Map<String, Integer> ebene = new HashMap<>();
                    schlange.add(baum.root());
                    ebene.put(baum.root(), 0);

                    while (!schlange.isEmpty()) {
                        String knoten = schlange.remove();
                        System.out.println("Besuche " + knoten + " (Ebene " + ebene.get(knoten) + ")");
                        for (String kind : baum.children(knoten)) {
                            ebene.put(kind, ebene.get(knoten) + 1);
                            schlange.add(kind);
                        }
                    }
                }
            }
            """),
    HOEHE("Bäume: Höhe eines Baums (rekursiv)", """
            modus baum
            start A
            knoten A
            knoten B
            knoten C
            knoten D
            knoten E
            knoten F
            knoten G
            kante A B
            kante A C
            kante A D
            kante B E
            kante B F
            kante D G
            """, """
            // Höhe = Anzahl der Kanten auf dem längsten Weg von der Wurzel zu einem Blatt.
            // Ein Blatt hat die Höhe 0; sonst 1 + größte Höhe eines Kindes.
            import codeatlas.lesson.Graph;
            import codeatlas.lesson.Lesson;
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Graph baum = Lesson.graph(args);
                    if (!baum.isTree()) {
                        System.out.println("Achtung: Der Testgraph ist kein Baum.");
                    }
                    System.out.println("Höhe: " + hoehe(baum, baum.root()));
                }

                static int hoehe(Graph baum, String knoten) {
                    int groesste = -1;
                    for (String kind : baum.children(knoten)) {
                        groesste = Math.max(groesste, hoehe(baum, kind));
                    }
                    return groesste + 1;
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
            """),
    BUBBLE("Bubble Sort", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    int[] zahlen = { 5, 2, 4, 1 };
                    for (int runde = 0; runde < zahlen.length - 1; runde++) {
                        for (int i = 0; i < zahlen.length - 1 - runde; i++) {
                            if (zahlen[i] > zahlen[i + 1]) {
                                int tausch = zahlen[i];
                                zahlen[i] = zahlen[i + 1];
                                zahlen[i + 1] = tausch;
                            }
                        }
                    }
                    System.out.println(Arrays.toString(zahlen));
                }
            }
            """),
    SELECTION("Selection Sort", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    int[] zahlen = { 5, 2, 4, 1 };
                    for (int start = 0; start < zahlen.length - 1; start++) {
                        int kleinster = start;
                        for (int i = start + 1; i < zahlen.length; i++) {
                            if (zahlen[i] < zahlen[kleinster]) {
                                kleinster = i;
                            }
                        }
                        int tausch = zahlen[start];
                        zahlen[start] = zahlen[kleinster];
                        zahlen[kleinster] = tausch;
                    }
                    System.out.println(Arrays.toString(zahlen));
                }
            }
            """),
    INSERTION("Insertion Sort", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    int[] zahlen = { 5, 2, 4, 1 };
                    for (int i = 1; i < zahlen.length; i++) {
                        int merke = zahlen[i];
                        int j = i - 1;
                        while (j >= 0 && zahlen[j] > merke) {
                            zahlen[j + 1] = zahlen[j];
                            j--;
                        }
                        zahlen[j + 1] = merke;
                    }
                    System.out.println(Arrays.toString(zahlen));
                }
            }
            """),
    BINARY_SEARCH("Binäre Suche", """
            public class Main {
                public static void main(String[] args) {
                    int[] sortiert = { 2, 5, 8, 12, 16, 23, 38 };
                    int gesucht = 23;
                    int links = 0;
                    int rechts = sortiert.length - 1;
                    int fundstelle = -1;
                    while (links <= rechts) {
                        int mitte = (links + rechts) / 2;
                        if (sortiert[mitte] == gesucht) {
                            fundstelle = mitte;
                            break;
                        } else if (sortiert[mitte] < gesucht) {
                            links = mitte + 1;
                        } else {
                            rechts = mitte - 1;
                        }
                    }
                    System.out.println("Gefunden an Position " + fundstelle);
                }
            }
            """),
    TREE("Binärbaum einfügen", """
            public class Main {
                static class Knoten {
                    int wert;
                    Knoten links;
                    Knoten rechts;

                    Knoten(int wert) {
                        this.wert = wert;
                    }
                }

                public static void main(String[] args) {
                    Knoten wurzel = null;
                    int[] werte = { 8, 3, 10, 1, 6, 14 };
                    for (int wert : werte) {
                        wurzel = einfuegen(wurzel, wert);
                    }
                    System.out.println("Wurzel: " + wurzel.wert);
                }

                static Knoten einfuegen(Knoten knoten, int wert) {
                    if (knoten == null) {
                        return new Knoten(wert);
                    }
                    if (wert < knoten.wert) {
                        knoten.links = einfuegen(knoten.links, wert);
                    } else {
                        knoten.rechts = einfuegen(knoten.rechts, wert);
                    }
                    return knoten;
                }
            }
            """),
    LINKED_LIST("Verkettete Liste", """
            public class Main {
                static class Element {
                    String inhalt;
                    Element next;

                    Element(String inhalt) {
                        this.inhalt = inhalt;
                    }
                }

                public static void main(String[] args) {
                    Element kopf = null;
                    String[] namen = { "Ada", "Bea", "Cem" };
                    for (String name : namen) {
                        Element neu = new Element(name);
                        neu.next = kopf;
                        kopf = neu;
                    }
                    int laenge = 0;
                    for (Element aktuell = kopf; aktuell != null; aktuell = aktuell.next) {
                        laenge++;
                    }
                    System.out.println("Länge: " + laenge);
                }
            }
            """),
    FIBONACCI("Rekursion: Fibonacci", """
            public class Main {
                public static void main(String[] args) {
                    int ergebnis = fib(4);
                    System.out.println("fib(4) = " + ergebnis);
                }

                static int fib(int n) {
                    if (n <= 1) {
                        return n;
                    }
                    int links = fib(n - 1);
                    int rechts = fib(n - 2);
                    return links + rechts;
                }
            }
            """),
    HANOI("Rekursion: Türme von Hanoi", """
            public class Main {
                static int zuege = 0;

                public static void main(String[] args) {
                    hanoi(2, 'A', 'C', 'B');
                    System.out.println(zuege + " Züge");
                }

                static void hanoi(int n, char von, char nach, char hilfe) {
                    if (n == 0) {
                        return;
                    }
                    hanoi(n - 1, von, hilfe, nach);
                    zuege++;
                    System.out.println("Scheibe " + n + ": " + von + " -> " + nach);
                    hanoi(n - 1, hilfe, nach, von);
                }
            }
            """),
    MERGESORT("Rekursion: Mergesort", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    int[] zahlen = { 5, 2, 4, 1 };
                    mergeSort(zahlen, 0, zahlen.length - 1);
                    System.out.println(Arrays.toString(zahlen));
                }

                static void mergeSort(int[] a, int von, int bis) {
                    if (von >= bis) {
                        return;
                    }
                    int mitte = (von + bis) / 2;
                    mergeSort(a, von, mitte);
                    mergeSort(a, mitte + 1, bis);
                    int[] kopie = Arrays.copyOfRange(a, von, bis + 1);
                    int l = 0, r = mitte - von + 1, k = von;
                    while (l <= mitte - von && r < kopie.length) {
                        a[k++] = kopie[l] <= kopie[r] ? kopie[l++] : kopie[r++];
                    }
                    while (l <= mitte - von) a[k++] = kopie[l++];
                    while (r < kopie.length) a[k++] = kopie[r++];
                }
            }
            """),
    MAPS("Map, Gitter und Records", """
            import java.util.*;

            public class Main {
                record Punkt(int x, int y) {}

                public static void main(String[] args) {
                    Map<String, Integer> zaehler = new TreeMap<>();
                    for (String wort : "a b a c b a".split(" ")) {
                        zaehler.merge(wort, 1, Integer::sum);
                    }
                    int[][] gitter = new int[3][4];
                    for (int zeile = 0; zeile < 3; zeile++) {
                        for (int spalte = 0; spalte < 4; spalte++) {
                            gitter[zeile][spalte] = zeile * spalte;
                        }
                    }
                    Punkt p = new Punkt(2, 5);
                    StringBuilder text = new StringBuilder("Code");
                    text.append("Atlas");
                    PriorityQueue<Integer> warten = new PriorityQueue<>(List.of(7, 3, 9, 1));
                    System.out.println(zaehler + " " + p + " " + text + " " + warten.peek());
                }
            }
            """),
    ABI_LIST("Abitur: List durchlaufen und einfügen", """
            // NRW-Abiturklasse List: CodeAtlas ergänzt sie automatisch (ohne import, wie in der Klausur).
            public class Main {
                public static void main(String[] args) {
                    List<String> namen = new List<>();
                    namen.append("Ada");
                    namen.append("Grace");
                    namen.append("Linus");

                    // Vor "Grace" einfügen: erst das aktuelle Element setzen.
                    namen.toFirst();
                    namen.next();
                    namen.insert("Alan");

                    // Durchlaufen mit toFirst / hasAccess / next.
                    namen.toFirst();
                    while (namen.hasAccess()) {
                        System.out.println(namen.getContent());
                        namen.next();
                    }

                    // Das letzte Element entfernen: danach gibt es kein aktuelles Element mehr.
                    namen.toLast();
                    namen.remove();
                    System.out.println("Zugriff nach remove am Ende: " + namen.hasAccess());
                }
            }
            """),
    ABI_STACK("Abitur: Stack – Klammerprüfung", """
            // NRW-Abiturklasse Stack: push, pop, top, isEmpty.
            public class Main {
                public static void main(String[] args) {
                    System.out.println(pruefe("(a[b]{c})"));
                    System.out.println(pruefe("(a[b)]"));
                }

                static boolean pruefe(String text) {
                    Stack<Character> stapel = new Stack<>();
                    for (char zeichen : text.toCharArray()) {
                        if (zeichen == '(' || zeichen == '[' || zeichen == '{') {
                            stapel.push(zeichen);
                        } else if (zeichen == ')' || zeichen == ']' || zeichen == '}') {
                            if (stapel.isEmpty() || !passt(stapel.top(), zeichen)) {
                                return false;
                            }
                            stapel.pop();
                        }
                    }
                    return stapel.isEmpty();
                }

                static boolean passt(char auf, char zu) {
                    return auf == '(' && zu == ')' || auf == '[' && zu == ']' || auf == '{' && zu == '}';
                }
            }
            """),
    ABI_QUEUE("Abitur: Queue – Warteschlange", """
            // NRW-Abiturklasse Queue: enqueue, dequeue, front, isEmpty.
            public class Main {
                public static void main(String[] args) {
                    Queue<String> kasse = new Queue<>();
                    kasse.enqueue("Mia");
                    kasse.enqueue("Tom");
                    kasse.enqueue("Ela");
                    while (!kasse.isEmpty()) {
                        String kunde = kasse.front();
                        kasse.dequeue();
                        System.out.println("Bedient: " + kunde);
                    }
                }
            }
            """),
    ABI_BST("Abitur: BinarySearchTree mit ComparableContent", """
            // NRW-Abiturklassen BinarySearchTree und ComparableContent.
            public class Main {
                public static void main(String[] args) {
                    BinarySearchTree<Zahl> baum = new BinarySearchTree<>();
                    for (int wert : new int[] {50, 30, 70, 20, 40, 60, 80}) {
                        baum.insert(new Zahl(wert));
                    }
                    Zahl gefunden = baum.search(new Zahl(60));
                    System.out.println("60 gefunden: " + (gefunden != null));
                    System.out.println("55 gefunden: " + (baum.search(new Zahl(55)) != null));
                    System.out.print("Inorder:");
                    inorder(baum);
                    System.out.println();
                }

                static void inorder(BinarySearchTree<Zahl> baum) {
                    if (baum.isEmpty()) {
                        return;
                    }
                    inorder(baum.getLeftTree());
                    System.out.print(" " + baum.getContent().wert);
                    inorder(baum.getRightTree());
                }
            }

            class Zahl implements ComparableContent<Zahl> {
                final int wert;

                Zahl(int wert) {
                    this.wert = wert;
                }

                public boolean isGreater(Zahl other) {
                    return wert > other.wert;
                }

                public boolean isEqual(Zahl other) {
                    return wert == other.wert;
                }

                public boolean isLess(Zahl other) {
                    return wert < other.wert;
                }
            }
            """),
    ABI_GRAPH("Abitur: Graph – Tiefensuche mit Markierungen", """
            // NRW-Abiturklassen Graph, Vertex, Edge: Die Graphansicht zeigt markierte Knoten als besucht.
            public class Main {
                public static void main(String[] args) {
                    Graph graph = new Graph();
                    for (String id : new String[] {"A", "B", "C", "D", "E"}) {
                        graph.addVertex(new Vertex(id));
                    }
                    verbinde(graph, "A", "B", 4);
                    verbinde(graph, "A", "C", 2);
                    verbinde(graph, "B", "D", 5);
                    verbinde(graph, "C", "D", 8);
                    verbinde(graph, "D", "E", 3);

                    graph.setAllVertexMarks(false);
                    tiefensuche(graph, graph.getVertex("A"));
                    System.out.println("Alle besucht: " + graph.allVerticesMarked());
                }

                static void verbinde(Graph graph, String a, String b, double gewicht) {
                    graph.addEdge(new Edge(graph.getVertex(a), graph.getVertex(b), gewicht));
                }

                static void tiefensuche(Graph graph, Vertex knoten) {
                    knoten.setMark(true);
                    System.out.println("Besuche " + knoten.getID());
                    List<Vertex> nachbarn = graph.getNeighbours(knoten);
                    nachbarn.toFirst();
                    while (nachbarn.hasAccess()) {
                        Vertex nachbar = nachbarn.getContent();
                        if (!nachbar.isMarked()) {
                            graph.getEdge(knoten, nachbar).setMark(true);
                            tiefensuche(graph, nachbar);
                        }
                        nachbarn.next();
                    }
                }
            }
            """),
    ABI_DB("Abitur: DatabaseConnector – Abfrage", """
            // NRW-Abiturklassen DatabaseConnector und QueryResult. In CodeAtlas läuft die Abfrage gegen die
            // eingebaute Beispieldatenbank "schule"; IP, Port, Benutzer und Passwort werden ignoriert.
            public class Main {
                public static void main(String[] args) {
                    DatabaseConnector connector = new DatabaseConnector("localhost", 3306, "schule", "user", "geheim");
                    connector.executeStatement("SELECT name, klasse FROM schueler WHERE klasse = '10a' ORDER BY name");
                    QueryResult ergebnis = connector.getCurrentQueryResult();
                    if (ergebnis == null) {
                        System.out.println("Fehler: " + connector.getErrorMessage());
                        return;
                    }
                    String[][] daten = ergebnis.getData();
                    System.out.println(String.join(" | ", ergebnis.getColumnNames()));
                    for (int zeile = 0; zeile < ergebnis.getRowCount(); zeile++) {
                        System.out.println(daten[zeile][0] + " | " + daten[zeile][1]);
                    }
                    connector.executeStatement("SELECT * FROM gibtsnicht");
                    System.out.println("Fehlermeldung: " + connector.getErrorMessage());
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

    /** Beispiel mit Testgraph im Textformat (z. B. modus baum oder bst). */
    Examples(String title, String graphText, String source) {
        this.title = title;
        this.source = source;
        this.graph = GraphSpec.fromText(graphText);
    }

    /** Themen für das gegliederte Beispielmenü, in Menüreihenfolge. */
    public static final java.util.List<String> GROUPS =
            java.util.List.of("Grundlagen", "Sortieren und Suchen", "Rekursion", "Graphen", "Bäume", "Datenstrukturen", "NRW-Abitur");

    /** Thema dieses Beispiels (einer der Einträge aus {@link #GROUPS}). */
    public String group() {
        return switch (this) {
            case ARRAY -> "Grundlagen";
            case BUBBLE, SELECTION, INSERTION, BINARY_SEARCH -> "Sortieren und Suchen";
            case FIBONACCI, HANOI, MERGESORT -> "Rekursion";
            case BFS, DFS, DIJKSTRA, TOPOLOGISCH, KOMPONENTEN, KRUSKAL, PRIM -> "Graphen";
            case PREORDER, INORDER, POSTORDER, LEVELORDER, HOEHE, TREE -> "Bäume";
            case ABI_LIST, ABI_STACK, ABI_QUEUE, ABI_BST, ABI_GRAPH, ABI_DB -> "NRW-Abitur";
            default -> "Datenstrukturen";
        };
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
