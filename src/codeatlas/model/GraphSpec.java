package codeatlas.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

public record GraphSpec(List<String> nodes, List<Edge> edges, String start, boolean directed) {
    public record Edge(String from, String to) {
        public String key() {
            return from + ":" + to;
        }
    }

    public GraphSpec {
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
        if (nodes.isEmpty() || nodes.size() > 18 || new LinkedHashSet<>(nodes).size() != nodes.size()) {
            throw new IllegalArgumentException("Bitte 1 bis 18 unterschiedliche Knoten angeben.");
        }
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
            if (!nodes.contains(edge.from()) || !nodes.contains(edge.to()) || edge.from().equals(edge.to())) {
                throw new IllegalArgumentException("Kante benötigt zwei verschiedene vorhandene Knoten: "
                        + edge.from() + "–" + edge.to());
            }
            String key = edge.key();
            if (!directed && edge.from().compareTo(edge.to()) > 0) {
                key = new Edge(edge.to(), edge.from()).key();
            }
            if (!unique.add(key)) {
                throw new IllegalArgumentException("Kante doppelt angegeben: " + edge.from() + "–" + edge.to());
            }
        }
    }

    public static GraphSpec sample() {
        return parse("A B C D E", "A-B A-C B-D C-E", "A", false);
    }

    public static GraphSpec parse(String nodes, String edges, String start, boolean directed) {
        var result = new ArrayList<Edge>();
        for (String token : split(edges)) {
            String[] pair = token.split("-", -1);
            if (pair.length != 2 || pair[0].isEmpty() || pair[1].isEmpty()) {
                throw new IllegalArgumentException("Kanten im Format A-B eingeben: " + token);
            }
            result.add(new Edge(pair[0], pair[1]));
        }
        return new GraphSpec(split(nodes), result, start.strip(), directed);
    }

    private static List<String> split(String text) {
        return text.isBlank() ? List.of() : List.of(text.strip().split("[,\\s]+"));
    }

    public String edgeText() {
        return String.join(" ", edges.stream().map(edge -> edge.from() + "-" + edge.to()).toList());
    }

    public String encode() {
        String text = String.join(" ", nodes) + "\n" + edgeText() + "\n" + start + "\n" + directed;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    public static GraphSpec decode(String encoded) {
        String text = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        String[] parts = text.split("\n", -1);
        return parse(parts[0], parts[1], parts[2], Boolean.parseBoolean(parts[3]));
    }
}
