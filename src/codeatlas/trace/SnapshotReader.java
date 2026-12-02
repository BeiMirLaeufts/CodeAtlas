package codeatlas.trace;

import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import codeatlas.model.Trace.TreeState;
import codeatlas.model.TreeSpec;
import com.sun.jdi.AbsentInformationException;
import com.sun.jdi.ArrayReference;
import com.sun.jdi.IntegerValue;
import com.sun.jdi.IncompatibleThreadStateException;
import com.sun.jdi.ObjectReference;
import com.sun.jdi.StackFrame;
import com.sun.jdi.StringReference;
import com.sun.jdi.ThreadReference;
import com.sun.jdi.Value;
import com.sun.jdi.VirtualMachine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

final class SnapshotReader {
    private static final int MAX_ITEMS = 30;
    private static final int MAX_FRAMES = 48;
    private final TreeReader trees;

    SnapshotReader(TreeSpec tree) {
        trees = new TreeReader(tree, this::describe);
    }

    Step capture(ThreadReference thread, VirtualMachine vm, String fileName)
            throws AbsentInformationException, IncompatibleThreadStateException {
        List<StackFrame> frames = thread.frames();
        StackFrame frame = frames.getFirst();
        var userFrames = new ArrayList<StackFrame>();
        for (StackFrame entry : frames) {
            try {
                if (entry.location().sourceName().equals(fileName)) {
                    userFrames.add(entry);
                }
            } catch (AbsentInformationException ignored) {
                // A library or JVM frame has no source associated with the lesson.
            }
        }
        TreeState tree = trees.capture(userFrames);
        var locals = new ArrayList<Variable>();
        try {
            var visible = frame.visibleVariables();
            var values = frame.getValues(visible);
            for (var local : visible) {
                locals.add(read(local.name(), local.typeName(), values.get(local), tree));
            }
        } catch (AbsentInformationException ignored) {
            // A compiled method with no locals can omit its local-variable table.
        }
        List<String> callStack = userFrames.stream().limit(MAX_FRAMES).map(entry -> call(entry, tree)).toList();
        return new Step(frame.location().lineNumber(), frame.location().method().name(),
                userFrames.size(), callStack, locals, graph(vm), tree);
    }

    private String call(StackFrame frame, TreeState tree) {
        var location = frame.location();
        String method = location.method().name();
        String arguments = "";
        if (tree.rootVisible() && !method.equals("main")) {
            arguments = String.join(", ", frame.getArgumentValues().stream().map(value -> {
                if (value instanceof ObjectReference object) {
                    var node = tree.nodes().get(object.uniqueID());
                    if (node != null) return node.label();
                }
                return describe(value);
            }).toList());
        }
        return method + "(" + arguments + ") · Z. " + location.lineNumber();
    }

    private Variable read(String name, String declaredType, Value value, TreeState tree) {
        if (value instanceof ArrayReference array) {
            return collection(name, declaredType, Kind.ARRAY, arrayItems(array, array.length()));
        }
        if (value instanceof ObjectReference object) {
            var treeNode = tree.nodes().get(object.uniqueID());
            if (treeNode != null) {
                return new Variable(name, declaredType, Kind.OBJECT,
                        treeNode.label() + " · #" + object.uniqueID(), List.of());
            }
            String type = value.type().name();
            return switch (type) {
                case "java.util.ArrayDeque" -> collection(name, declaredType,
                        declaredType.equals("java.util.Queue") ? Kind.QUEUE : Kind.LIST, deque(object));
                case "java.util.Stack" -> collection(name, declaredType, Kind.STACK,
                        arrayItems(field(object, "elementData"), number(field(object, "elementCount"))));
                case "java.util.ArrayList" -> collection(name, declaredType, Kind.LIST,
                        arrayItems(field(object, "elementData"), number(field(object, "size"))));
                case "java.util.Arrays$ArrayList" -> {
                    var items = (ArrayReference) field(object, "a");
                    yield collection(name, declaredType, Kind.LIST, arrayItems(items, items.length()));
                }
                case "java.util.LinkedList" -> collection(name, declaredType,
                        declaredType.equals("java.util.Queue") ? Kind.QUEUE : Kind.LIST,
                        chain(field(object, "first"), "item", "next"));
                case "java.util.LinkedHashSet" -> collection(name, declaredType, Kind.SET,
                        chain(field(field(object, "map"), "head"), "key", "after"));
                case "java.util.HashSet" -> collection(name, declaredType, Kind.SET,
                        hashKeys(field(field(object, "map"), "table")));
                default -> new Variable(name, declaredType, scalar(object) ? Kind.SCALAR : Kind.OBJECT,
                        describe(value), List.of());
            };
        }
        return new Variable(name, declaredType, Kind.SCALAR, describe(value), List.of());
    }

