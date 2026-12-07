package codeatlas.trace;

import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

final class SnapshotReader {
    private static final int MAX_ITEMS = 30;

    Step capture(ThreadReference thread, VirtualMachine vm, String fileName)
            throws AbsentInformationException, IncompatibleThreadStateException {
        List<StackFrame> frames = thread.frames();
        StackFrame frame = frames.getFirst();
        var locals = new ArrayList<Variable>();
        try {
            var visible = frame.visibleVariables();
            var values = frame.getValues(visible);
            for (var local : visible) {
                locals.add(readSafely(local.name(), local.typeName(), values.get(local)));
            }
        } catch (AbsentInformationException ignored) {
            // A compiled method with no locals can omit its local-variable table.
        }
        addFields(frame, locals);
        var callStack = new ArrayList<String>();
        for (StackFrame entry : frames) {
            try {
                if (entry.location().sourceName().equals(fileName)) {
                    callStack.add(entry.location().method().name() + "() · Z. " + entry.location().lineNumber());
                }
            } catch (AbsentInformationException ignored) {
                // A library or JVM frame has no source associated with the lesson.
            }
        }
        return new Step(frame.location().lineNumber(), frame.location().method().name(),
                callStack, locals, graphSafely(vm));
    }

    /** Felder des aktuellen Objekts (this.name) und statische Felder der Klasse (Klasse.name). */
    private void addFields(StackFrame frame, List<Variable> target) {
        try {
            ObjectReference self = frame.thisObject();
            if (self != null) {
                var fields = self.referenceType().allFields().stream()
                        .filter(field -> !field.isStatic() && !field.isSynthetic()).limit(16).toList();
                var values = self.getValues(fields);
                for (var field : fields) {
                    target.add(readSafely("this." + field.name(), field.typeName(), values.get(field)));
                }
            }
            var type = frame.location().declaringType();
            String typeName = type.name();
            var statics = type.fields().stream().filter(field -> field.isStatic() && !field.isSynthetic()
                    && !field.isEnumConstant() && !field.name().startsWith("$")).limit(16).toList();
            if (!statics.isEmpty() && !typeName.startsWith("codeatlas.lesson.")) {
                var values = type.getValues(statics);
                String shortName = typeName.substring(typeName.lastIndexOf('.') + 1);
                for (var field : statics) {
                    target.add(readSafely(shortName + "." + field.name(), field.typeName(), values.get(field)));
                }
            }
        } catch (RuntimeException unreadable) {
            // Felder sind eine Zugabe; ein Lesefehler darf die Aufzeichnung nicht beenden.
        }
    }

    /**
     * Collections are read through JDK-internal fields, which can differ between JDK versions.
     * A value that cannot be read that way is shown as a plain object so the recording goes on.
     */
    private Variable readSafely(String name, String declaredType, Value value) {
        try {
            return read(name, declaredType, value);
        } catch (RuntimeException unreadable) {
            return new Variable(name, declaredType, Kind.OBJECT, plain(value), List.of());
        }
    }

    private String plain(Value value) {
        try {
            return describe(value);
        } catch (RuntimeException unreadable) {
            return "?";
        }
    }

    private GraphState graphSafely(VirtualMachine vm) {
        try {
            return graph(vm);
        } catch (RuntimeException unreadable) {
            return GraphState.EMPTY;
        }
    }

    private static final int MAX_INLINE = 12;
    private static final int ELEMENT_DEPTH = 3;
    private static final List<String> ID_FIELDS = List.of("name", "label", "id", "key", "value",
            "bezeichnung", "nummer", "wert", "beschriftung");

    private record Coll(Kind kind, List<String> items) {}

    private Variable read(String name, String declaredType, Value value) {
        if (value instanceof ArrayReference array) {
            return collection(name, declaredType, Kind.ARRAY, arrayItems(array, array.length(), MAX_ITEMS, ELEMENT_DEPTH));
        }
        if (value instanceof ObjectReference object) {
            Coll coll = collectionOf(object, declaredType, MAX_ITEMS);
            if (coll != null) {
                return collection(name, declaredType, coll.kind(), coll.items());
            }
            return new Variable(name, declaredType, scalar(object) ? Kind.SCALAR : Kind.OBJECT,
                    describe(value, ELEMENT_DEPTH), List.of());
        }
        return new Variable(name, declaredType, Kind.SCALAR, describe(value), List.of());
    }

