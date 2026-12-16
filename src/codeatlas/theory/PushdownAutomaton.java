package codeatlas.theory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Kellerautomat (nichtdeterministisch, mit ε-Übergängen) wie im NRW-Abitur: Ein Übergang liest ein Eingabezeichen
 * (oder ε) und das oberste Kellersymbol, wechselt den Zustand und ersetzt das Kellersymbol durch ein Kellerwort
 * (linkes Zeichen kommt nach oben, ε = nur entfernen). Akzeptiert wird per Endzustand, wenn das Wort ganz gelesen ist.
 * Reine Logik ohne UI.
 */
public final class PushdownAutomaton {
    public static final char EPS = 'ε';
    /** Obergrenze für Konfigurationen einer Simulation (Schutz vor ε-Schleifen, die den Keller wachsen lassen). */
    public static final int DEFAULT_LIMIT = 4000;

    /** Übergang »von –(eingabe, kellerTop / neuesKellerwort)→ nach«; push ist von oben nach unten notiert, "" = ε. */
    public record Transition(String from, char input, char pop, String push, String to) {
        public String label() {
            return input + ", " + pop + " / " + (push.isEmpty() ? "ε" : push);
        }

        @Override
        public String toString() {
            return "(" + from + ", " + input + ", " + pop + ") → (" + to + ", " + (push.isEmpty() ? "ε" : push) + ")";
        }
    }

    /** Konfiguration: Zustand, Anzahl gelesener Zeichen, Kellerinhalt (erstes Zeichen = oben). */
    public record Config(String state, int position, String stack) {
        /** Schreibweise (q, Resteingabe, Keller) wie im Unterricht. */
        public String show(String word) {
            String rest = word.substring(Math.min(position, word.length()));
            return "(" + state + ", " + (rest.isEmpty() ? "ε" : rest) + ", " + (stack.isEmpty() ? "ε" : stack) + ")";
        }
    }

    /** Knoten im Konfigurationsbaum; parent = -1 für die Startkonfiguration. */
    public record Node(int id, int parent, Config config, Transition via, int depth) {}

    /**
     * Ergebnis einer Simulation. nodes ist der (begrenzte) Konfigurationsbaum in Breitensuche-Reihenfolge, bereits
     * besuchte Konfigurationen werden nicht erneut aufgenommen. path ist der Weg zur akzeptierenden Konfiguration,
     * sonst zum am weitesten gekommenen Ast. limitHit: Die Suche wurde abgebrochen, das Ergebnis ist unsicher.
     */
    public record Run(String word, List<Node> nodes, boolean accepted, boolean limitHit, List<Node> path) {
        public List<Node> level(int depth) {
            return nodes.stream().filter(n -> n.depth() == depth).toList();
        }

        public int depth() {
            return nodes.stream().mapToInt(Node::depth).max().orElse(0);
        }

        /** Kinder eines Knotens. */
        public List<Node> children(int id) {
            return nodes.stream().filter(n -> n.parent() == id).toList();
        }
    }

    public enum Verdict { AKZEPTIERT, ABGELEHNT, UNSICHER }

    private final LinkedHashSet<String> states = new LinkedHashSet<>();
    private final LinkedHashSet<String> accepting = new LinkedHashSet<>();
    private final List<Transition> transitions = new ArrayList<>();
    private final Map<String, int[]> positions = new LinkedHashMap<>();
    private String start;
    private char stackStart = '#';

    // ---------- Bearbeiten ----------
    public boolean addState(String name) {
        if (name == null || name.isBlank() || name.contains(" ") || name.contains(",")) return false;
        boolean added = states.add(name);
        if (start == null) start = name;
        return added;
    }

    public void removeState(String name) {
        states.remove(name);
        accepting.remove(name);
        positions.remove(name);
        transitions.removeIf(t -> t.from.equals(name) || t.to.equals(name));
        if (name.equals(start)) start = states.isEmpty() ? null : states.iterator().next();
    }

    public boolean addTransition(String from, char input, char pop, String push, String to) {
        if (!states.contains(from) || !states.contains(to)) return false;
        if (pop == EPS) throw new IllegalArgumentException("Ein Übergang liest immer das oberste Kellersymbol (nicht ε).");
        if (push.indexOf(EPS) >= 0) push = push.replace(String.valueOf(EPS), "");
        var t = new Transition(from, input, pop, push, to);
        if (transitions.contains(t)) return false;
        transitions.add(t);
        return true;
    }