    private Variable collection(String name, String type, Kind kind, List<String> items) {
        return new Variable(name, type, kind, "[" + String.join(", ", items) + "]", items);
    }

    private List<String> deque(ObjectReference deque) {
        var array = (ArrayReference) field(deque, "elements");
        int head = number(field(deque, "head"));
        int tail = number(field(deque, "tail"));
        int length = array.length();
        int size = (tail - head + length) % length;
        var items = new ArrayList<String>();
        for (int i = 0; i < Math.min(size, MAX_ITEMS); i++) {
            items.add(describe(array.getValue((head + i) % length)));
        }
        if (size > MAX_ITEMS) {
            items.add("…");
        }
        return items;
    }

    private List<String> arrayItems(Value value, int size) {
        if (!(value instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<>(array.getValues(0, Math.min(size, MAX_ITEMS)).stream()
                .map(this::describe).toList());
        if (size > MAX_ITEMS) {
            items.add("…");
        }
        return items;
    }

    private List<String> chain(Value first, String itemField, String nextField) {
        var items = new ArrayList<String>();
        Value next = first;
        while (next instanceof ObjectReference && items.size() < MAX_ITEMS) {
            items.add(describe(field(next, itemField)));
            next = field(next, nextField);
        }
        if (next != null) {
            items.add("…");
        }
        return items;
    }

    private List<String> hashKeys(Value table) {
        if (!(table instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<String>();
        int scanLimit = Math.min(array.length(), 512);
        for (Value bucket : array.getValues(0, scanLimit)) {
            Value next = bucket;
            while (next instanceof ObjectReference) {
                if (items.size() >= MAX_ITEMS) {
                    items.add("…");
                    return items;
                }
                items.add(describe(field(next, "key")));
                next = field(next, "next");
            }
        }
        if (scanLimit < array.length()) {
            items.add("…");
        }
        return items;
    }

    private GraphState graph(VirtualMachine vm) {
        var lesson = vm.classesByName("codeatlas.lesson.Lesson");
        if (lesson.isEmpty()) {
            return GraphState.EMPTY;
        }
        var type = lesson.getFirst();
        Value graph = type.getValue(type.fieldByName("currentGraph"));
        if (graph == null) {
            return GraphState.EMPTY;
        }
        var edges = (ArrayReference) field(graph, "testedEdges");
        int count = number(field(graph, "testedCount"));
        var tested = new LinkedHashSet<String>();
        for (Value edge : edges.getValues(0, count)) {
            tested.add(string(edge));
        }
        return new GraphState(string(field(graph, "lastFrom")), string(field(graph, "lastTo")),
                number(field(graph, "readCount")), tested);
    }

    private static Value field(Value target, String name) {
        if (target instanceof ObjectReference object) {
            var field = object.referenceType().fieldByName(name);
            if (field != null) {
                return object.getValue(field);
            }
        }
        return null;
    }

    private static boolean scalar(ObjectReference object) {
        return object instanceof StringReference || switch (object.referenceType().name()) {
            case "java.lang.Integer", "java.lang.Long", "java.lang.Double", "java.lang.Float",
                 "java.lang.Short", "java.lang.Byte", "java.lang.Boolean", "java.lang.Character" -> true;
            default -> false;
        };
    }

    private String describe(Value value) {
        if (value instanceof StringReference reference) {
            String text = reference.value().replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
            return "\"" + (text.length() > 80 ? text.substring(0, 79) + "…" : text) + "\"";
        }
        if (value instanceof ArrayReference array) {
            return array.referenceType().name() + " (" + array.length() + ") #" + array.uniqueID();
        }
        if (value instanceof ObjectReference object) {
            if (scalar(object)) {
                return Objects.toString(field(object, "value"), "∅");
            }
            String fullName = object.referenceType().name();
            return fullName.substring(fullName.lastIndexOf('.') + 1) + " #" + object.uniqueID();
        }
        return Objects.toString(value, "null");
    }

    private static int number(Value value) {
        return ((IntegerValue) value).value();
    }

    private static String string(Value value) {
        return value instanceof StringReference reference ? reference.value() : "";
    }
}