    /** Liest die gängigen JDK-Sammlungen; null, wenn der Typ nicht unterstützt wird. */
    private Coll collectionOf(ObjectReference object, String declaredType, int limit) {
        String type = object.type().name();
        boolean queueType = declaredType.equals("java.util.Queue");
        return switch (type) {
            case "java.util.ArrayDeque" -> new Coll(queueType ? Kind.QUEUE : Kind.LIST, deque(object, limit));
            case "java.util.Stack" -> new Coll(Kind.STACK, arrayItems(field(object, "elementData"),
                    number(field(object, "elementCount")), limit, ELEMENT_DEPTH));
            case "java.util.ArrayList" -> new Coll(Kind.LIST, arrayItems(field(object, "elementData"),
                    number(field(object, "size")), limit, ELEMENT_DEPTH));
            case "java.util.Arrays$ArrayList" -> {
                var items = (ArrayReference) field(object, "a");
                yield new Coll(Kind.LIST, arrayItems(items, items.length(), limit, ELEMENT_DEPTH));
            }
            case "java.util.ImmutableCollections$ListN" -> {
                var items = (ArrayReference) field(object, "elements");
                yield new Coll(Kind.LIST, arrayItems(items, items.length(), limit, ELEMENT_DEPTH));
            }
            case "java.util.ImmutableCollections$List12" -> {
                var items = new ArrayList<String>();
                items.add(describe(field(object, "e0"), ELEMENT_DEPTH));
                Value second = field(object, "e1");
                if (second != null && !(second.type().name().equals("java.lang.Object"))) {
                    items.add(describe(second, ELEMENT_DEPTH));
                }
                yield new Coll(Kind.LIST, items);
            }
            case "java.util.LinkedList" -> new Coll(queueType ? Kind.QUEUE : Kind.LIST,
                    chain(field(object, "first"), "item", "next", limit));
            case "java.util.LinkedHashSet" -> new Coll(Kind.SET,
                    chain(field(field(object, "map"), "head"), "key", "after", limit));
            case "java.util.HashSet" -> new Coll(Kind.SET, hashKeys(field(field(object, "map"), "table"), limit));
            case "java.util.PriorityQueue" -> new Coll(Kind.QUEUE, arrayItems(field(object, "queue"),
                    number(field(object, "size")), limit, ELEMENT_DEPTH));
            case "java.util.HashMap" -> new Coll(Kind.MAP, hashEntries(field(object, "table"), limit));
            case "java.util.LinkedHashMap" -> new Coll(Kind.MAP, entryChain(field(object, "head"), "after", limit));
            case "java.util.TreeMap" -> new Coll(Kind.MAP, treeEntries(field(object, "root"), limit));
            default -> null;
        };
    }

    private Variable collection(String name, String type, Kind kind, List<String> items) {
        return new Variable(name, type, kind, "[" + String.join(", ", items) + "]", items);
    }

    private List<String> deque(ObjectReference deque, int limit) {
        var array = (ArrayReference) field(deque, "elements");
        int head = number(field(deque, "head"));
        int tail = number(field(deque, "tail"));
        int length = array.length();
        int size = (tail - head + length) % length;
        var items = new ArrayList<String>();
        for (int i = 0; i < Math.min(size, limit); i++) {
            items.add(describe(array.getValue((head + i) % length), ELEMENT_DEPTH));
        }
        if (size > limit) {
            items.add("…");
        }
        return items;
    }

