package codeatlas.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public record GraphSpec(List<String> nodes, List<Edge> edges, String start, boolean directed,
                        Map<String, Pos> positions, Mode mode) {
    /** Platzhalter-Kind im binären Suchbaum: Kante {@code P -} steht für ein fehlendes linkes Kind. */
    public static final String PLACEHOLDER = "-";

    /** Art des Testgraphen; Bäume sind gerichtet (Eltern → Kind), der Startknoten ist die Wurzel. */
    public enum Mode {
        GRAPH("graph", "Graph"), TREE("baum", "Baum"), BST("bst", "Binärer Suchbaum");

        private final String keyword;
        private final String label;

        Mode(String keyword, String label) {
            this.keyword = keyword;
            this.label = label;
        }

        public String keyword() {
            return keyword;
        }

        public String label() {
            return label;
        }

        public static Mode of(String keyword) {
            for (Mode mode : values()) {
                if (mode.keyword.equalsIgnoreCase(keyword)) return mode;
            }
            throw new IllegalArgumentException("modus graph, baum oder bst erwartet");
        }
    }

    public static final int MAX_NODES = 26;
    public static final int MAX_WEIGHT = 9999;

    /** Kante mit Gewicht (Standard 1). */
    public record Edge(String from, String to, int weight) {
        public Edge(String from, String to) {
            this(from, to, 1);
        }

        public String key() {
            return from + ":" + to;
        }
    }

    /** Relative Position eines Knotens in der Zeichenfläche (0 bis 1). */
    public record Pos(double x, double y) {}

    public GraphSpec(List<String> nodes, List<Edge> edges, String start, boolean directed) {
        this(nodes, edges, start, directed, Map.of());
    }

    public GraphSpec(List<String> nodes, List<Edge> edges, String start, boolean directed,
                     Map<String, Pos> positions) {
        this(nodes, edges, start, directed, positions, Mode.GRAPH);
    }

    public GraphSpec {
        mode = mode == null ? Mode.GRAPH : mode;
        if (mode != Mode.GRAPH) directed = true;
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
        if (nodes.isEmpty() || nodes.size() > MAX_NODES || new LinkedHashSet<>(nodes).size() != nodes.size()) {
            throw new IllegalArgumentException("Bitte 1 bis " + MAX_NODES + " unterschiedliche Knoten angeben.");
        }
        var kept = new LinkedHashMap<String, Pos>();
        for (String node : nodes) {
            Pos pos = positions.get(node);
            if (pos != null) kept.put(node, pos);
        }
        positions = Collections.unmodifiableMap(kept);
        for (String node : nodes) {
            if (!node.matches("[A-Za-z0-9_]{1,12}")) {
                throw new IllegalArgumentException("Knotenname ungültig: " + node);
            }
        }
        if (!nodes.contains(Objects.requireNonNull(start))) {
            throw new IllegalArgumentException("Der Startknoten muss im Graphen vorkommen.");
        }
        var unique = new LinkedHashSet<String>();
        for (Edge edge : edges) {
            if (mode == Mode.BST && PLACEHOLDER.equals(edge.to()) && nodes.contains(edge.from())) {
                if (!unique.add(edge.key())) throw new IllegalArgumentException("Platzhalter doppelt bei " + edge.from());
                continue;
            }
            if (!nodes.contains(edge.from()) || !nodes.contains(edge.to()) || edge.from().equals(edge.to())) {
                throw new IllegalArgumentException("Kante benötigt zwei verschiedene vorhandene Knoten: "
                        + edge.from() + "–" + edge.to());
            }
            String key = edge.key();
            if (!directed && edge.from().compareTo(edge.to()) > 0) {
                key = new Edge(edge.to(), edge.from()).key();
            }
            if (outOfRange(edge.weight())) {
                throw new IllegalArgumentException("Gewicht außerhalb von ±" + MAX_WEIGHT + ": " + edge.weight());
            }
            if (!unique.add(key)) {
                throw new IllegalArgumentException("Kante doppelt angegeben: " + edge.from() + "–" + edge.to());
            }
        }
        if (mode != Mode.GRAPH) {
            String problem = Trees.problem(nodes, edges, start, mode);
            if (problem != null) throw new IllegalArgumentException(problem);
        }
    }

    /** Math.abs(Integer.MIN_VALUE) bleibt negativ; deshalb wird beidseitig verglichen. */
    public static boolean outOfRange(int weight) {
        return weight > MAX_WEIGHT || weight < -MAX_WEIGHT;
    }

    public static GraphSpec sample() {
        return parse("A B C D E", "A-B A-C B-D C-E", "A", false);
    }

    public static GraphSpec parse(String nodes, String edges, String start, boolean directed) {
        var result = new ArrayList<Edge>();
        for (String token : split(edges)) {
            String[] weighted = token.split(":", -1);
            String[] pair = weighted[0].split("-", -1);
            if (weighted.length > 2 || pair.length != 2 || pair[0].isEmpty() || pair[1].isEmpty()) {
                throw new IllegalArgumentException("Kanten im Format A-B oder A-B:3 eingeben: " + token);
            }
            int weight = 1;
            if (weighted.length == 2) {
                try {
                    weight = Integer.parseInt(weighted[1]);
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Gewicht ist keine ganze Zahl: " + token);
                }
            }
            result.add(new Edge(pair[0], pair[1], weight));
        }
        return new GraphSpec(split(nodes), result, start.strip(), directed);
    }

    private static List<String> split(String text) {
        return text.isBlank() ? List.of() : List.of(text.strip().split("[,\\s]+"));
    }

    public String edgeText() {
        return String.join(" ", edges.stream().map(edge -> edge.from() + "-" + edge.to()
                + (edge.weight() == 1 ? "" : ":" + edge.weight())).toList());
    }

    /** Wahr, sobald mindestens eine Kante ein anderes Gewicht als 1 hat. */
    public boolean weighted() {
        return edges.stream().anyMatch(edge -> edge.weight() != 1);
    }

    public GraphSpec withPositions(Map<String, Pos> positions) {
        return new GraphSpec(nodes, edges, start, directed, positions, mode);
    }

    public GraphSpec withMode(Mode mode) {
        return new GraphSpec(nodes, edges, start, directed, positions, mode);
    }

    /** Lesbares Textformat für Export und Import (Zeilen: gerichtet, start, knoten, kante). */
    public String toText() {
        var text = new StringBuilder("# CodeAtlas-Graph\n");
        if (mode != Mode.GRAPH) text.append("modus ").append(mode.keyword()).append('\n');
        text.append("gerichtet ").append(directed ? "ja" : "nein").append('\n');
        text.append("start ").append(start).append('\n');
        for (String node : nodes) {
            text.append("knoten ").append(node);
            Pos pos = positions.get(node);
            if (pos != null) {
                text.append(String.format(Locale.ROOT, " %.3f %.3f", pos.x(), pos.y()));
            }
            text.append('\n');
        }
        for (Edge edge : edges) {
            text.append("kante ").append(edge.from()).append(' ').append(edge.to());
            if (edge.weight() != 1) text.append(' ').append(edge.weight());
            text.append('\n');
        }
        return text.toString();
    }

    public static GraphSpec fromText(String text) {
        return fromText(text, Mode.GRAPH);
    }

    /** Wie {@link #fromText(String)}; ohne Zeile {@code modus} gilt fallback. */
    public static GraphSpec fromText(String text, Mode fallback) {
        Mode mode = fallback;
        var nodes = new ArrayList<String>();
        var edges = new ArrayList<Edge>();
        var positions = new LinkedHashMap<String, Pos>();
        String start = null;
        boolean directed = false;
        int number = 0;
        for (String raw : text.split("\\R", -1)) {
            number++;
            String line = raw.strip();
            int comment = line.indexOf('#');
            if (comment >= 0) line = line.substring(0, comment).strip();
            if (line.isEmpty()) continue;
            String[] part = line.split("\\s+");
            try {
                switch (part[0].toLowerCase(Locale.ROOT)) {
                    case "modus" -> mode = part.length == 2 ? Mode.of(part[1]) : Mode.of("");
                    case "gerichtet" -> directed = part.length == 2
                            && List.of("ja", "true", "1").contains(part[1].toLowerCase(Locale.ROOT));
                    case "start" -> start = part.length == 2 ? part[1] : fail("start braucht genau einen Namen");
                    case "knoten" -> {
                        if (part.length != 2 && part.length != 4) fail("knoten NAME [x y]");
                        nodes.add(part[1]);
                        if (part.length == 4) {
                            positions.put(part[1], new Pos(clamp(Double.parseDouble(part[2])),
                                    clamp(Double.parseDouble(part[3]))));
                        }
                    }
                    case "kante" -> {
                        if (part.length != 3 && part.length != 4) fail("kante VON NACH [gewicht]");
                        edges.add(new Edge(part[1], part[2], part.length == 4 ? Integer.parseInt(part[3]) : 1));
                    }
                    default -> fail("unbekanntes Stichwort „" + part[0] + "“");
                }
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Zeile " + number + ": Zahl erwartet.");
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Zeile " + number + ": " + exception.getMessage());
            }
        }
        if (nodes.isEmpty()) throw new IllegalArgumentException("Der Text enthält keine Knoten.");
        return new GraphSpec(nodes, edges, start == null ? nodes.getFirst() : start, directed, positions, mode);
    }

    private static String fail(String message) {
        throw new IllegalArgumentException(message);
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    public String encode() {
        if (mode != Mode.GRAPH) {
            // Bäume brauchen Modus und Platzhalter; dafür reicht das lesbare Textformat.
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    withPositions(Map.of()).toText().getBytes(StandardCharsets.UTF_8));
        }
        String text = String.join(" ", nodes) + "\n" + edgeText() + "\n" + start + "\n" + directed;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    public static GraphSpec decode(String encoded) {
        String text = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        if (text.startsWith("# CodeAtlas-Graph")) return fromText(text);
        String[] parts = text.split("\n", -1);
        return parse(parts[0], parts[1], parts[2], Boolean.parseBoolean(parts[3]));
    }
}
