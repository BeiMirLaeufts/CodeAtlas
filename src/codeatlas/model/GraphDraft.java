package codeatlas.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Veränderbarer Graph für den grafischen Editor. Alle Änderungen prüfen sofort, damit am Ende
 * jeder Zustand in einen gültigen {@link GraphSpec} übersetzt werden kann.
 */
public final class GraphDraft {
    private final Map<String, GraphSpec.Pos> nodes = new LinkedHashMap<>();
    private final List<GraphSpec.Edge> edges = new ArrayList<>();
    private String start = "";
    private boolean directed;
    private GraphSpec.Mode mode = GraphSpec.Mode.GRAPH;

    public static GraphDraft of(GraphSpec spec) {
        var draft = new GraphDraft();
        draft.directed = spec.directed();
        draft.mode = spec.mode();
        var fallback = spec.positions().size() == spec.nodes().size() ? null
                : spec.mode() == GraphSpec.Mode.BST ? Trees.Bst.of(spec).layout()
                : spec.mode() == GraphSpec.Mode.TREE ? Trees.Tree.of(spec).layout() : circle(spec.nodes());
        for (String node : spec.nodes()) {
            draft.nodes.put(node, fallback == null ? spec.positions().get(node) : fallback.get(node));
        }
        draft.edges.addAll(spec.treeEdges());
        draft.start = spec.start();
        return draft;
    }

    /** Knoten gleichmäßig auf einem Kreis, wenn keine eigenen Positionen vorliegen. */
    public static Map<String, GraphSpec.Pos> circle(List<String> names) {
        var result = new LinkedHashMap<String, GraphSpec.Pos>();
        for (int i = 0; i < names.size(); i++) {
            double angle = -Math.PI / 2 + 2 * Math.PI * i / Math.max(1, names.size());
            result.put(names.get(i), new GraphSpec.Pos(0.5 + 0.38 * Math.cos(angle), 0.5 + 0.38 * Math.sin(angle)));
        }
        return result;
    }

    public List<String> nodes() {
        return List.copyOf(nodes.keySet());
    }

    public GraphSpec.Pos position(String node) {
        return nodes.get(node);
    }

    public List<GraphSpec.Edge> edges() {
        return List.copyOf(edges);
    }

    public String start() {
        return start;
    }

    public boolean directed() {
        return directed;
    }

    public GraphSpec.Mode mode() {
        return mode;
    }

    /** Wechselt nur die Kennzeichnung; Baum-Modi setzen gerichtete Kanten voraus. */
    public void setMode(GraphSpec.Mode mode) {
        this.mode = mode;
        if (mode != GraphSpec.Mode.GRAPH) directed = true;
    }

    /** Freier Name: A, B, … Z, danach K27, K28 … */
    public String nextName() {
        for (char letter = 'A'; letter <= 'Z'; letter++) {
            if (!nodes.containsKey(String.valueOf(letter))) return String.valueOf(letter);
        }
        int number = nodes.size() + 1;
        while (nodes.containsKey("K" + number)) number++;
        return "K" + number;
    }

    /** Legt einen Knoten an und liefert seinen Namen. */
    public String addNode(double x, double y) {
        if (nodes.size() >= GraphSpec.MAX_NODES) {
            throw new IllegalArgumentException("Es sind höchstens " + GraphSpec.MAX_NODES + " Knoten möglich.");
        }
        String name = nextName();
        nodes.put(name, new GraphSpec.Pos(clamp(x), clamp(y)));
        if (start.isEmpty()) start = name;
        return name;
    }

    public void move(String node, double x, double y) {
        if (nodes.containsKey(node)) nodes.put(node, new GraphSpec.Pos(clamp(x), clamp(y)));
    }

    public void removeNode(String node) {
        if (nodes.remove(node) == null) return;
        edges.removeIf(edge -> edge.from().equals(node) || edge.to().equals(node));
        if (start.equals(node)) start = nodes.isEmpty() ? "" : nodes.keySet().iterator().next();
    }