    public void removeTransition(Transition t) {
        transitions.remove(t);
    }

    public void removeTransitions(String from, String to) {
        transitions.removeIf(t -> t.from.equals(from) && t.to.equals(to));
    }

    public void setStart(String name) {
        if (states.contains(name)) start = name;
    }

    public void setAccepting(String name, boolean value) {
        if (!states.contains(name)) return;
        if (value) accepting.add(name);
        else accepting.remove(name);
    }

    public void setPosition(String name, int x, int y) {
        if (states.contains(name)) positions.put(name, new int[]{x, y});
    }

    public void setStackStart(char symbol) {
        if (symbol == EPS || Character.isWhitespace(symbol)) throw new IllegalArgumentException("Ungültiges Kellerstartsymbol");
        stackStart = symbol;
    }

    public Set<String> states() { return Collections.unmodifiableSet(states); }
    public Set<String> accepting() { return Collections.unmodifiableSet(accepting); }
    public List<Transition> transitions() { return Collections.unmodifiableList(transitions); }
    public String start() { return start; }
    public char stackStart() { return stackStart; }
    public int[] position(String name) { return positions.get(name); }
    public boolean hasPositions() { return states.stream().allMatch(positions::containsKey); }

    /**
     * Deterministisch, wenn es in keinem Zustand bei gleichem Kellersymbol zwei Übergänge mit gleichem Zeichen gibt
     * und keinen ε-Übergang neben einem Übergang mit Zeichen (bei gleichem Kellersymbol).
     */
    public boolean isDeterministic() {
        for (int i = 0; i < transitions.size(); i++) {
            for (int j = i + 1; j < transitions.size(); j++) {
                var a = transitions.get(i);
                var b = transitions.get(j);
                if (a.from.equals(b.from) && a.pop == b.pop && (a.input == b.input || a.input == EPS || b.input == EPS)) return false;
            }
        }
        return true;
    }

    public boolean hasEpsilon() {
        return transitions.stream().anyMatch(t -> t.input == EPS);
    }

    // ---------- Simulation ----------
    public Config initial() {
        return new Config(start, 0, String.valueOf(stackStart));
    }

    /** Alle Übergänge, die in dieser Konfiguration möglich sind, mit Folgekonfiguration. */
    public List<Map.Entry<Transition, Config>> successors(Config c, String word) {
        var out = new ArrayList<Map.Entry<Transition, Config>>();
        if (c.stack.isEmpty()) return out;
        char top = c.stack.charAt(0);
        for (var t : transitions) {
            if (!t.from.equals(c.state) || t.pop != top) continue;
            int pos = c.position;
            if (t.input != EPS) {
                if (pos >= word.length() || word.charAt(pos) != t.input) continue;
                pos++;
            }
            out.add(Map.entry(t, new Config(t.to, pos, t.push + c.stack.substring(1))));
        }
        return out;
    }

    public boolean isAccepting(Config c, String word) {
        return c.position == word.length() && accepting.contains(c.state);
    }

    public Run run(String word) {
        return run(word, DEFAULT_LIMIT);
    }

    /** Breitensuche über alle Konfigurationen bis zur ersten akzeptierenden oder bis zur Grenze. */
    public Run run(String word, int limit) {
        if (start == null) throw new IllegalArgumentException("Kein Startzustand gesetzt.");
        int maxStack = 2 * word.length() + 2 * states.size() + 16;
        var nodes = new ArrayList<Node>();
        var seen = new HashSet<Config>();
        Deque<Node> queue = new ArrayDeque<>();
        var root = new Node(0, -1, initial(), null, 0);
        nodes.add(root);
        seen.add(root.config);
        queue.add(root);
        boolean limitHit = false;
        Node found = isAccepting(root.config, word) ? root : null;
        while (found == null && !queue.isEmpty()) {
            Node n = queue.poll();
            for (var e : successors(n.config, word)) {
                Config next = e.getValue();
                if (next.stack.length() > maxStack || nodes.size() >= limit) {
                    limitHit = true;
                    continue;
                }
                if (!seen.add(next)) continue;
                var child = new Node(nodes.size(), n.id, next, e.getKey(), n.depth + 1);
                nodes.add(child);
                queue.add(child);
                if (isAccepting(next, word)) {
                    found = child;
                    break;
                }
            }
        }
        Node end = found;
        if (end == null) {
            for (Node n : nodes) {
                if (end == null || n.config.position > end.config.position
                        || (n.config.position == end.config.position && n.depth > end.depth)) end = n;
            }
        }
        var path = new ArrayList<Node>();
        for (Node n = end; n != null; n = n.parent < 0 ? null : nodes.get(n.parent)) path.add(0, n);
        return new Run(word, List.copyOf(nodes), found != null, found == null && limitHit, List.copyOf(path));
    }

