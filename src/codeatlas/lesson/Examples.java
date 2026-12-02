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
