package codeatlas.theory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Deterministische Einband-Turingmaschine. Das Blank ist »_«. Reine Logik ohne UI. */
public final class TuringMachine {
    public static final char BLANK = '_';

    public record Rule(String state, char read, String next, char write, char move) {
        @Override
        public String toString() {
            return state + " " + read + " -> " + next + " " + write + " " + move;
        }
    }

    /** Momentaufnahme: Zustand, gesamter bisher benutzter Bandabschnitt und Kopfposition darin. */
    public record Config(int step, String state, String tape, int head, Rule applied) {}

    public enum Status { ENDZUSTAND, KEIN_UEBERGANG, SCHRITTLIMIT }

    public record Run(List<Config> configs, Status status) {
        public Config last() { return configs.get(configs.size() - 1); }

        /** Bandinhalt ohne führende und abschließende Blanks. */
        public String output() { return TuringMachine.trim(last().tape()); }

        public boolean accepted() { return status == Status.ENDZUSTAND; }
    }

    private final String start;
    private final Set<String> ends = new LinkedHashSet<>();
    private final List<Rule> rules = new ArrayList<>();

    public TuringMachine(String start, Set<String> ends, List<Rule> rules) {
        this.start = start;
        this.ends.addAll(ends);
        this.rules.addAll(rules);
    }

    public String start() { return start; }
    public Set<String> ends() { return Set.copyOf(ends); }
    public List<Rule> rules() { return List.copyOf(rules); }

    static String trim(String tape) {
        int a = 0;
        int b = tape.length();
        while (a < b && tape.charAt(a) == BLANK) a++;
        while (b > a && tape.charAt(b - 1) == BLANK) b--;
        return tape.substring(a, b);
    }

    public Run run(String input, int maxSteps) {
        var table = new HashMap<String, Rule>();
        for (Rule r : rules) table.put(r.state + "\0" + r.read, r);
        var tape = new StringBuilder(input.isEmpty() ? String.valueOf(BLANK) : input);
        int head = 0;
        String state = start;
        var configs = new ArrayList<Config>();
        configs.add(new Config(0, state, tape.toString(), head, null));
        for (int step = 1; ; step++) {
            if (ends.contains(state)) return new Run(configs, Status.ENDZUSTAND);
            Rule rule = table.get(state + "\0" + tape.charAt(head));
            if (rule == null) return new Run(configs, Status.KEIN_UEBERGANG);
            if (step > maxSteps) return new Run(configs, Status.SCHRITTLIMIT);
            tape.setCharAt(head, rule.write);
            switch (rule.move) {
                case 'R' -> head++;
                case 'L' -> head--;
                default -> { }
            }
            if (head < 0) {
                tape.insert(0, BLANK);
                head = 0;
            }
            if (head >= tape.length()) tape.append(BLANK);
            state = rule.next;
            configs.add(new Config(step, state, tape.toString(), head, rule));
        }
    }

    // ---------- Text ----------
    public String toText() {
        var sb = new StringBuilder("# CodeAtlas-Turingmaschine (Blank = _)\n");
        sb.append("Start: ").append(start).append('\n');
        sb.append("Ende: ").append(String.join(", ", ends)).append('\n');
        for (Rule r : rules) sb.append(r).append('\n');
        return sb.toString();
    }

    public static TuringMachine fromText(String text) {
        String start = null;
        var ends = new LinkedHashSet<String>();
        var rules = new ArrayList<Rule>();
        var seen = new HashSet<String>();
        int lineNo = 0;
        for (String raw : text.split("\\R")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String lower = line.toLowerCase();
            if (lower.startsWith("start:")) {
                start = line.substring(6).strip();
            } else if (lower.startsWith("ende:")) {
                for (String s : line.substring(5).split("[,;\\s]+")) if (!s.isBlank()) ends.add(s);
            } else {
                String[] p = line.split("\\s+");
                if (p.length != 6 || !p[2].equals("->") || p[1].length() != 1 || p[4].length() != 1
                        || p[5].length() != 1 || "LRN".indexOf(p[5].charAt(0)) < 0) {
                    throw new IllegalArgumentException("Zeile " + lineNo
                            + ": Regel als »q0 a -> q1 b R« schreiben (Zustand Lesen -> Folgezustand Schreiben Richtung L/R/N)");
                }
                if (!seen.add(p[0] + "\0" + p[1])) {
                    throw new IllegalArgumentException("Zeile " + lineNo + ": Für " + p[0] + " und »" + p[1]
                            + "« gibt es schon eine Regel (die Maschine muss deterministisch sein)");
                }
                rules.add(new Rule(p[0], p[1].charAt(0), p[3], p[4].charAt(0), p[5].charAt(0)));
            }
        }
        if (start == null || start.isEmpty()) throw new IllegalArgumentException("Es fehlt die Zeile »Start: q0«");
        return new TuringMachine(start, ends, rules);
    }
}