    public Verdict verdict(String word) {
        Run r = run(word);
        return r.accepted ? Verdict.AKZEPTIERT : r.limitHit ? Verdict.UNSICHER : Verdict.ABGELEHNT;
    }

    public boolean accepts(String word) {
        return run(word).accepted;
    }

    /** Fehlermeldung für Aufgaben (null = in Ordnung). */
    public String problem(Set<Character> alphabet) {
        if (start == null) return "Kein Startzustand gesetzt. Ergänze eine Zeile »Start: q0«.";
        if (accepting.isEmpty()) return "Es gibt keinen Endzustand – so wird kein Wort akzeptiert. Markiere mindestens einen Zustand als Endzustand.";
        if (alphabet != null) {
            for (var t : transitions) {
                if (t.input != EPS && !alphabet.contains(t.input)) {
                    return "Eingabezeichen »" + t.input + "« im Übergang " + t + " ist nicht im Alphabet.";
                }
            }
        }
        return null;
    }

    /** Einfache Schichtenanordnung wie beim endlichen Automaten. */
    public void autoLayout() {
        positions.clear();
        var depth = new LinkedHashMap<String, Integer>();
        Deque<String> queue = new ArrayDeque<>();
        if (start != null) {
            depth.put(start, 0);
            queue.add(start);
        }
        while (!queue.isEmpty()) {
            String s = queue.poll();
            for (var t : transitions) {
                if (t.from.equals(s) && !depth.containsKey(t.to)) {
                    depth.put(t.to, depth.get(s) + 1);
                    queue.add(t.to);
                }
            }
        }
        int max = depth.values().stream().mapToInt(Integer::intValue).max().orElse(-1);
        for (String s : states) if (!depth.containsKey(s)) depth.put(s, ++max);
        var rows = new HashMap<Integer, Integer>();
        for (String s : states) {
            int d = depth.get(s);
            int row = rows.merge(d, 1, Integer::sum) - 1;
            positions.put(s, new int[]{80 + d * 190, 110 + row * 130 + (d % 2) * 20});
        }
    }

    // ---------- Text-Austausch ----------
    public String toText() {
        var sb = new StringBuilder("# CodeAtlas-Kellerautomat\n");
        sb.append("Zustände: ").append(String.join(", ", states)).append('\n');
        if (start != null) sb.append("Start: ").append(start).append('\n');
        sb.append("Kellerstart: ").append(stackStart).append('\n');
        sb.append("Akzeptierend: ").append(String.join(", ", accepting)).append('\n');
        for (var t : transitions) sb.append(t.from).append(" -").append(t.label()).append("-> ").append(t.to).append('\n');
        for (var e : positions.entrySet()) {
            sb.append("Position ").append(e.getKey()).append(' ').append(e.getValue()[0]).append(' ')
                    .append(e.getValue()[1]).append('\n');
        }
        return sb.toString();
    }

    private static final Pattern LINE = Pattern.compile("^(\\S+)\\s+-(.+)->\\s*(\\S+)$");

