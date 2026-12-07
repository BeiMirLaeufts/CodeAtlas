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
import java.util.TreeSet;

/** Endlicher Automat (NEA mit ε-Übergängen; ein DEA ist ein Spezialfall). Reine Logik ohne UI. */
public final class Automaton {
    public static final char EPS = 'ε';

    public record Transition(String from, char symbol, String to) {}

    /** Ein Schritt der Simulation: nach {@code position} gelesenen Zeichen sind {@code active} Zustände aktiv. */
    public record Step(int position, char read, Set<String> active) {}

    /** Ein Eintrag der Potenzmengenkonstruktion. */
    public record SubsetStep(Set<String> from, char symbol, Set<String> moved, Set<String> to, boolean isNew) {}

    public record SubsetResult(Automaton dfa, List<SubsetStep> steps) {}

    private final LinkedHashSet<String> states = new LinkedHashSet<>();
    private final LinkedHashSet<String> accepting = new LinkedHashSet<>();
    private final List<Transition> transitions = new ArrayList<>();
    private final Map<String, int[]> positions = new LinkedHashMap<>();
    private String start;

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

    public boolean addTransition(String from, char symbol, String to) {
        if (!states.contains(from) || !states.contains(to)) return false;
        var t = new Transition(from, symbol == 0 ? EPS : symbol, to);
        if (transitions.contains(t)) return false;
        transitions.add(t);
        return true;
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

    // ---------- Abfragen ----------
    public Set<String> states() { return Collections.unmodifiableSet(states); }
    public Set<String> accepting() { return Collections.unmodifiableSet(accepting); }
    public List<Transition> transitions() { return Collections.unmodifiableList(transitions); }
    public String start() { return start; }
    public int[] position(String name) { return positions.get(name); }
    public boolean hasPositions() { return states.stream().allMatch(positions::containsKey); }

    public Set<Character> alphabet() {
        var set = new TreeSet<Character>();
        for (var t : transitions) if (t.symbol != EPS) set.add(t.symbol);
        return set;
    }

    public boolean hasEpsilon() {
        return transitions.stream().anyMatch(t -> t.symbol == EPS);
    }

    /** Deterministisch: keine ε-Übergänge, höchstens ein Ziel je (Zustand, Zeichen). */
    public boolean isDeterministic() {
        if (hasEpsilon()) return false;
        var seen = new HashSet<String>();
        for (var t : transitions) if (!seen.add(t.from + "\0" + t.symbol)) return false;
        return true;
    }

    /** Vollständig: jeder Zustand hat für jedes Zeichen des Alphabets einen Übergang. */
    public boolean isComplete(Set<Character> alphabet) {
        for (String s : states) {
            for (char c : alphabet) {
                if (transitions.stream().noneMatch(t -> t.from.equals(s) && t.symbol == c)) return false;
            }
        }
        return true;
    }

    // ---------- Simulation ----------
    public Set<String> closure(Set<String> input) {
        var result = new TreeSet<>(input);
        Deque<String> work = new ArrayDeque<>(input);
        while (!work.isEmpty()) {
            String s = work.pop();
            for (var t : transitions) {
                if (t.from.equals(s) && t.symbol == EPS && result.add(t.to)) work.push(t.to);
            }
        }
        return result;
    }

    public Set<String> move(Set<String> from, char symbol) {
        var result = new TreeSet<String>();
        for (var t : transitions) if (t.symbol == symbol && from.contains(t.from)) result.add(t.to);
        return result;
    }

    /** Zustandsmengen nach 0, 1, … n gelesenen Zeichen. */
    public List<Step> trace(String word) {
        var steps = new ArrayList<Step>();
        Set<String> current = start == null ? new TreeSet<>() : closure(Set.of(start));
        steps.add(new Step(0, (char) 0, current));
        for (int i = 0; i < word.length(); i++) {
            current = closure(move(current, word.charAt(i)));
            steps.add(new Step(i + 1, word.charAt(i), current));
        }
        return steps;
    }

    public boolean accepts(String word) {
        var steps = trace(word);
        Set<String> last = steps.get(steps.size() - 1).active();
        for (String s : last) if (accepting.contains(s)) return true;
        return false;
    }

    // ---------- Konstruktionen ----------
    public static String setName(Set<String> set) {
        return set.isEmpty() ? "∅" : "{" + String.join(",", new TreeSet<>(set)) + "}";
    }

    /** Zustandsname im DEA (ohne Komma, damit der Text-Export lesbar bleibt). */
    public static String stateName(Set<String> set) {
        return setName(set).replace(',', '|');
    }

    /** Anzeigeform eines Zustandsnamens (»{q0|q1}« wird zu »{q0,q1}«). */
    public static String display(String stateName) {
        return stateName.replace('|', ',');
    }

    /** Potenzmengenkonstruktion NEA → DEA, jeder Schritt wird protokolliert. */
    public SubsetResult toDfa() {
        if (start == null) throw new IllegalArgumentException("Kein Startzustand gesetzt – ohne Start lässt sich nichts umwandeln.");
        var dfa = new Automaton();
        var steps = new ArrayList<SubsetStep>();
        var alphabet = alphabet();
        Set<String> first = start == null ? new TreeSet<>() : closure(Set.of(start));
        var known = new LinkedHashMap<String, Set<String>>();
        Deque<Set<String>> queue = new ArrayDeque<>();
        known.put(stateName(first), first);
        queue.add(first);
        dfa.addState(stateName(first));
        dfa.setStart(stateName(first));
        while (!queue.isEmpty()) {
            Set<String> from = queue.poll();
            String fromName = stateName(from);
            for (char c : alphabet) {
                Set<String> moved = move(from, c);
                Set<String> to = closure(moved);
                String toName = stateName(to);
                boolean isNew = !known.containsKey(toName);
                if (isNew) {
                    known.put(toName, to);
                    queue.add(to);
                    dfa.addState(toName);
                }
                dfa.addTransition(fromName, c, toName);
                steps.add(new SubsetStep(from, c, moved, to, isNew));
            }
        }
        for (var entry : known.entrySet()) {
            if (entry.getValue().stream().anyMatch(accepting::contains)) dfa.setAccepting(entry.getKey(), true);
        }
        dfa.autoLayout();
        return new SubsetResult(dfa, steps);
    }

    /** Minimierung (Äquivalenzklassen nach Moore) eines DEA; ein NEA wird zuvor umgewandelt. */
    public Automaton minimize() {
        if (start == null) throw new IllegalArgumentException("Kein Startzustand gesetzt – ohne Start lässt sich nichts minimieren.");
        Automaton dfa = isDeterministic() ? this : toDfa().dfa();
        var alphabet = dfa.alphabet();
        var reachable = new LinkedHashSet<String>();
        Deque<String> queue = new ArrayDeque<>();
        if (dfa.start != null) {
            reachable.add(dfa.start);
            queue.add(dfa.start);
        }
        while (!queue.isEmpty()) {
            String s = queue.poll();
            for (var t : dfa.transitions) if (t.from.equals(s) && reachable.add(t.to)) queue.add(t.to);
        }
        String trap = "∅*";
        var delta = new HashMap<String, String>();
        for (var t : dfa.transitions) if (reachable.contains(t.from)) delta.put(t.from + "\0" + t.symbol, t.to);
        boolean needTrap = false;
        for (String s : reachable) for (char c : alphabet) if (!delta.containsKey(s + "\0" + c)) needTrap = true;
        var all = new ArrayList<>(reachable);
        if (needTrap) {
            all.add(trap);
            for (String s : all) for (char c : alphabet) delta.putIfAbsent(s + "\0" + c, trap);
        }
        var cls = new HashMap<String, Integer>();
        for (String s : all) cls.put(s, dfa.accepting.contains(s) ? 1 : 0);
        while (true) {
            var signature = new HashMap<String, Integer>();
            var next = new HashMap<String, Integer>();
            for (String s : all) {
                var sb = new StringBuilder().append(cls.get(s));
                for (char c : alphabet) sb.append(',').append(cls.get(delta.get(s + "\0" + c)));
                next.put(s, signature.computeIfAbsent(sb.toString(), k -> signature.size()));
            }
            boolean same = new HashSet<>(next.values()).size() == new HashSet<>(cls.values()).size();
            cls.clear();
            cls.putAll(next);
            if (same) break;
        }
        var groups = new LinkedHashMap<Integer, TreeSet<String>>();
        for (String s : all) groups.computeIfAbsent(cls.get(s), k -> new TreeSet<>()).add(s);
        var result = new Automaton();
        var name = new HashMap<Integer, String>();
        var order = new ArrayList<Integer>();
        if (dfa.start != null) order.add(cls.get(dfa.start));
        for (int c : groups.keySet()) if (!order.contains(c)) order.add(c);
        int n = 0;
        for (int c : order) {
            String label = "m" + n++;
            name.put(c, label);
            result.addState(label);
        }
        if (dfa.start != null) result.setStart(name.get(cls.get(dfa.start)));
        for (int c : order) {
            String rep = groups.get(c).first();
            if (dfa.accepting.contains(rep)) result.setAccepting(name.get(c), true);
            for (char a : alphabet) result.addTransition(name.get(c), a, name.get(cls.get(delta.get(rep + "\0" + a))));
        }
        result.autoLayout();
        return result;
    }

    /** Kürzestes Wort, das genau einer der beiden Automaten akzeptiert; null bei Äquivalenz. */
    public static String distinguishingWord(Automaton a, Automaton b) {
        var alphabet = new TreeSet<Character>(a.alphabet());
        alphabet.addAll(b.alphabet());
        record Pair(Set<String> x, Set<String> y) {}
        Set<String> sa = a.start == null ? new TreeSet<>() : a.closure(Set.of(a.start));
        Set<String> sb = b.start == null ? new TreeSet<>() : b.closure(Set.of(b.start));
        var seen = new HashSet<Pair>();
        var queue = new ArrayDeque<Map.Entry<Pair, String>>();
        var first = new Pair(sa, sb);
        seen.add(first);
        queue.add(Map.entry(first, ""));
        while (!queue.isEmpty()) {
            var entry = queue.poll();
            var p = entry.getKey();
            boolean acceptA = p.x.stream().anyMatch(a.accepting::contains);
            boolean acceptB = p.y.stream().anyMatch(b.accepting::contains);
            if (acceptA != acceptB) return entry.getValue();
            for (char c : alphabet) {
                var next = new Pair(a.closure(a.move(p.x, c)), b.closure(b.move(p.y, c)));
                if (seen.add(next)) queue.add(Map.entry(next, entry.getValue() + c));
            }
        }
        return null;
    }

    /**
     * Prüft, ob der Automat für eine Aufgabe brauchbar ist: Startzustand vorhanden und nur Zeichen aus dem Alphabet
     * (ε ausgenommen). Liefert eine deutsche Fehlermeldung oder null.
     */
    public String problem(Set<Character> alphabet) {
        if (start == null) return "Kein Startzustand gesetzt. Ergänze eine Zeile »Start: q0«.";
        if (alphabet != null) {
            for (var t : transitions) {
                if (t.symbol != EPS && !alphabet.contains(t.symbol)) {
                    return "Zeichen »" + t.symbol + "« im Übergang " + t.from + " -" + t.symbol + "-> " + t.to
                            + " ist nicht im Alphabet {" + alphabet.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","))
                            + "}.";
                }
            }
        }
        return null;
    }

    /** Einfache Schichtenanordnung für Automaten ohne gespeicherte Positionen. */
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
            positions.put(s, new int[]{70 + d * 120, 70 + row * 100 + (d % 2) * 20});
        }
    }

    // ---------- Text-Austausch ----------
    public String toText() {
        var sb = new StringBuilder("# CodeAtlas-Automat\n");
        sb.append("Zustände: ").append(String.join(", ", states)).append('\n');
        if (start != null) sb.append("Start: ").append(start).append('\n');
        sb.append("Akzeptierend: ").append(String.join(", ", accepting)).append('\n');
        for (var t : transitions) sb.append(t.from).append(" -").append(t.symbol).append("-> ").append(t.to).append('\n');
        for (var e : positions.entrySet()) {
            sb.append("Position ").append(e.getKey()).append(' ').append(e.getValue()[0]).append(' ')
                    .append(e.getValue()[1]).append('\n');
        }
        return sb.toString();
    }

    public static Automaton fromText(String text) {
        var a = new Automaton();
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
            } else if (lower.startsWith("akzeptierend:") || lower.startsWith("ende:")) {
                pendingAccept.addAll(list(line));
            } else if (lower.startsWith("position ")) {
                String[] p = line.split("\\s+");
                if (p.length != 4) throw new IllegalArgumentException("Zeile " + lineNo + ": »Position <Zustand> <x> <y>« erwartet");
                pending.add(new String[]{"pos", p[1], p[2], p[3]});
            } else if (line.contains("->")) {
                String[] p = line.split("\\s+");
                if (p.length != 3 || p[1].length() != 4 || !p[1].startsWith("-") || !p[1].endsWith("->")) {
                    throw new IllegalArgumentException("Zeile " + lineNo + ": Übergang als »q0 -a-> q1« schreiben (ε für Leerübergang)");
                }
                pending.add(new String[]{"t", p[0], p[1].substring(1, 2), p[2]});
            } else {
                throw new IllegalArgumentException("Zeile " + lineNo + " nicht verständlich: " + line);
            }
        }
        for (var t : pending) {
            if (t[0].equals("t")) {
                a.addState(t[1]);
                a.addState(t[3]);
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
                a.addTransition(t[1], t[2].charAt(0), t[3]);
            } else {
                try {
                    a.setPosition(t[1], Integer.parseInt(t[2]), Integer.parseInt(t[3]));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Ungültige Position für " + t[1]);
                }
            }
        }
        if (a.states.isEmpty()) throw new IllegalArgumentException("Der Automat hat keine Zustände");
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

    public Automaton copy() {
        return fromText(toText());
    }
}
