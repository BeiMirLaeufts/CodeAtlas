package codeatlas.model;

import codeatlas.model.GraphRoles.Direction;
import codeatlas.model.GraphRoles.EdgeFormat;
import codeatlas.model.GraphRoles.Role;
import codeatlas.model.RichValue.Entry;
import codeatlas.model.RichValue.Obj;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Baut aus dem Zustand eines Schritts und den Rollenzuordnungen das, was die Graphansicht zeichnet.
 * Ohne Zuordnung von Knoten oder Kanten bleibt der Testgraph die Grundlage; Besucht, Aktuell,
 * Warteschlange und Wert am Knoten werden dann nach Variablennamen erkannt.
 */
public final class RoleGraph {
    private static final int MAX_NODES = 60;
    private static final int INFINITY = 1_000_000_000;
    private static final Pattern EDGE_TEXT = Pattern.compile("^\\s*(.+?)\\s*(?:->|→|-)\\s*(.+?)(?::\\s*(-?\\d+))?\\s*$");
    private static final List<String> FROM = List.of("from", "von", "start", "source", "src", "u", "a",
            "quelle", "anfang", "knoten1", "k1", "ausgang");
    private static final List<String> TO = List.of("to", "nach", "end", "target", "dst", "dest", "v", "b",
            "ziel", "ende", "knoten2", "k2", "nachbar", "neighbor");
    private static final List<String> WEIGHT = List.of("weight", "gewicht", "cost", "kosten", "w", "laenge",
            "länge", "distance", "distanz", "length");
    private static final List<String> LIST_FIELDS = List.of("neighbors", "nachbarn", "adj", "adjazent",
            "kanten", "edges", "successors", "children", "kinder", "next", "nachfolger");

    /** Fertige Darstellungsdaten für einen Schritt. */
    public record View(List<String> nodes, List<GraphSpec.Edge> edges, boolean directed, boolean weighted,
                       boolean derived, Set<String> visited, List<String> frontier, String current,
                       GraphSpec.Edge currentEdge, Map<String, String> values, Set<String> markedEdges,
                       List<String> notes) {
        public boolean hasEdge(String from, String to) {
            return edges.stream().anyMatch(edge -> edge.from().equals(from) && edge.to().equals(to));
        }
    }

    private RoleGraph() {}