    public void rename(String old, String name) {
        name = name.strip();
        if (old.equals(name)) return;
        if (!nodes.containsKey(old)) throw new IllegalArgumentException("Unbekannter Knoten: " + old);
        if (!name.matches("[A-Za-z0-9_]{1,12}")) {
            throw new IllegalArgumentException("Knotenname ungültig (1 bis 12 Buchstaben, Ziffern oder _): " + name);
        }
        if (nodes.containsKey(name)) throw new IllegalArgumentException("Der Name " + name + " ist schon vergeben.");
        var renamed = new LinkedHashMap<String, GraphSpec.Pos>();
        for (var entry : nodes.entrySet()) {
            renamed.put(entry.getKey().equals(old) ? name : entry.getKey(), entry.getValue());
        }
        nodes.clear();
        nodes.putAll(renamed);
        for (int i = 0; i < edges.size(); i++) {
            var edge = edges.get(i);
            edges.set(i, new GraphSpec.Edge(edge.from().equals(old) ? name : edge.from(),
                    edge.to().equals(old) ? name : edge.to(), edge.weight()));
        }
        if (start.equals(old)) start = name;
    }

    public void setStart(String node) {
        if (!nodes.containsKey(node)) throw new IllegalArgumentException("Unbekannter Knoten: " + node);
        start = node;
    }

    public boolean hasEdge(String from, String to) {
        return indexOf(from, to) >= 0;
    }

    private int indexOf(String from, String to) {
        for (int i = 0; i < edges.size(); i++) {
            var edge = edges.get(i);
            if (edge.from().equals(from) && edge.to().equals(to)
                    || !directed && edge.from().equals(to) && edge.to().equals(from)) return i;
        }
        return -1;
    }

    public void addEdge(String from, String to, int weight) {
        if (!nodes.containsKey(from) || !nodes.containsKey(to)) {
            throw new IllegalArgumentException("Eine Kante braucht zwei vorhandene Knoten.");
        }
        if (from.equals(to)) throw new IllegalArgumentException("Schleifen (Kante von einem Knoten zu sich selbst) sind nicht möglich.");
        if (GraphSpec.outOfRange(weight)) {
            throw new IllegalArgumentException("Gewicht außerhalb von ±" + GraphSpec.MAX_WEIGHT + ".");
        }
        if (hasEdge(from, to)) throw new IllegalArgumentException("Die Kante " + from + "–" + to + " gibt es schon.");
        edges.add(new GraphSpec.Edge(from, to, weight));
    }

    public void removeEdge(String from, String to) {
        int index = indexOf(from, to);
        if (index >= 0) edges.remove(index);
    }

    public void setWeight(String from, String to, int weight) {
        int index = indexOf(from, to);
        if (index < 0) throw new IllegalArgumentException("Keine Kante " + from + "–" + to);
        if (GraphSpec.outOfRange(weight)) {
            throw new IllegalArgumentException("Gewicht außerhalb von ±" + GraphSpec.MAX_WEIGHT + ".");
        }
        var edge = edges.get(index);
        edges.set(index, new GraphSpec.Edge(edge.from(), edge.to(), weight));
    }

    /** Dreht die Richtung einer Kante um (nur bei gerichteten Graphen sichtbar). */
    public void reverseEdge(String from, String to) {
        int index = indexOf(from, to);
        if (index < 0) return;
        var edge = edges.get(index);
        if (hasEdge(edge.to(), edge.from()) && directed) {
            throw new IllegalArgumentException("Die Gegenkante gibt es schon.");
        }
        edges.set(index, new GraphSpec.Edge(edge.to(), edge.from(), edge.weight()));
    }

    /** Wechselt zwischen gerichtet und ungerichtet; gegenläufige Kanten verschmelzen beim Ungerichteten. */
    public void setDirected(boolean directed) {
        this.directed = directed;
        if (directed) return;
        var kept = new ArrayList<GraphSpec.Edge>();
        for (var edge : edges) {
            boolean duplicate = kept.stream().anyMatch(other -> other.from().equals(edge.from()) && other.to().equals(edge.to())
                    || other.from().equals(edge.to()) && other.to().equals(edge.from()));
            if (!duplicate) kept.add(edge);
        }
        edges.clear();
        edges.addAll(kept);
    }

    public GraphSpec toSpec() {
        if (nodes.isEmpty()) throw new IllegalArgumentException("Der Graph braucht mindestens einen Knoten.");
        return new GraphSpec(new ArrayList<>(nodes.keySet()), edges, start.isEmpty() ? nodes.keySet().iterator().next() : start,
                directed, nodes, mode);
    }

    private static double clamp(double value) {
        return Math.max(0.02, Math.min(0.98, value));
    }
}
