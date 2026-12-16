package codeatlas.trace;

import codeatlas.model.Trace.Field;
import codeatlas.model.Trace.Frame;
import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.HeapObject;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import com.sun.jdi.AbsentInformationException;
import com.sun.jdi.ArrayReference;
import com.sun.jdi.ArrayType;
import com.sun.jdi.BooleanValue;
import com.sun.jdi.ByteValue;
import com.sun.jdi.ClassType;
import com.sun.jdi.LocalVariable;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.IntegerValue;
import com.sun.jdi.IncompatibleThreadStateException;
import com.sun.jdi.ObjectReference;
import com.sun.jdi.StackFrame;
import com.sun.jdi.StringReference;
import com.sun.jdi.ThreadReference;
import com.sun.jdi.Value;
import com.sun.jdi.VirtualMachine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class SnapshotReader {
    private static final int MAX_ITEMS = 30;
    private static final int MAX_OBJECTS = 120;
    private static final int MAX_GRID = 16;
    private static final int MAX_INLINE_DEPTH = 2;
    private int inlineDepth;
    private ReferenceType lessonType;

    /** Die zum Lauf dazukompilierten NRW-Abiturklassen (Standardpaket), z. B. "List", "Graph". */
    private Set<String> abitur = Set.of();

    void abitur(Set<String> provided) {
        abitur = Set.copyOf(provided);
    }

    /** Wird gesetzt, sobald die Lehr-API in der Ziel-JVM geladen ist; vorher gibt es keinen Graphzustand. */
    void lessonLoaded(ReferenceType type) {
        lessonType = type;
    }

    /** Objects of the student's own classes found during one capture, in discovery order. */
    private final Map<Long, HeapObject> heap = new LinkedHashMap<>();
    /** Alle Instanzfelder der Objekte, die in diesem Schritt schon gelesen wurden (die JVM steht still). */
    private final Map<Long, Map<com.sun.jdi.Field, Value>> readFields = new java.util.HashMap<>();
    /** Hält die Objektverweise fest, damit JDI ihre Nummern in der Ziel-JVM nicht ständig freigibt und neu vergibt. */
    private final Map<Long, ObjectReference> pinned = new java.util.HashMap<>();
    private final Map<ReferenceType, List<com.sun.jdi.Field>> instanceFieldCache = new java.util.HashMap<>();
    private final Map<ReferenceType, List<com.sun.jdi.Field>> staticFieldCache = new java.util.HashMap<>();
    /** Unveränderliche Anzeigetexte (Boxed-Werte, Enum-Namen) pro Objektnummer; Nummern werden nie neu vergeben. */
    private final Map<Long, String> immutableText = new java.util.HashMap<>();
    /** Gleiche Werte werden über alle Schritte hinweg nur einmal im Speicher gehalten. */
    private final Map<Object, Object> canon = new java.util.HashMap<>();

    @SuppressWarnings("unchecked")
    private <T> T canon(T value) {
        return (T) canon.computeIfAbsent(value, key -> key);
    }

    Step capture(ThreadReference thread, VirtualMachine vm, String fileName)
            throws AbsentInformationException, IncompatibleThreadStateException {
        return capture(thread, vm, java.util.Set.of(fileName));
    }

    /** sourceNames: einfache Dateinamen aller Projektdateien (mehrere bei Mehrdatei-Projekten). */
    Step capture(ThreadReference thread, VirtualMachine vm, java.util.Set<String> sourceNames)
            throws AbsentInformationException, IncompatibleThreadStateException {
        heap.clear();
        readFields.clear();
        List<StackFrame> frames = thread.frames();
        StackFrame frame = frames.getFirst();
        var locals = new ArrayList<Variable>();
        var arguments = new ArrayList<Variable>();
        readLocals(frame, locals, arguments);
        var callStack = new ArrayList<String>();
        var detailed = new ArrayList<Frame>();
        var statics = new ArrayList<Variable>();
        var staticTypes = new LinkedHashSet<ReferenceType>();
        for (int index = 0; index < frames.size(); index++) {
            StackFrame entry = frames.get(index);
            try {
                if (sourceNames.contains(entry.location().sourceName())) {
                    String owner = sourceNames.size() > 1
                            ? entry.location().declaringType().name().replaceAll("^.*\\.", "") + "." : "";
                    callStack.add(displayName(entry.location(), owner) + " · Z. " + entry.location().lineNumber());
                    var entryLocals = new ArrayList<Variable>();
                    var entryArgs = new ArrayList<Variable>();
                    if (index == 0) {
                        entryLocals.addAll(locals);
                        entryArgs.addAll(arguments);
                    } else {
                        readLocals(entry, entryLocals, entryArgs);
                    }
                    var withThis = new ArrayList<Variable>();
                    try {
                        ObjectReference self = entry.location().method().isStatic() ? null : entry.thisObject();
                        if (self != null) {
                            withThis.add(canon(readSafely("this", self.referenceType().name(), self)));
                        }
                    } catch (RuntimeException ignored) {
                        // A native or invalid frame has no this.
                    }
                    withThis.addAll(entryLocals);
                    detailed.add(canon(new Frame(frameName(entry.location()), entry.location().lineNumber(),
                            entryArgs, withThis)));
                    staticTypes.add(entry.location().declaringType());
                }
            } catch (AbsentInformationException ignored) {
                // A library or JVM frame has no source associated with the lesson.
            }
        }
        for (ReferenceType type : staticTypes) {
            readStatics(type, statics);
        }
        return new Step(frame.location().lineNumber(), frameName(frame.location()),
                callStack, locals, graphSafely(vm), List.copyOf(heap.values()), detailed, statics);
    }

    /** "<init>" heißt für Schüler "Konstruktor Klasse", "<clinit>" "Klasseninitialisierung Klasse". */
    private static String frameName(com.sun.jdi.Location location) {
        String method = location.method().name();
        String type = location.declaringType().name();
        String simple = type.substring(Math.max(type.lastIndexOf('.'), type.lastIndexOf('$')) + 1);
        return switch (method) {
            case "<init>" -> "Konstruktor " + simple;
            case "<clinit>" -> "Klasseninitialisierung " + simple;
            default -> method;
        };
    }

    private static String displayName(com.sun.jdi.Location location, String owner) {
        String method = location.method().name();
        return method.startsWith("<") ? frameName(location) : owner + method + "()";
    }

    private void readLocals(StackFrame frame, List<Variable> locals, List<Variable> arguments) {
        try {
            var visible = frame.visibleVariables();
            if (visible.isEmpty()) {
                return;
            }
            var values = frame.getValues(visible);
            for (LocalVariable local : visible) {
                Variable variable = canon(readSafely(local.name(), local.typeName(), values.get(local)));
                locals.add(variable);
                if (local.isArgument()) {
                    arguments.add(variable);
                }
            }
        } catch (AbsentInformationException ignored) {
            // A compiled method with no locals can omit its local-variable table.
        } catch (RuntimeException ignored) {
            // A frame that cannot be inspected is shown without variables.
        }
    }

    private void readStatics(ReferenceType type, List<Variable> statics) {
        try {
            var wanted = staticFieldCache.computeIfAbsent(type, key -> key.fields().stream()
                    .filter(field -> field.isStatic() && !field.isSynthetic() && !field.name().startsWith("$")).toList());
            var values = wanted.isEmpty() ? java.util.Map.<com.sun.jdi.Field, Value>of() : type.getValues(wanted);
            for (var field : wanted) {
                Variable variable = canon(readSafely(field.name(), field.typeName(), values.get(field)));
                if (variable.ref() != 0 || variable.collection()) {
                    statics.add(variable);
                }
            }
        } catch (RuntimeException ignored) {
            // Static fields are an extra; an unreadable class is skipped.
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

    private Variable read(String name, String declaredType, Value value) {
        if (value instanceof ArrayReference array) {
            if (array.type() instanceof ArrayType type && type.componentTypeName().endsWith("[]")) {
                return grid(name, declaredType, array);
            }
            return collection(name, declaredType, Kind.ARRAY, arrayItems(array, array.length()));
        }
        if (value instanceof ObjectReference object) {
            String type = value.type().name();
            if (abitur.contains(type)) {
                Variable special = abiturVariable(name, declaredType, object, type);
                if (special != null) return special;
            }
            return switch (type) {
                case "java.util.ArrayDeque" -> collection(name, declaredType,
                        declaredType.equals("java.util.Queue") ? Kind.QUEUE : Kind.LIST, deque(object));
                case "java.util.Stack", "java.util.Vector" -> collection(name, declaredType,
                        type.endsWith("Stack") ? Kind.STACK : Kind.LIST,
                        arrayItems(field(object, "elementData"), number(field(object, "elementCount"))));
                case "java.util.ArrayList" -> collection(name, declaredType, Kind.LIST,
                        arrayItems(field(object, "elementData"), number(field(object, "size"))));
                case "java.util.PriorityQueue" -> collection(name, declaredType, Kind.PRIORITY,
                        arrayItems(field(object, "queue"), number(field(object, "size"))));
                case "java.util.Arrays$ArrayList", "java.util.ImmutableCollections$ListN",
                     "java.util.ImmutableCollections$List12", "java.util.ImmutableCollections$SubList",
                     "java.util.ArrayList$SubList", "java.util.Collections$EmptyList",
                     "java.util.Collections$SingletonList" -> collection(name, declaredType, Kind.LIST,
                        sequence(object));
                case "java.util.ImmutableCollections$Set12", "java.util.ImmutableCollections$SetN",
                     "java.util.Collections$EmptySet", "java.util.Collections$SingletonSet" ->
                        collection(name, declaredType, Kind.SET, sequence(object));
                case "java.util.ImmutableCollections$Map1", "java.util.ImmutableCollections$MapN",
                     "java.util.Collections$EmptyMap", "java.util.Collections$SingletonMap" ->
                        map(name, declaredType, pairs(object));
                case "java.util.LinkedList" -> collection(name, declaredType,
                        declaredType.equals("java.util.Queue") ? Kind.QUEUE : Kind.LIST,
                        chain(field(object, "first"), "item", "next"));
                case "java.util.LinkedHashSet" -> collection(name, declaredType, Kind.SET,
                        chain(field(field(object, "map"), "head"), "key", "after"));
                case "java.util.HashSet" -> collection(name, declaredType, Kind.SET,
                        keys(hashEntries(field(field(object, "map"), "table"))));
                case "java.util.TreeSet" -> collection(name, declaredType, Kind.SET,
                        keys(treeEntries(field(field(object, "m"), "root"))));
                case "java.util.HashMap" -> map(name, declaredType, hashEntries(field(object, "table")));
                case "java.util.LinkedHashMap" -> map(name, declaredType, linkedEntries(field(object, "head")));
                case "java.util.TreeMap" -> map(name, declaredType, treeEntries(field(object, "root")));
                case "java.lang.StringBuilder", "java.lang.StringBuffer" -> text(name, declaredType, object);
                default -> wrapped(object) != null
                        ? read(name, declaredType, wrapped(object))
                        : userObject(object)
                        ? objectVariable(name, declaredType, object)
                        : new Variable(name, declaredType, scalar(object) ? Kind.SCALAR : Kind.OBJECT,
                                describe(value), List.of());
            };
        }
        return new Variable(name, declaredType, Kind.SCALAR, describe(value), List.of());
    }

    /** Das umhüllte Objekt von Collections.unmodifiableX / synchronizedX / checkedX, sonst null. */
    private Value wrapped(ObjectReference object) {
        String type = object.referenceType().name();
        if (!type.startsWith("java.util.Collections$Unmodifiable") && !type.startsWith("java.util.Collections$Synchronized")
                && !type.startsWith("java.util.Collections$Checked")) {
            return null;
        }
        for (String name : List.of("list", "m", "c")) {
            Value inner = field(object, name);
            if (inner instanceof ObjectReference) {
                return inner;
            }
        }
        return null;
    }

    private record Slice(List<Value> values, int size) {}

    /** Elemente einer Liste oder Menge aus den JDK-Feldern (höchstens MAX_ITEMS + 1 gelesen); null = unbekannte Klasse. */
    private Slice slice(Value value) {
        if (!(value instanceof ObjectReference object)) {
            return null;
        }
        Value inner = wrapped(object);
        if (inner != null) {
            return slice(inner);
        }
        return switch (object.referenceType().name()) {
            case "java.util.ArrayList" -> head(field(object, "elementData"), 0, number(field(object, "size")));
            case "java.util.Arrays$ArrayList" -> {
                var items = (ArrayReference) field(object, "a");
                yield head(items, 0, items.length());
            }
            case "java.util.ImmutableCollections$ListN" -> {
                var items = (ArrayReference) field(object, "elements");
                yield head(items, 0, items.length());
            }
            case "java.util.ImmutableCollections$List12", "java.util.ImmutableCollections$Set12" -> {
                var values = new ArrayList<Value>();
                values.add(field(object, "e0"));
                Value second = field(object, "e1");
                if (second != null && !(second instanceof ObjectReference sentinel
                        && sentinel.referenceType().name().equals("java.lang.Object"))) {
                    values.add(second);
                }
                yield new Slice(values, values.size());
            }
            case "java.util.ImmutableCollections$SetN" -> {
                var table = (ArrayReference) field(object, "elements");
                var values = new ArrayList<Value>();
                for (Value entry : table.getValues(0, table.length())) {
                    if (entry != null && values.size() <= MAX_ITEMS) {
                        values.add(entry);
                    }
                }
                yield new Slice(values, number(field(object, "size")));
            }
            case "java.util.ImmutableCollections$SubList", "java.util.ArrayList$SubList" -> {
                Slice root = slice(field(object, "root"));
                int offset = number(field(object, "offset"));
                int size = number(field(object, "size"));
                var all = field(object, "root");
                yield sliceOf(all, offset, size, root);
            }
            case "java.util.Collections$SingletonList", "java.util.Collections$SingletonSet" ->
                    new Slice(java.util.Collections.singletonList(field(object, "element")), 1);
            case "java.util.Collections$EmptyList", "java.util.Collections$EmptySet" -> new Slice(List.of(), 0);
            default -> null;
        };
    }

    private Slice sliceOf(Value root, int offset, int size, Slice unused) {
        // The root is a list too: read its elements starting at offset.
        Slice all = rootElements(root, offset, size);
        return all;
    }

    private Slice rootElements(Value root, int offset, int size) {
        if (root instanceof ObjectReference object) {
            Value array = switch (object.referenceType().name()) {
                case "java.util.ArrayList" -> field(object, "elementData");
                case "java.util.ImmutableCollections$ListN" -> field(object, "elements");
                case "java.util.Arrays$ArrayList" -> field(object, "a");
                default -> null;
            };
            if (array != null) {
                return head(array, offset, size);
            }
            Slice whole = slice(object);
            if (whole != null) {
                int end = Math.min(whole.values().size(), offset + size);
                return new Slice(whole.values().subList(Math.min(offset, end), end), size);
            }
        }
        return new Slice(List.of(), 0);
    }

    private static Slice head(Value array, int offset, int size) {
        if (!(array instanceof ArrayReference reference)) {
            return new Slice(List.of(), 0);
        }
        int count = Math.min(Math.min(size, MAX_ITEMS + 1), Math.max(0, reference.length() - offset));
        return new Slice(count == 0 ? List.of() : reference.getValues(offset, count), size);
    }

    private List<String> sequence(ObjectReference object) {
        Slice slice = slice(object);
        if (slice == null) {
            return List.of();
        }
        var items = new ArrayList<String>();
        for (Value value : slice.values()) {
            if (items.size() >= MAX_ITEMS) {
                break;
            }
            items.add(describe(value));
        }
        if (slice.size() > MAX_ITEMS) {
            items.add("…");
        }
        return items;
    }

    /** Schlüssel-Wert-Paare von Map.of(...), Collections.emptyMap() und singletonMap(...). */
    private List<List<String>> pairs(ObjectReference object) {
        var entries = new ArrayList<List<String>>();
        switch (object.referenceType().name()) {
            case "java.util.ImmutableCollections$Map1" ->
                    entries.add(List.of(describe(field(object, "k0")), describe(field(object, "v0"))));
            case "java.util.Collections$SingletonMap" ->
                    entries.add(List.of(describe(field(object, "k")), describe(field(object, "v"))));
            case "java.util.ImmutableCollections$MapN" -> {
                var table = (ArrayReference) field(object, "table");
                var cells = table.getValues(0, table.length());
                for (int i = 0; i + 1 < cells.size(); i += 2) {
                    if (cells.get(i) == null) {
                        continue;
                    }
                    if (entries.size() >= MAX_ITEMS) {
                        entries.add(List.of("…"));
                        break;
                    }
                    entries.add(List.of(describe(cells.get(i)), describe(cells.get(i + 1))));
                }
            }
            default -> { }
        }
        return entries;
    }

    private Variable objectVariable(String name, String declaredType, ObjectReference object) {
        HeapObject entry = register(object);
        String value = describe(object);
        if (entry != null && entry.record()) {
            value = entry.simpleType() + "[" + String.join(", ", entry.fields().stream()
                    .map(field -> field.name() + "=" + field.value()).toList()) + "]";
        }
        return new Variable(name, declaredType, Kind.OBJECT, value, List.of(), object.uniqueID(), List.of());
    }

    private Variable grid(String name, String declaredType, ArrayReference array) {
        var rows = new ArrayList<List<String>>();
        var lines = new ArrayList<String>();
        for (Value row : array.getValues(0, Math.min(array.length(), MAX_GRID))) {
            List<String> cells = row instanceof ArrayReference inner
                    ? arrayItems(inner, inner.length(), MAX_GRID) : List.of("null");
            rows.add(cells);
            lines.add("[" + String.join(", ", cells) + "]");
        }
        if (array.length() > MAX_GRID) {
            lines.add("…");
        }
        return new Variable(name, declaredType, Kind.GRID, "[" + String.join(", ", lines) + "]", lines, 0L, rows);
    }

    private Variable map(String name, String declaredType, List<List<String>> entries) {
        var items = new ArrayList<String>();
        var rows = new ArrayList<List<String>>();
        for (var entry : entries) {
            if (entry.size() == 1) {
                items.add("…");
            } else {
                items.add(entry.get(0) + " → " + entry.get(1));
                rows.add(entry);
            }
        }
        String value = "{" + String.join(", ", items.stream().map(item -> item.replace(" → ", "=")).toList()) + "}";
        return new Variable(name, declaredType, Kind.MAP, value, items, 0L, rows);
    }

    private Variable text(String name, String declaredType, ObjectReference builder) {
        var bytes = field(builder, "value");
        int count = number(field(builder, "count"));
        boolean utf16 = field(builder, "coder") instanceof ByteValue coder && coder.value() == 1;
        var chars = new StringBuilder();
        if (bytes instanceof ArrayReference array && count > 0) {
            int limit = Math.min(count, MAX_ITEMS);
            var data = array.getValues(0, utf16 ? limit * 2 : limit);
            for (int i = 0; i < limit; i++) {
                chars.append(utf16
                        ? (char) ((((ByteValue) data.get(2 * i)).value() & 0xff)
                                | ((((ByteValue) data.get(2 * i + 1)).value() & 0xff) << 8))
                        : (char) (((ByteValue) data.get(i)).value() & 0xff));
            }
        }
        var items = new ArrayList<String>();
        chars.chars().forEach(c -> items.add(String.valueOf((char) c)));
        if (count > MAX_ITEMS) {
            items.add("…");
        }
        return new Variable(name, declaredType, Kind.TEXT, "\"" + chars + (count > MAX_ITEMS ? "…" : "") + "\"", items);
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
        return arrayItems(value, size, MAX_ITEMS);
    }

    private List<String> arrayItems(Value value, int size, int limit) {
        if (!(value instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<>(array.getValues(0, Math.min(size, limit)).stream()
                .map(this::describe).toList());
        if (size > limit) {
            items.add("…");
        }
        return items;
    }

    /**
     * Abitur-List/Queue/Stack als Sequenzkarte (bei List mit markiertem aktuellen Element: "▸ "),
     * QueryResult als Tabelle (erste Zeile: Spaltennamen). null, wenn das Objekt anders dargestellt wird.
     */
    private Variable abiturVariable(String name, String declaredType, ObjectReference object, String type) {
        switch (type) {
            case "List" -> {
                Value current = field(object, "current");
                var items = new ArrayList<String>();
                Value node = field(object, "first");
                while (node instanceof ObjectReference reference && items.size() < MAX_ITEMS) {
                    String text = contentText(field(reference, "content"));
                    items.add(reference.equals(current) ? CURRENT_MARK + text : text);
                    node = field(reference, "next");
                }
                if (node != null) items.add("…");
                return collection(name, declaredType, Kind.LIST, items);
            }
            case "Queue" -> {
                return collection(name, declaredType, Kind.QUEUE, abiturChain(field(object, "head")));
            }
            case "Stack" -> {
                var items = new ArrayList<>(abiturChain(field(object, "head")));
                java.util.Collections.reverse(items);
                return collection(name, declaredType, Kind.STACK, items);
            }
            case "QueryResult" -> {
                var rows = new ArrayList<List<String>>();
                rows.add(strings(field(object, "columnNames")));
                if (field(object, "data") instanceof ArrayReference data) {
                    for (Value row : data.getValues(0, Math.min(data.length(), MAX_GRID))) {
                        rows.add(strings(row));
                    }
                }
                var lines = rows.stream().map(row -> "[" + String.join(", ", row) + "]").toList();
                return new Variable(name, declaredType, Kind.GRID, "QueryResult " + lines, lines, 0L, rows);
            }
            default -> {
                return null;
            }
        }
    }

    /** Markierung des aktuellen Elements einer Abitur-List in den Einträgen einer Sequenzkarte. */
    static final String CURRENT_MARK = "▸ ";

    private List<String> abiturChain(Value first) {
        var items = new ArrayList<String>();
        Value node = first;
        while (node instanceof ObjectReference reference && items.size() < MAX_ITEMS) {
            items.add(contentText(field(reference, "content")));
            node = field(reference, "next");
        }
        if (node != null) items.add("…");
        return items;
    }

    private List<String> strings(Value array) {
        var result = new ArrayList<String>();
        if (array instanceof ArrayReference reference) {
            for (Value cell : reference.getValues(0, Math.min(reference.length(), MAX_GRID))) {
                result.add(cell instanceof StringReference text ? text.value() : "NULL");
            }
        }
        return result;
    }

    /** Kurzer Text für den Inhalt einer Abitur-Struktur: Vertex als Bezeichner, eigene Objekte über ihre Werte. */
    private String contentText(Value value) {
        if (value instanceof ObjectReference object && !(object instanceof StringReference)
                && !(object instanceof ArrayReference) && userObject(object)) {
            String type = object.referenceType().name();
            if (abitur.contains("Vertex") && type.equals("Vertex")) {
                return string(field(object, "id")) + (field(object, "marked") instanceof BooleanValue mark
                        && mark.value() ? " ✓" : "");
            }
            if (abitur.contains("Edge") && type.equals("Edge")) {
                return string(field(field(object, "from"), "id")) + "–" + string(field(field(object, "to"), "id"))
                        + " (" + describe(field(object, "weight")) + ")"
                        + (field(object, "marked") instanceof BooleanValue mark && mark.value() ? " ✓" : "");
            }
            HeapObject entry = register(object);
            if (entry != null) {
                var values = entry.fields().stream().filter(field -> field.ref() == 0).map(Field::value).toList();
                if (values.size() == 1) return values.getFirst();
                if (!values.isEmpty()) return entry.simpleType() + "(" + String.join(", ", values) + ")";
            }
        }
        return describe(value);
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

    /** Each entry is [key, value]; a lone "…" entry marks a truncated listing. */
    private List<List<String>> hashEntries(Value table) {
        if (!(table instanceof ArrayReference array)) {
            return List.of();
        }
        var items = new ArrayList<List<String>>();
        int scanLimit = Math.min(array.length(), 512);
        for (Value bucket : array.getValues(0, scanLimit)) {
            Value next = bucket;
            while (next instanceof ObjectReference) {
                if (items.size() >= MAX_ITEMS) {
                    items.add(List.of("…"));
                    return items;
                }
                items.add(List.of(describe(field(next, "key")), describe(field(next, "value"))));
                next = field(next, "next");
            }
        }
        if (scanLimit < array.length()) {
            items.add(List.of("…"));
        }
        return items;
    }

    private List<List<String>> linkedEntries(Value first) {
        var items = new ArrayList<List<String>>();
        Value next = first;
        while (next instanceof ObjectReference && items.size() < MAX_ITEMS) {
            items.add(List.of(describe(field(next, "key")), describe(field(next, "value"))));
            next = field(next, "after");
        }
        if (next != null) {
            items.add(List.of("…"));
        }
        return items;
    }

    /** In-order walk of a TreeMap, so the entries come out sorted by key. */
    private List<List<String>> treeEntries(Value root) {
        var items = new ArrayList<List<String>>();
        var path = new java.util.ArrayDeque<Value>();
        Value current = root;
        while (current instanceof ObjectReference || !path.isEmpty()) {
            while (current instanceof ObjectReference) {
                path.push(current);
                current = field(current, "left");
            }
            Value node = path.pop();
            if (items.size() >= MAX_ITEMS) {
                items.add(List.of("…"));
                return items;
            }
            items.add(List.of(describe(field(node, "key")), describe(field(node, "value"))));
            current = field(node, "right");
        }
        return items;
    }

    private static List<String> keys(List<List<String>> entries) {
        return entries.stream().map(entry -> entry.get(0)).toList();
    }

    private GraphState graph(VirtualMachine vm) {
        var type = lessonType;
        if (type == null) {
            return GraphState.EMPTY;
        }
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

    /** True for instances of the student's own classes and records (not JDK types, enums or lambdas). */
    private static boolean userObject(ObjectReference object) {
        if (object instanceof ArrayReference || object instanceof StringReference
                || !(object.referenceType() instanceof ClassType type) || type.isEnum()) {
            return false;
        }
        String name = type.name();
        return !(name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.")
                || name.startsWith("sun.") || name.startsWith("com.sun.") || name.contains("$$Lambda")
                || name.equals("codeatlas.lesson.Graph") || name.equals("codeatlas.lesson.Lesson")
                || name.startsWith("codeatlas.lesson.Graph$") || name.startsWith("codeatlas.lesson.Abitur"));
    }

    /** Remembers the object and its fields; the fields' own targets are registered recursively. */
    private HeapObject register(ObjectReference object) {
        long id = object.uniqueID();
        if (heap.containsKey(id)) {
            return heap.get(id);
        }
        if (heap.size() >= MAX_OBJECTS) {
            return null;
        }
        heap.put(id, null);
        var fields = new ArrayList<Field>();
        try {
            ClassType type = (ClassType) object.referenceType();
            boolean record = type.superclass() != null && type.superclass().name().equals("java.lang.Record");
            var wanted = new ArrayList<com.sun.jdi.Field>();
            for (ClassType level = type; level != null && !level.name().equals("java.lang.Object");
                    level = level.superclass()) {
                for (var field : level.fields()) {
                    if (!field.isStatic()) {
                        wanted.add(field);
                    }
                }
            }
            var values = wanted.isEmpty() ? java.util.Map.<com.sun.jdi.Field, Value>of() : allFieldValues(object, type);
            for (var field : wanted) {
                fields.add(canon(fieldOf(field.name(), field.typeName(), values.get(field))));
            }
            var entry = canon(new HeapObject(id, type.name(), record, fields));
            heap.put(id, entry);
            return entry;
        } catch (RuntimeException unreadable) {
            var entry = canon(new HeapObject(id, object.referenceType().name(), false, fields));
            heap.put(id, entry);
            return entry;
        }
    }

    private Field fieldOf(String name, String type, Value value) {
        if (value instanceof ObjectReference target && abitur.contains(target.referenceType().name())) {
            String abiturType = target.referenceType().name();
            // Leere Teilbäume der Abitur-Bäume erscheinen wie null, damit der Baum ohne Platzhalterknoten gezeichnet wird.
            if ((abiturType.equals("BinaryTree") || abiturType.equals("BinarySearchTree"))
                    && field(target, "content") == null) {
                return new Field(name, type, "null", 0L);
            }
        }
        if (!abitur.isEmpty() && name.equals("content") && value instanceof ObjectReference target && userObject(target)
                && (type.equals("java.lang.Object") || type.equals("ComparableContent"))) {
            // Inhalt eines Abitur-Baums oder -Listenknotens: als Text im Knoten statt als eigene Karte.
            return new Field(name, type, contentText(target), 0L);
        }
        if (value instanceof ObjectReference target && userObject(target)) {
            register(target);
            return new Field(name, type, describe(target), target.uniqueID());
        }
        return new Field(name, type, readSafely(name, type, value).value(), 0L);
    }

    /**
     * Liest ein Feld eines Objekts. Beim ersten Zugriff werden alle Instanzfelder des Objekts in einer einzigen
     * Anfrage geholt; weitere Felder desselben Objekts im selben Schritt kosten keine Anfrage mehr.
     */
    private Value field(Value target, String name) {
        if (target instanceof ObjectReference object) {
            var type = object.referenceType();
            var field = type.fieldByName(name);
            if (field == null) {
                return null;
            }
            if (field.isStatic()) {
                return object.getValue(field);
            }
            return allFieldValues(object, type).get(field);
        }
        return null;
    }

    private Map<com.sun.jdi.Field, Value> allFieldValues(ObjectReference object, ReferenceType type) {
        var values = readFields.get(object.uniqueID());
        if (values == null) {
            values = object.getValues(instanceFields(type));
            pinned.put(object.uniqueID(), object);
            readFields.put(object.uniqueID(), values);
        }
        return values;
    }

    private List<com.sun.jdi.Field> instanceFields(ReferenceType type) {
        return instanceFieldCache.computeIfAbsent(type,
                key -> key.allFields().stream().filter(field -> !field.isStatic()).toList());
    }

    private static boolean enumeration(ObjectReference object) {
        return object.referenceType() instanceof ClassType type && type.isEnum();
    }

    private static boolean scalar(ObjectReference object) {
        return object instanceof StringReference || enumeration(object) || switch (object.referenceType().name()) {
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
            if (enumeration(object)) {
                return immutableText.computeIfAbsent(object.uniqueID(), id -> string(field(object, "name")));
            }
            if (scalar(object)) {
                return immutableText.computeIfAbsent(object.uniqueID(),
                        id -> Objects.toString(field(object, "value"), "∅"));
            }
            if (userObject(object)) {
                register(object);
            } else if (inlineDepth < MAX_INLINE_DEPTH && !object.referenceType().name().startsWith("codeatlas.lesson.")) {
                String inline = inlineCollection(object);
                if (inline != null) {
                    return inline;
                }
            }
            String fullName = object.referenceType().name();
            if (fullName.startsWith("codeatlas.lesson.Graph$")) {
                return lessonValue(object);
            }
            String simple = fullName.substring(Math.max(fullName.lastIndexOf('.'), fullName.lastIndexOf('$')) + 1);
            if (simple.isEmpty() || Character.isDigit(simple.charAt(0))) {
                simple = fullName.substring(fullName.lastIndexOf('.') + 1);
            }
            return simple + " #" + object.uniqueID();
        }
        return Objects.toString(value, "null");
    }

    /** Verschachtelte Sammlungen erscheinen als [a, b] bzw. {k=v}; null, wenn der Wert keine Sammlung ist. */
    private String inlineCollection(ObjectReference object) {
        inlineDepth++;
        try {
            Variable nested = readSafely("", object.referenceType().name(), object);
            if (!nested.collection()) {
                return null;
            }
            return nested.kind() == Kind.MAP ? nested.value() : "[" + String.join(", ", nested.items()) + "]";
        } catch (RuntimeException unreadable) {
            return null;
        } finally {
            inlineDepth--;
        }
    }

    /** Die Werte der Lehr-API (z. B. Graph.Edge) erscheinen als Edge{from="A", to="B", weight=7}. */
    private String lessonValue(ObjectReference object) {
        String fullName = object.referenceType().name();
        var parts = new ArrayList<String>();
        var declared = object.referenceType().fields().stream()
                .filter(field -> !field.isStatic() && !field.isSynthetic()).toList();
        var read = declared.isEmpty() ? Map.<com.sun.jdi.Field, Value>of() : object.getValues(declared);
        for (var field : declared) {
            Value value = read.get(field);
            parts.add(field.name() + "=" + (value instanceof ObjectReference reference && !scalar(reference)
                    && !(reference instanceof StringReference) ? "…" : describe(value)));
        }
        return fullName.substring(fullName.lastIndexOf('$') + 1) + "{" + String.join(", ", parts) + "}";
    }

    private static int number(Value value) {
        return ((IntegerValue) value).value();
    }

    private static String string(Value value) {
        return value instanceof StringReference reference ? reference.value() : "";
    }
}