    /** Liest eine Beschriftung »a, X / YX« (ε oder eps für leer). Liefert {eingabe, kellerTop, push}. */
    public static String[] parseLabel(String label) {
        String[] slash = label.split("/", -1);
        if (slash.length != 2) throw new IllegalArgumentException("Beschriftung »" + label.strip() + "« als »a, X / YX« schreiben");
        String[] left = slash[0].split(",", -1);
        if (left.length != 2) throw new IllegalArgumentException("Vor dem / stehen Eingabezeichen und Kellersymbol, durch Komma getrennt: »a, X / YX«");
        String in = eps(left[0].strip());
        String pop = left[1].strip();
        String push = eps(slash[1].strip());
        if (in.length() > 1) throw new IllegalArgumentException("Eingabe »" + in + "«: genau ein Zeichen oder ε");
        if (pop.length() != 1 || pop.equals("ε")) throw new IllegalArgumentException("Kellersymbol »" + pop + "«: genau ein Zeichen (nicht ε)");
        if (push.contains(" ")) throw new IllegalArgumentException("Das neue Kellerwort »" + push + "« darf keine Leerzeichen enthalten");
        return new String[]{in.isEmpty() ? "ε" : in, pop, push};
    }

    private static String eps(String s) {
        return s.equals("ε") || s.equalsIgnoreCase("eps") ? "" : s;
    }

    public static PushdownAutomaton fromText(String text) {
        var a = new PushdownAutomaton();
        var pending = new ArrayList<String[]>();
        var pendingAccept = new ArrayList<String>();
        String pendingStart = null;
        int lineNo = 0;
        for (String raw : text.split("\\R")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String lower = line.toLowerCase();
            if (lower.startsWith("zustände:") || lower.startsWith("zustaende:")) {
                for (String s : list(line)) a.addState(s);
            } else if (lower.startsWith("start:")) {
                pendingStart = line.substring(line.indexOf(':') + 1).strip();
            } else if (lower.startsWith("kellerstart:")) {
                String s = line.substring(line.indexOf(':') + 1).strip();
                if (s.length() != 1) throw new IllegalArgumentException("Zeile " + lineNo + ": Kellerstart ist genau ein Zeichen, z. B. »Kellerstart: #«");
                a.setStackStart(s.charAt(0));
            } else if (lower.startsWith("akzeptierend:") || lower.startsWith("ende:")) {
                pendingAccept.addAll(list(line));
            } else if (lower.startsWith("position ")) {
                String[] p = line.split("\\s+");
                if (p.length != 4) throw new IllegalArgumentException("Zeile " + lineNo + ": »Position <Zustand> <x> <y>« erwartet");
                pending.add(new String[]{"pos", p[1], p[2], p[3]});
            } else if (line.contains("->")) {
                var m = LINE.matcher(line);
                if (!m.matches()) throw new IllegalArgumentException("Zeile " + lineNo + ": Übergang als »q0 -a, # / A#-> q1« schreiben");
                String[] l;
                try {
                    l = parseLabel(m.group(2));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Zeile " + lineNo + ": " + e.getMessage());
                }
                pending.add(new String[]{"t", m.group(1), l[0], l[1], l[2], m.group(3)});
            } else {
                throw new IllegalArgumentException("Zeile " + lineNo + " nicht verständlich: " + line);
            }
        }
        for (var t : pending) {
            if (t[0].equals("t")) {
                a.addState(t[1]);
                a.addState(t[5]);
            }
        }
        for (String s : pendingAccept) a.addState(s);
        if (pendingStart != null && !pendingStart.isEmpty()) {
            a.addState(pendingStart);
            a.setStart(pendingStart);
        }
        for (String s : pendingAccept) a.setAccepting(s, true);
        for (var t : pending) {
            if (t[0].equals("t")) {
                a.addTransition(t[1], t[2].charAt(0), t[3].charAt(0), t[4], t[5]);
            } else {
                try {
                    a.setPosition(t[1], Integer.parseInt(t[2]), Integer.parseInt(t[3]));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Ungültige Position für " + t[1]);
                }
            }
        }
        if (a.states.isEmpty()) throw new IllegalArgumentException("Der Kellerautomat hat keine Zustände");
        if (pendingStart == null || pendingStart.isEmpty()) {
            throw new IllegalArgumentException("Kein Startzustand gesetzt. Ergänze eine Zeile »Start: " + a.states.iterator().next() + "«.");
        }
        if (!a.hasPositions()) a.autoLayout();
        return a;
    }

    private static List<String> list(String line) {
        var out = new ArrayList<String>();
        for (String s : line.substring(line.indexOf(':') + 1).split("[,;\\s]+")) if (!s.isBlank()) out.add(s);
        return out;
    }

    public PushdownAutomaton copy() {
        return fromText(toText());
    }
}
