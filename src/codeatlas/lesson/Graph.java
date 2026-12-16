package codeatlas.lesson;

import codeatlas.model.GraphSpec;

import java.util.AbstractList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/**
 * Testgraph für Schülerprogramme. Alle Listen behalten die Reihenfolge, in der die Kanten
 * im Testgraph stehen; bei Bäumen ist das die Reihenfolge der Kinder (von links nach rechts).
 */
public final class Graph {
    /** Kante mit Gewicht, wie sie edges() liefert. */
    public record Edge(String from, String to, int weight) {}

    private final Map<String, List<String>> adjacency = new LinkedHashMap<>();
    private final Map<String, Integer> weights = new LinkedHashMap<>();
    private final List<Edge> edgeList = new ArrayList<>();
    private final boolean directed;
    private final String root;
    private final boolean binarySearchTree;
    private final java.util.Set<String> leftGaps;
    private final Map<String, String> parent = new LinkedHashMap<>();
    private final boolean tree;
    // Read by the debugger when the student program is paused.
    private final String[] testedEdges;
    private int testedCount;
    private String lastFrom;
    private String lastTo;
    private int readCount;

    Graph(GraphSpec spec) {
        directed = spec.directed();
        for (String node : spec.nodes()) {
            adjacency.put(node, new ArrayList<>());
        }
        for (GraphSpec.Edge edge : spec.edges()) {
            adjacency.get(edge.from()).add(edge.to());
            weights.put(edge.from() + ":" + edge.to(), edge.weight());
            edgeList.add(new Edge(edge.from(), edge.to(), edge.weight()));
            if (!spec.directed()) {
                adjacency.get(edge.to()).add(edge.from());
                weights.put(edge.to() + ":" + edge.from(), edge.weight());
            }
        }
        testedEdges = new String[spec.edges().size() * (spec.directed() ? 1 : 2)];
        root = spec.start();
        binarySearchTree = spec.mode() == GraphSpec.Mode.BST;
        leftGaps = new HashSet<>(spec.leftGaps());
        tree = buildParents();
    }

    /** Ermittelt per Breitensuche ab der Wurzel, wer wessen Elternknoten ist; wahr, wenn das ein Baum ist. */
    private boolean buildParents() {
        var seen = new HashSet<String>();
        var queue = new ArrayDeque<String>();
        seen.add(root);
        queue.add(root);
        boolean ok = true;
        while (!queue.isEmpty()) {
            String node = queue.remove();
            for (String next : adjacency.get(node)) {
                if (next.equals(parent.get(node)) && !directed) continue;
                if (seen.add(next)) {
                    parent.put(next, node);
                    queue.add(next);
                } else {
                    ok = false;
                }
            }
        }
        return ok && seen.size() == adjacency.size() && edgeList.size() == adjacency.size() - 1;
    }

    /** Die Wurzel des Baums (der Startknoten des Testgraphen). */
    public String root() {
        return root;
    }

    /**
     * Die Kinder eines Knotens in ihrer Reihenfolge (von links nach rechts).
     * Ein Blatt hat eine leere Liste.
     */
    public List<String> children(String node) {
        var children = new ArrayList<String>();
        for (String next : adjacency(node)) {
            if (node.equals(parent.get(next))) children.add(next);
        }
        return new Neighbors(node, children);
    }

    /** Linkes Kind eines Binärbaums oder null, wenn es fehlt. */
    public String left(String node) {
        List<String> children = children(node);
        if (leftGaps.contains(node) || children.isEmpty()) return null;
        return children.get(0);
    }

    /** Rechtes Kind eines Binärbaums oder null, wenn es fehlt. */
    public String right(String node) {
        List<String> children = children(node);
        int index = leftGaps.contains(node) ? 0 : 1;
        return children.size() > index ? children.get(index) : null;
    }

    /** Wahr, wenn jeder Knoten genau einmal von der Wurzel aus erreichbar ist (keine Kreise, alles verbunden). */
    public boolean isTree() {
        return tree;
    }

    /** Wahr, wenn der Testgraph im Modus „bst“ (binärer Suchbaum) gebaut wurde. */
    public boolean isBinarySearchTree() {
        return binarySearchTree;
    }

    private List<String> adjacency(String node) {
        List<String> list = adjacency.get(node);
        if (list == null) throw new IllegalArgumentException("Unbekannter Knoten: " + node);
        return list;
    }

    public List<String> nodes() {
        return List.copyOf(adjacency.keySet());
    }

    /** Alle Kanten (bei ungerichteten Graphen jede nur einmal) mit ihrem Gewicht. */
    public List<Edge> edges() {
        return List.copyOf(edgeList);
    }

    public boolean directed() {
        return directed;
    }

    /** Gewicht der Kante von from nach to (1, wenn der Graph ungewichtet ist). */
    public int weight(String from, String to) {
        Integer weight = weights.get(from + ":" + to);
        if (weight == null) {
            throw new IllegalArgumentException("Keine Kante von " + from + " nach " + to);
        }
        return weight;
    }

    /** Gets a read-only list. Reading a neighbor records the directed access. */
    public List<String> neighbors(String node) {
        List<String> neighbors = adjacency.get(node);
        if (neighbors == null) {
            throw new IllegalArgumentException("Unbekannter Knoten: " + node);
        }
        return new Neighbors(node, neighbors);
    }

    private void recordRead(String from, String to) {
        lastFrom = from;
        lastTo = to;
        readCount++;
        String edge = from + ":" + to;
        for (int i = 0; i < testedCount; i++) {
            if (testedEdges[i].equals(edge)) {
                return;
            }
        }
        testedEdges[testedCount++] = edge;
    }

    private final class Neighbors extends AbstractList<String> implements RandomAccess {
        private final String node;
        private final List<String> values;

        private Neighbors(String node, List<String> values) {
            this.node = node;
            this.values = values;
        }

        @Override
        public String get(int index) {
            String neighbor = values.get(index);
            recordRead(node, neighbor);
            return neighbor;
        }

        @Override
        public int size() {
            return values.size();
        }
    }
}
