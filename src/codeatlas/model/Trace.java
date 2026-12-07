package codeatlas.model;

import java.util.List;
import java.util.Set;

public final class Trace {
    private Trace() {}

    public enum Kind {
        SCALAR("Wert"), OBJECT("Objekt"), QUEUE("Queue"), STACK("Stack"),
        ARRAY("Array"), LIST("Liste"), SET("Set"),
        MAP("Map"), GRID("Gitter"), TEXT("Text"), PRIORITY("Prioritätswarteschlange");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * ref ist die Objektnummer eines Objekts mit Feldern (siehe HeapObject), sonst 0.
     * rows enthält bei GRID die Zeilen des Gitters und bei MAP die Paare [Schlüssel, Wert].
     */
    public record Variable(String name, String type, Kind kind, String value, List<String> items,
                           long ref, List<List<String>> rows) {
        public Variable {
            items = List.copyOf(items);
            rows = rows.stream().<List<String>>map(List::copyOf).toList();
        }

        public Variable(String name, String type, Kind kind, String value, List<String> items) {
            this(name, type, kind, value, items, 0L, List.of());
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

    /** Ein Feld eines Objekts. ref ist die Nummer des Zielobjekts, 0 bei Werten und null. */
    public record Field(String name, String type, String value, long ref) {}

    /** Ein Objekt der eigenen Klassen (auch Records) mit seinen Feldern. */
    public record HeapObject(long id, String type, boolean record, List<Field> fields) {
        public HeapObject {
            fields = List.copyOf(fields);
        }

        public String simpleType() {
            return type.substring(Math.max(type.lastIndexOf('.'), type.lastIndexOf('$')) + 1);
        }
    }

    /** Ein Aufruf auf dem Aufrufstapel. args sind die Parameter, locals alle sichtbaren Variablen. */
    public record Frame(String method, int line, List<Variable> args, List<Variable> locals) {
        public Frame {
            args = List.copyOf(args);
            locals = List.copyOf(locals);
        }
    }

    public record Step(int line, String method, List<String> callStack, List<Variable> variables, GraphState graph,
                       List<HeapObject> heap, List<Frame> frames, List<Variable> statics) {
        public Step {
            callStack = List.copyOf(callStack);
            variables = List.copyOf(variables);
            heap = List.copyOf(heap);
            frames = List.copyOf(frames);
            statics = List.copyOf(statics);
        }

        public Step(int line, String method, List<String> callStack, List<Variable> variables, GraphState graph) {
            this(line, method, callStack, variables, graph, List.of(), List.of(), List.of());
        }

        public HeapObject object(long id) {
            return heap.stream().filter(object -> object.id() == id).findFirst().orElse(null);
        }

        public Variable variable(String name) {
            return variables.stream().filter(variable -> variable.name().equals(name)).findFirst().orElse(null);
        }
    }

    public record Result(List<Step> steps, String output, String message) {
        public Result {
            steps = List.copyOf(steps);
        }
    }
}
