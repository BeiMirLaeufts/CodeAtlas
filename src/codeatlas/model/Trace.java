package codeatlas.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Trace {
    private Trace() {}

    public enum Kind {
        SCALAR("Wert"), OBJECT("Objekt"), QUEUE("Queue"), STACK("Stack"),
        ARRAY("Array"), LIST("Liste"), SET("Set");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Variable(String name, String type, Kind kind, String value, List<String> items) {
        public Variable {
            items = List.copyOf(items);
        }

        public boolean collection() {
            return kind != Kind.SCALAR && kind != Kind.OBJECT;
        }
    }

    public record GraphState(String from, String to, int readCount, Set<String> testedEdges) {
        public static final GraphState EMPTY = new GraphState("", "", 0, Set.of());

        public GraphState {
            testedEdges = Set.copyOf(testedEdges);
        }
    }

    public record TreeNode(String label, Long left, Long right) {}

    public record TreeState(boolean rootVisible, Long root, Map<Long, TreeNode> nodes, Long active,
                            boolean nullActive, List<Long> stackNodes, Set<Long> visited, boolean truncated) {
        public static final TreeState EMPTY = new TreeState(false, null, Map.of(), null, false,
                List.of(), Set.of(), false);

        public TreeState {
            nodes = Map.copyOf(nodes);
            stackNodes = List.copyOf(stackNodes);
            visited = Set.copyOf(visited);
        }
    }

    public record Step(int line, String method, int callDepth, List<String> callStack, List<Variable> variables,
                       GraphState graph, TreeState tree) {
        public Step {
            callStack = List.copyOf(callStack);
            variables = List.copyOf(variables);
        }

        public Variable variable(String name) {
            return variables.stream().filter(variable -> variable.name().equals(name)).findFirst().orElse(null);
        }
    }

    public record Result(List<Step> steps, String output, String message) {
        public Result {
            steps = List.copyOf(steps);
        }

        /** First recorded step after the current one at or below the requested stack depth. */
        public int nextAtDepth(int current, int maximumDepth) {
            for (int i = current + 1; i < steps.size(); i++) {
                if (steps.get(i).callDepth() <= maximumDepth) return i;
            }
            return -1;
        }
    }
}
