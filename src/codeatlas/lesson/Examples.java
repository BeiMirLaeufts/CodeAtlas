package codeatlas.lesson;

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
            """);

    private final String title;
    private final String source;

    Examples(String title, String source) {
        this.title = title;
        this.source = source;
    }

    public String source() {
        return source;
    }

    @Override
    public String toString() {
        return title;
    }
}
