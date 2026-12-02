package codeatlas.lesson;

import codeatlas.model.GraphSpec;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

public final class Graph {
    private final Map<String, List<String>> adjacency = new LinkedHashMap<>();
    // Read by the debugger when the student program is paused.
    private final String[] testedEdges;
    private int testedCount;
    private String lastFrom;
    private String lastTo;
    private int readCount;

    Graph(GraphSpec spec) {
        for (String node : spec.nodes()) {
            adjacency.put(node, new ArrayList<>());
        }
        for (GraphSpec.Edge edge : spec.edges()) {
            adjacency.get(edge.from()).add(edge.to());
            if (!spec.directed()) {
                adjacency.get(edge.to()).add(edge.from());
            }
        }
        testedEdges = new String[spec.edges().size() * (spec.directed() ? 1 : 2)];
    }

    public List<String> nodes() {
        return List.copyOf(adjacency.keySet());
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