    private List<String> arrayItems(Value value, int size, int limit, int depth) {
        if (!(value instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<>(array.getValues(0, Math.min(size, limit)).stream()
                .map(element -> describe(element, depth)).toList());
        if (size > limit) {
            items.add("…");
        }
        return items;
    }

    private List<String> chain(Value first, String itemField, String nextField, int limit) {
        var items = new ArrayList<String>();
        Value next = first;
        while (next instanceof ObjectReference && items.size() < limit) {
            items.add(describe(field(next, itemField), ELEMENT_DEPTH));
            next = field(next, nextField);
        }
        if (next != null) {
            items.add("…");
        }
        return items;
    }

    private String entry(Value node) {
        return describe(field(node, "key"), 1) + "=" + describe(field(node, "value"), ELEMENT_DEPTH);
    }

    private List<String> entryChain(Value first, String nextField, int limit) {
        var items = new ArrayList<String>();
        Value next = first;
        while (next instanceof ObjectReference && items.size() < limit) {
            items.add(entry(next));
            next = field(next, nextField);
        }
        if (next != null) {
            items.add("…");
        }
        return items;
    }

    private List<String> hashEntries(Value table, int limit) {
        if (!(table instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<String>();
        int scanLimit = Math.min(array.length(), 512);
        for (Value bucket : array.getValues(0, scanLimit)) {
            Value next = bucket;
            while (next instanceof ObjectReference) {
                if (items.size() >= limit) {
                    items.add("…");
                    return items;
                }
                items.add(entry(next));
                next = field(next, "next");
            }
        }
        if (scanLimit < array.length()) {
            items.add("…");
        }
        return items;
    }

    /** In-order-Durchlauf eines TreeMap, damit die Schlüssel sortiert erscheinen. */
    private List<String> treeEntries(Value root, int limit) {
        var items = new ArrayList<String>();
        var pending = new ArrayDeque<Value>();
        Value current = root;
        while ((current instanceof ObjectReference || !pending.isEmpty()) && items.size() < limit) {
            while (current instanceof ObjectReference) {
                pending.push(current);
                current = field(current, "left");
            }
            Value node = pending.pop();
            items.add(entry(node));
            current = field(node, "right");
        }
        if (current instanceof ObjectReference || !pending.isEmpty()) {
            items.add("…");
        }
        return items;
    }

    private List<String> hashKeys(Value table, int limit) {
        if (!(table instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<String>();
        int scanLimit = Math.min(array.length(), 512);
        for (Value bucket : array.getValues(0, scanLimit)) {
            Value next = bucket;
            while (next instanceof ObjectReference) {
                if (items.size() >= limit) {
                    items.add("…");
                    return items;
                }
                items.add(describe(field(next, "key"), ELEMENT_DEPTH));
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
        return describe(value, 0);
    }

    /**
     * Beschreibt einen Wert als Text. Mit depth > 0 erscheinen verschachtelte Sammlungen als [a, b]
     * und Objekte eigener Klassen als Klasse{feld=wert}. Bei depth 0 bleibt es bei einer Kurzform.
     */
    private String describe(Value value, int depth) {
        if (value instanceof StringReference reference) {
            String text = reference.value().replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
            return "\"" + (text.length() > 80 ? text.substring(0, 79) + "…" : text) + "\"";
        }
        if (value instanceof ArrayReference array) {
            if (depth > 0) {
                var items = arrayItems(array, array.length(), MAX_INLINE, depth - 1);
                return "[" + String.join(", ", items) + "]";
            }
            return array.referenceType().name() + " (" + array.length() + ") #" + array.uniqueID();
        }
        if (value instanceof ObjectReference object) {
            if (scalar(object)) {
                return Objects.toString(field(object, "value"), "∅");
            }
            String fullName = object.referenceType().name();
            String shortName = simpleName(fullName);
            if (depth > 0) {
                try {
                    Coll coll = collectionOf(object, "", MAX_INLINE);
                    if (coll != null) {
                        return "[" + String.join(", ", coll.items()) + "]";
                    }
                } catch (RuntimeException unreadable) {
                    return shortName + " #" + object.uniqueID();
                }
            }
            if (library(fullName)) {
                return shortName + " #" + object.uniqueID();
            }
            return fields(object, shortName, depth);
        }
        return Objects.toString(value, "null");
    }

    private static boolean library(String name) {
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.")
                || name.startsWith("sun.") || name.startsWith("com.sun.")
                || name.equals("codeatlas.lesson.Graph") || name.equals("codeatlas.lesson.Lesson");
    }

    private static String simpleName(String fullName) {
        String name = fullName.substring(fullName.lastIndexOf('.') + 1);
        return name.substring(name.lastIndexOf('$') + 1);
    }

    /** Objekte eigener Klassen: Felder (ab depth 1 alle, sonst nur Name-Feld oder einfache Werte). */
    private String fields(ObjectReference object, String shortName, int depth) {
        try {
            var all = new ArrayList<com.sun.jdi.Field>();
            for (var field : object.referenceType().allFields()) {
                if (!field.isStatic() && !field.isSynthetic()) all.add(field);
            }
            if (all.isEmpty()) {
                return shortName + " #" + object.uniqueID();
            }
            var values = object.getValues(all);
            var parts = new ArrayList<String>();
            if (depth <= 0) {
                for (var field : all) {
                    if (ID_FIELDS.contains(field.name().toLowerCase(java.util.Locale.ROOT))
                            && isSimple(values.get(field))) {
                        return shortName + "{" + field.name() + "=" + describe(values.get(field), 0) + "}";
                    }
                }
                for (var field : all) {
                    if (isSimple(values.get(field)) && parts.size() < 6) {
                        parts.add(field.name() + "=" + describe(values.get(field), 0));
                    }
                }
                return parts.isEmpty() ? shortName + " #" + object.uniqueID()
                        : shortName + "{" + String.join(", ", parts) + "}";
            }
            for (var field : all) {
                if (parts.size() >= 8) {
                    parts.add("…");
                    break;
                }
                parts.add(field.name() + "=" + describe(values.get(field), depth - 1));
            }
            return shortName + "{" + String.join(", ", parts) + "}";
        } catch (RuntimeException unreadable) {
            return shortName + " #" + object.uniqueID();
        }
    }

    private static boolean isSimple(Value value) {
        return !(value instanceof ObjectReference object) || scalar(object);
    }

    private static int number(Value value) {
        return ((IntegerValue) value).value();
    }

    private static String string(Value value) {
        return value instanceof StringReference reference ? reference.value() : "";
    }
}