    public static View resolve(GraphSpec test, GraphRoles roles, Step step) {
        if (!roles.derivesStructure() && step != null) {
            View abitur = abiturGraph(step);
            if (abitur != null) return abitur;
        }
        var notes = new ArrayList<String>();
        List<String> nodes;
        List<GraphSpec.Edge> edges;
        boolean directed;
        boolean derived = false;
        List<Variable> variables = step == null ? List.of() : visibleVariables(step);
        if (roles.derivesStructure() && step != null) {
            derived = true;
            Variable nodeVariable = find(variables, roles, Role.NODES);
            Variable edgeVariable = find(variables, roles, Role.EDGES);
            nodes = new ArrayList<>(nodeLabels(nodeVariable, notes, variables));
            edges = edgeVariable == null ? new ArrayList<>()
                    : edges(edgeVariable, roles.format(), nodes, notes, variables);
            for (GraphSpec.Edge edge : edges) {
                addNode(nodes, edge.from());
                addNode(nodes, edge.to());
            }
            if (nodes.size() > MAX_NODES) {
                nodes = new ArrayList<>(nodes.subList(0, MAX_NODES));
                notes.add("Nur die ersten " + MAX_NODES + " Knoten werden gezeichnet.");
            }
            directed = switch (roles.direction()) {
                case DIRECTED -> true;
                case UNDIRECTED -> false;
                case AUTO -> roles.format() != EdgeFormat.EDGE_LIST && !symmetric(edges);
            };
            edges = directed ? edges : mergeUndirected(edges);
            if (nodeVariable == null && edgeVariable == null) {
                notes.add("Die zugeordneten Variablen sind in diesem Schritt nicht sichtbar.");
            }
        } else {
            nodes = new ArrayList<>(test.nodes());
            edges = new ArrayList<>(test.edges());
            directed = test.directed();
        }
        final List<String> nodeList = nodes;

        String current = null;
        GraphSpec.Edge currentEdge = null;
        Variable currentVariable = find(variables, roles, Role.CURRENT);
        if (currentVariable != null) {
            Object value = RichValue.parse(currentVariable.collection() && !currentVariable.items().isEmpty()
                    ? currentVariable.items().getFirst() : currentVariable.value());
            if (value instanceof Obj obj && RichValue.firstField(obj, FROM) != null
                    && RichValue.firstField(obj, TO) != null) {
                currentEdge = edge(obj, nodeList);
            } else if (!(value instanceof List<?>)) {
                String label = RichValue.label(value);
                if (!label.isEmpty() && !label.equals("null")) current = resolveNode(label, nodeList);
            }
        }

        var visited = new LinkedHashSet<String>();
        Variable visitedVariable = find(variables, roles, Role.VISITED);
        if (visitedVariable != null) {
            visited.addAll(visitedNodes(visitedVariable, nodeList));
        }

        var frontier = new ArrayList<String>();
        Variable frontierVariable = find(variables, roles, Role.FRONTIER);
        if (frontierVariable != null && frontierVariable.collection()) {
            for (String item : frontierVariable.items()) {
                if (item.equals("…")) continue;
                String label = RichValue.label(RichValue.parse(item));
                if (!label.isEmpty()) frontier.add(resolveNode(label, nodeList));
            }
        }

        var values = new LinkedHashMap<String, String>();
        Variable valueVariable = find(variables, roles, Role.DISTANCE);
        if (valueVariable != null && valueVariable.collection()) {
            List<String> items = valueVariable.items();
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).equals("…")) continue;
                Object parsed = RichValue.parse(items.get(i));
                if (parsed instanceof Entry entry) {
                    values.put(resolveNode(RichValue.label(entry.key()), nodeList), valueText(entry.value()));
                } else if (i < nodeList.size()) {
                    values.put(nodeList.get(i), valueText(parsed));
                }
            }
        }

        var marked = new LinkedHashSet<String>();
        Variable markedVariable = find(variables, roles, Role.MARKED_EDGES);
        if (markedVariable != null && markedVariable.collection()) {
            for (GraphSpec.Edge edge : edgesFrom(markedVariable.items(), EdgeFormat.EDGE_LIST, nodeList)) {
                marked.add(edge.from() + ":" + edge.to());
                if (!directed) marked.add(edge.to() + ":" + edge.from());
            }
        }
        if (step != null && derived) {
            var ghosts = new LinkedHashSet<String>();
            nodes.removeIf(label -> ghost(step, label, ghosts));
            edges.removeIf(edge -> ghost(step, edge.from(), ghosts) || ghost(step, edge.to(), ghosts));
            visited.removeIf(label -> ghost(step, label, ghosts));
            frontier.removeIf(label -> ghost(step, label, ghosts));
            values.keySet().removeIf(label -> ghost(step, label, ghosts));
            if (current != null && ghost(step, current, ghosts)) current = null;
            if (currentEdge != null && (ghost(step, currentEdge.from(), ghosts) || ghost(step, currentEdge.to(), ghosts))) {
                currentEdge = null;
            }
            for (String id : ghosts) notes.add("Verweis #" + id + " nicht lesbar");
        }
        boolean weighted = edges.stream().anyMatch(edge -> edge.weight() != 1);
        return new View(List.copyOf(nodes), List.copyOf(edges), directed, weighted, derived, visited, frontier,
                current, currentEdge, values, marked, notes);
    }

    private static final Pattern ABITUR_EDGE = Pattern.compile("^(.+)–(.+) \\((-?[0-9.Ee+-]+)\\)( ✓)?$");
    private static final String MARK = " ✓";

    /**
     * Ein Objekt der NRW-Abiturklasse Graph (Felder vertices und edges vom Typ List) wird automatisch gezeichnet:
     * markierte Knoten erscheinen als besucht, markierte Kanten hervorgehoben, Gewichte an den Kanten.
     */
    static View abiturGraph(Step step) {
        Trace.HeapObject graph = null;
        for (Trace.HeapObject object : step.heap()) {
            if (object.type().equals("Graph") && ref(object, "vertices") != 0 && ref(object, "edges") != 0) {
                graph = object;
                break;
            }
        }
        if (graph == null) return null;
        var nodes = new ArrayList<String>();
        var visited = new LinkedHashSet<String>();
        for (String text : abiturItems(step, ref(graph, "vertices"))) {
            boolean marked = text.endsWith(MARK);
            String id = marked ? text.substring(0, text.length() - MARK.length()) : text;
            addNode(nodes, id);
            if (marked) visited.add(id);
        }
        var edges = new ArrayList<GraphSpec.Edge>();
        var marked = new LinkedHashSet<String>();
        for (String text : abiturItems(step, ref(graph, "edges"))) {
            var match = ABITUR_EDGE.matcher(text);
            if (!match.matches()) continue;
            String from = match.group(1);
            String to = match.group(2);
            int weight;
            try {
                weight = (int) Math.round(Double.parseDouble(match.group(3)));
            } catch (NumberFormatException e) {
                weight = 1;
            }
            addNode(nodes, from);
            addNode(nodes, to);
            edges.add(edgeOf(from, to, weight));
            if (match.group(4) != null) {
                marked.add(from + ":" + to);
                marked.add(to + ":" + from);
            }
        }
        var notes = new ArrayList<String>();
        notes.add("NRW-Abiturklasse Graph: markierte Knoten und Kanten sind hervorgehoben.");
        boolean weighted = edges.stream().anyMatch(edge -> edge.weight() != 1);
        return new View(List.copyOf(nodes), List.copyOf(edges), false, weighted, true, visited, List.of(),
                null, null, Map.of(), marked, notes);
    }

    private static long ref(Trace.HeapObject object, String field) {
        for (Trace.Field candidate : object.fields()) {
            if (candidate.name().equals(field)) return candidate.ref();
        }
        return 0;
    }

    /** Inhalte einer Abitur-List aus dem Heap (List → first → ListNode.content/next). */
    private static List<String> abiturItems(Step step, long listId) {
        var items = new ArrayList<String>();
        Trace.HeapObject list = step.object(listId);
        long node = list == null ? 0 : ref(list, "first");
        var seen = new java.util.HashSet<Long>();
        while (node != 0 && seen.add(node) && items.size() < MAX_NODES * 4) {
            Trace.HeapObject entry = step.object(node);
            if (entry == null) break;
            for (Trace.Field field : entry.fields()) {
                if (field.name().equals("content") && !field.value().equals("null")) items.add(field.value());
            }
            node = ref(entry, "next");
        }
        return items;
    }

    private static final Pattern REFERENCE_LABEL = Pattern.compile("^(?:[\\w.$]+\\s)?#(\\d+)$");

    /**
     * Ein Verweis, dessen Felder nicht aufgelöst wurden ("List12 #57", "#113", oder eine Zahl, die genau eine
     * Objektnummer des Schritts ist und zu groß für einen Knotenindex), ist kein Knotenname.
     */
    private static boolean ghost(Step step, String label, Set<String> ids) {
        var match = REFERENCE_LABEL.matcher(label.strip());
        String id = null;
        if (match.matches()) {
            id = match.group(1);
        } else {
            Integer number = RichValue.integer(label);
            if (number != null && number >= MAX_NODES && step.object(number) != null) id = number.toString();
        }
        if (id == null) return false;
        ids.add(id);
        return true;
    }

    // ---- Variablen finden ---------------------------------------------------------------

    private static final java.util.regex.Pattern REFERENCE = java.util.regex.Pattern.compile("(\\w+) #(\\d+)");
    private static final int EXPAND_DEPTH = 3;

    private static final int PATH_DEPTH = 3;
    private static final int MAX_PATHS = 600;

    /**
     * Alle Variablen, die der Schritt zeigt: lokale Variablen, die der Aufrufer (alle Frames), statische Felder
     * und die Felder von Objekten als Pfade (this.adj, g.adj, g.knoten.kanten, bis Tiefe 3). Verweise auf Objekte
     * eigener Klassen ("Knoten #12") werden zu Knoten{name="A", ...} aufgelöst, damit die Rollen die Felder lesen.
     */
    public static List<Variable> visibleVariables(Step step) {
        var all = pathVariables(step);
        if (step.heap().isEmpty()) return all;
        var expanded = new ArrayList<Variable>();
        for (Variable variable : all) {
            expanded.add(new Variable(variable.name(), variable.type(), variable.kind(),
                    expand(step, variable.value(), EXPAND_DEPTH),
                    variable.items().stream().map(item -> expand(step, item, EXPAND_DEPTH)).toList(),
                    variable.ref(), variable.rows()));
        }
        return expanded;
    }

    /** Namen aller sichtbaren Variablen eines Schritts einschließlich Feldpfaden (ohne die Textauflösung). */
    public static List<String> variableNames(Step step) {
        return pathVariables(step).stream().map(Variable::name).toList();
    }

    private static List<Variable> pathVariables(Step step) {
        var all = new ArrayList<Variable>();
        var names = new LinkedHashSet<String>();
        var roots = new ArrayList<Variable>(step.variables());
        for (Variable fixed : step.statics()) roots.add(fixed);
        for (var frame : step.frames()) roots.addAll(frame.locals());
        for (Variable root : roots) {
            if (names.add(root.name())) all.add(root);
        }
        var byId = new java.util.HashMap<Long, Trace.HeapObject>();
        for (var object : step.heap()) byId.put(object.id(), object);
        for (Variable root : List.copyOf(all)) {
            if (root.ref() != 0) addFields(all, names, byId, root.name(), root.ref(), PATH_DEPTH, new ArrayList<>());
        }
        return all;
    }

    private static void addFields(List<Variable> all, Set<String> names, Map<Long, Trace.HeapObject> heap,
                                  String path, long ref, int depth, List<Long> seen) {
        var object = heap.get(ref);
        if (object == null || depth <= 0 || seen.contains(ref) || all.size() >= MAX_PATHS) return;
        seen.add(ref);
        for (var field : object.fields()) {
            String name = path + "." + field.name();
            if (!names.add(name)) continue;
            all.add(fieldVariable(name, field));
        }
        for (var field : object.fields()) {
            if (field.ref() != 0) {
                addFields(all, names, heap, path + "." + field.name(), field.ref(), depth - 1, seen);
            }
        }
        seen.remove(ref);
    }

    private static Variable fieldVariable(String name, Trace.Field field) {
        String text = field.value() == null ? "" : field.value();
        if (field.ref() != 0) {
            return new Variable(name, field.type(), Trace.Kind.OBJECT, text, List.of(), field.ref(), List.of());
        }
        if (text.startsWith("[") && text.endsWith("]")) {
            Trace.Kind kind = field.type().endsWith("[][]") ? Trace.Kind.GRID
                    : field.type().endsWith("[]") ? Trace.Kind.ARRAY : Trace.Kind.LIST;
            return new Variable(name, field.type(), kind, text, splitTop(text.substring(1, text.length() - 1)),
                    0L, List.of());
        }
        if (text.startsWith("{") && text.endsWith("}")) {
            return new Variable(name, field.type(), Trace.Kind.MAP, text,
                    splitTop(text.substring(1, text.length() - 1)), 0L, List.of());
        }
        return new Variable(name, field.type(), Trace.Kind.SCALAR, text, List.of(), 0L, List.of());
    }

    /** Teilt "a, b, [c, d]" an den Kommas der obersten Ebene (Anführungszeichen und Klammern bleiben ganz). */
    private static List<String> splitTop(String body) {
        var parts = new ArrayList<String>();
        int level = 0;
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (!quoted && "[{(".indexOf(c) >= 0) level++;
            else if (!quoted && "]})".indexOf(c) >= 0) level--;
            else if (!quoted && level == 0 && c == ',') {
                parts.add(body.substring(start, i).strip());
                start = i + 1;
            }
        }
        String rest = body.substring(start).strip();
        if (!rest.isEmpty()) parts.add(rest);
        return parts;
    }

    private static String expand(Step step, String text, int depth) {
        if (text == null || depth <= 0 || text.indexOf('#') < 0) return text;
        var matcher = REFERENCE.matcher(text);
        var out = new StringBuilder();
        while (matcher.find()) {
            var object = step.object(Long.parseLong(matcher.group(2)));
            String replacement = matcher.group();
            if (object != null && !object.fields().isEmpty()) {
                var parts = new ArrayList<String>();
                for (var field : object.fields()) {
                    parts.add(field.name() + "=" + expand(step, field.value(), depth - 1));
                }
                replacement = object.simpleType() + "{" + String.join(", ", parts) + "}";
            }
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** Zugeordnete Variable, oder bei "automatisch" die erste mit passendem Namen. */
    public static Variable find(List<Variable> variables, GraphRoles roles, Role role) {
        String bound = roles.binding(role);
        if (GraphRoles.NONE.equals(bound)) return null;
        if (bound != null) return named(variables, bound);
        if (role == Role.NODES || role == Role.EDGES) return null;
        for (String name : role.autoNames()) {
            Variable variable = named(variables, name);
            if (variable != null) return variable;
        }
        return null;
    }

    private static Variable named(List<Variable> variables, String name) {
        for (Variable variable : variables) {
            if (variable.name().equalsIgnoreCase(name)) return variable;
        }
        String suffix = "." + name.toLowerCase(Locale.ROOT);
        for (Variable variable : variables) {
            if (variable.name().toLowerCase(Locale.ROOT).endsWith(suffix)) return variable;
        }
        return null;
    }

    // ---- Knoten -------------------------------------------------------------------------

    private static List<String> nodeLabels(Variable variable, List<String> notes, List<Variable> variables) {
        var result = new ArrayList<String>();
        if (variable == null) return result;
        if (variable.collection()) {
            for (String item : variable.items()) {
                if (item.equals("…")) continue;
                Object parsed = RichValue.parse(item);
                String label = RichValue.label(parsed instanceof Entry entry ? entry.key() : parsed);
                if (!label.isEmpty()) addNode(result, label);
            }
        } else {
            Integer count = RichValue.integer(variable.value());
            if (count == null && (variable.ref() != 0 || variable.value().contains("{"))) {
                notes.add("„" + variable.name() + "“ ist keine Sammlung und keine Zahl." + suggestion(variable, variables, false));
            } else if (count != null) {
                for (int i = 0; i < Math.min(count, MAX_NODES); i++) result.add(Integer.toString(i));
            } else {
                String label = RichValue.label(RichValue.parse(variable.value()));
                if (!label.isEmpty() && !label.equals("null")) result.add(label);
            }
        }
        return result;
    }

    private static void addNode(List<String> nodes, String name) {
        if (!name.isEmpty() && !nodes.contains(name)) nodes.add(name);
    }

    /** Ein Name, der ein Knoten ist, bleibt; eine Zahl außerhalb der Knotennamen zählt als Index. */
    private static String resolveNode(String label, List<String> nodes) {
        if (nodes.contains(label)) return label;
        Integer index = RichValue.integer(label);
        if (index != null && index >= 0 && index < nodes.size()) return nodes.get(index);
        return label;
    }

    // ---- Kanten -------------------------------------------------------------------------

    private static List<GraphSpec.Edge> edges(Variable variable, EdgeFormat format, List<String> nodes,
                                              List<String> notes, List<Variable> variables) {
        if (!variable.collection()) {
            notes.add("„" + variable.name() + "“ ist keine Sammlung oder kein Array." + suggestion(variable, variables, true));
            return new ArrayList<>();
        }
        if (variable.items().contains("…")) notes.add("Nur die ersten Einträge von „" + variable.name() + "“ sind sichtbar.");
        return edgesFrom(variable.items(), format, nodes);
    }

    /** " Meintest du g.adj?" — Felder des Objekts, die eine Sammlung (oder bei Knoten auch eine Zahl) sind. */
    private static String suggestion(Variable variable, List<Variable> variables, boolean collectionsOnly) {
        String prefix = variable.name() + ".";
        var found = new ArrayList<String>();
        for (Variable other : variables) {
            if (!other.name().startsWith(prefix)) continue;
            if (other.collection() || !collectionsOnly && RichValue.integer(other.value()) != null) found.add(other.name());
        }
        if (found.isEmpty()) return variable.ref() != 0 ? " Das Objekt hat keine passenden Felder." : "";
        return " Meintest du " + String.join(" oder ", found.subList(0, Math.min(3, found.size()))) + "?";
    }

    static List<GraphSpec.Edge> edgesFrom(List<String> items, EdgeFormat format, List<String> nodes) {
        var result = new ArrayList<GraphSpec.Edge>();
        int row = 0;
        for (String text : items) {
            if (text.equals("…")) continue;
            Object item = RichValue.parse(text);
            switch (format) {
                case EDGE_LIST -> listEdge(item, nodes, result);
                case ADJACENCY_LIST -> adjacencyRow(item, row, nodes, result);
                case MATRIX -> matrixRow(item, row, nodes, result);
            }
            row++;
        }
        return result;
    }

    private static void listEdge(Object item, List<String> nodes, List<GraphSpec.Edge> into) {
        if (item instanceof String text) {
            var match = EDGE_TEXT.matcher(text);
            if (match.matches()) {
                into.add(edgeOf(match.group(1), match.group(2), match.group(3) == null ? 1
                        : Integer.parseInt(match.group(3))));
            }
        } else if (item instanceof List<?> list && list.size() >= 2 && list.size() <= 3) {
            Integer weight = list.size() == 3 ? RichValue.integer(list.get(2)) : Integer.valueOf(1);
            into.add(edgeOf(resolveNode(RichValue.label(list.get(0)), nodes),
                    resolveNode(RichValue.label(list.get(1)), nodes), weight == null ? 1 : weight));
        } else if (item instanceof Obj obj) {
            GraphSpec.Edge edge = edge(obj, nodes);
            if (edge != null) into.add(edge);
        } else if (item instanceof Entry) {
            adjacencyRow(item, 0, nodes, into);
        }
    }

    /** Kante aus einem Objekt mit von/nach/gewicht-Feldern; ohne passende Namen zählen die ersten Felder. */
    private static GraphSpec.Edge edge(Obj obj, List<String> nodes) {
        Object from = RichValue.firstField(obj, FROM);
        Object to = RichValue.firstField(obj, TO);
        Object weight = RichValue.firstField(obj, WEIGHT);
        if (from == null || to == null) {
            var values = new ArrayList<>(obj.fields().values());
            if (values.size() < 2) return null;
            from = values.get(0);
            to = values.get(1);
            if (weight == null && values.size() > 2) weight = values.get(2);
        }
        Integer w = RichValue.integer(weight);
        return edgeOf(resolveNode(RichValue.label(from), nodes), resolveNode(RichValue.label(to), nodes),
                w == null ? 1 : w);
    }

    private static GraphSpec.Edge edgeOf(String from, String to, int weight) {
        return new GraphSpec.Edge(from.strip(), to.strip(), weight);
    }

    private static void adjacencyRow(Object item, int row, List<String> nodes, List<GraphSpec.Edge> into) {
        String from;
        Object targets;
        boolean indexBased = false;
        if (item instanceof Entry entry) {
            from = resolveNode(RichValue.label(entry.key()), nodes);
            targets = entry.value();
        } else if (item instanceof List<?>) {
            from = row < nodes.size() ? nodes.get(row) : Integer.toString(row);
            targets = item;
            indexBased = true;
        } else if (item instanceof Obj obj) {
            from = RichValue.label(obj);
            targets = null;
            for (String name : LIST_FIELDS) {
                if (RichValue.field(obj, name) instanceof List<?> list) {
                    targets = list;
                    break;
                }
            }
            if (targets == null) {
                for (Object field : obj.fields().values()) {
                    if (field instanceof List<?>) {
                        targets = field;
                        break;
                    }
                }
            }
            if (targets == null) return;
        } else {
            return;
        }
        List<?> list = targets instanceof List<?> l ? l : List.of(targets);
        for (Object target : list) {
            if (target instanceof Entry entry) {
                Integer weight = RichValue.integer(entry.value());
                into.add(edgeOf(from, resolveIf(RichValue.label(entry.key()), nodes, indexBased),
                        weight == null ? 1 : weight));
            } else if (target instanceof Obj obj && RichValue.firstField(obj, TO) != null) {
                Integer weight = RichValue.integer(RichValue.firstField(obj, WEIGHT));
                into.add(edgeOf(from, resolveIf(RichValue.label(RichValue.firstField(obj, TO)), nodes, indexBased),
                        weight == null ? 1 : weight));
            } else {
                String label = RichValue.label(target);
                if (!label.isEmpty() && !label.equals("…") && !label.equals("null")) {
                    into.add(edgeOf(from, resolveIf(label, nodes, indexBased), 1));
                }
            }
        }
    }

    private static String resolveIf(String label, List<String> nodes, boolean indexBased) {
        return indexBased ? resolveNode(label, nodes) : label;
    }

    private static void matrixRow(Object item, int row, List<String> nodes, List<GraphSpec.Edge> into) {
        if (!(item instanceof List<?> cells)) return;
        String from = row < nodes.size() ? nodes.get(row) : Integer.toString(row);
        for (int column = 0; column < cells.size(); column++) {
            String cell = RichValue.label(cells.get(column)).strip();
            if (cell.isEmpty() || cell.equals("…") || cell.equals("false") || cell.equals("null")) continue;
            int weight;
            if (cell.equals("true")) {
                weight = 1;
            } else {
                Integer number = RichValue.integer(cell);
                if (number == null || number == 0 || Math.abs(number) >= INFINITY) continue;
                weight = number;
            }
            String to = column < nodes.size() ? nodes.get(column) : Integer.toString(column);
            if (!from.equals(to)) into.add(edgeOf(from, to, weight));
        }
    }

    private static boolean symmetric(List<GraphSpec.Edge> edges) {
        var keys = new LinkedHashSet<String>();
        for (GraphSpec.Edge edge : edges) keys.add(edge.from() + ":" + edge.to());
        for (GraphSpec.Edge edge : edges) {
            if (!keys.contains(edge.to() + ":" + edge.from())) return false;
        }
        return true;
    }

    private static List<GraphSpec.Edge> mergeUndirected(List<GraphSpec.Edge> edges) {
        var seen = new LinkedHashSet<String>();
        var result = new ArrayList<GraphSpec.Edge>();
        for (GraphSpec.Edge edge : edges) {
            if (edge.from().equals(edge.to())) continue;
            String key = edge.from().compareTo(edge.to()) <= 0 ? edge.from() + ":" + edge.to()
                    : edge.to() + ":" + edge.from();
            if (seen.add(key)) result.add(edge);
        }
        return result;
    }

    // ---- Besucht, Werte -----------------------------------------------------------------

    private static Set<String> visitedNodes(Variable variable, List<String> nodes) {
        var result = new LinkedHashSet<String>();
        if (!variable.collection()) return result;
        List<String> items = variable.items();
        boolean flags = !items.isEmpty() && items.stream().allMatch(item -> item.equals("true")
                || item.equals("false") || item.equals("…"));
        for (int i = 0; i < items.size(); i++) {
            String item = items.get(i);
            if (item.equals("…")) continue;
            if (flags) {
                if (item.equals("true") && i < nodes.size()) result.add(nodes.get(i));
                continue;
            }
            Object parsed = RichValue.parse(item);
            if (parsed instanceof Entry entry) {
                String flag = RichValue.label(entry.value());
                if (!flag.equals("false") && !flag.equals("0") && !flag.equals("null")) {
                    result.add(resolveNode(RichValue.label(entry.key()), nodes));
                }
            } else {
                String label = RichValue.label(parsed);
                if (!label.isEmpty()) result.add(resolveNode(label, nodes));
            }
        }
        return result;
    }

    private static String valueText(Object value) {
        String text = RichValue.label(value);
        Integer number = RichValue.integer(text);
        if (number != null && Math.abs(number) >= INFINITY) return number > 0 ? "∞" : "-∞";
        return text;
    }
}
