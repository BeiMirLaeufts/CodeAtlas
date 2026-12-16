package codeatlas.theory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Kontextfreie Grammatik. Nichtterminale sind Großbuchstaben (optional mit Apostroph), alles andere
 * sind Terminalzeichen; ε steht für das leere Wort. Reine Logik ohne UI.
 */
public final class Grammar {
    public record Rule(String lhs, List<String> rhs) {
        @Override
        public String toString() {
            return lhs + " → " + (rhs.isEmpty() ? "ε" : String.join("", rhs));
        }
    }

    /** Knoten eines Ableitungsbaums; {@code nonterminal} ist falsch bei Terminalen und ε-Blättern. */
    public static final class Tree {
        public final String symbol;
        public final boolean nonterminal;
        public final List<Tree> kids;
        public final Rule rule;

        Tree(String symbol, boolean nonterminal, List<Tree> kids, Rule rule) {
            this.symbol = symbol;
            this.nonterminal = nonterminal;
            this.kids = kids;
            this.rule = rule;
        }

        /** Das Wort, das die Blätter ergeben. */
        public String yield() {
            if (!nonterminal) return symbol.equals("ε") ? "" : symbol;
            var sb = new StringBuilder();
            for (Tree k : kids) sb.append(k.yield());
            return sb.toString();
        }

        /** Struktureller Vergleich (zwei Bäume sind gleich, wenn gleiche Regeln gleich angewendet wurden). */
        public String signature() {
            if (!nonterminal) return symbol;
            var sb = new StringBuilder("(").append(symbol);
            for (Tree k : kids) sb.append(' ').append(k.signature());
            return sb.append(')').toString();
        }
    }

    /** Ein Ableitungsschritt: Satzform nach der Regelanwendung und der dabei ersetzte Baumknoten. */
    public record DerivationStep(String form, Rule rule, Tree expanded) {}

    public record CykResult(boolean accepted, List<String> word, List<List<Set<String>>> table) {}

    private final List<Rule> rules = new ArrayList<>();
    private final String start;

    private Grammar cnfCache;

    public Grammar(String start, List<Rule> rules) {
        this.start = start;
        this.rules.addAll(rules);
    }

    public List<Rule> rules() { return List.copyOf(rules); }
    public String start() { return start; }

    public Set<String> nonterminals() {
        var set = new LinkedHashSet<String>();
        for (Rule r : rules) set.add(r.lhs);
        return set;
    }

    public Set<Character> terminals() {
        var set = new TreeSet<Character>();
        var nts = nonterminals();
        for (Rule r : rules) for (String s : r.rhs) if (!nts.contains(s) && !isNonterminalName(s)) set.add(s.charAt(0));
        return set;
    }

    static boolean isNonterminalName(String s) {
        return !s.isEmpty() && Character.isUpperCase(s.charAt(0));
    }

    boolean isNt(String s) {
        return isNonterminalName(s) || nonterminals().contains(s);
    }

    // ---------- Text ----------
    public static Grammar parse(String text) {
        var rules = new ArrayList<Rule>();
        String start = null;
        int lineNo = 0;
        for (String raw : text.split("\\R")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int arrow = line.indexOf("->");
            int length = 2;
            if (arrow < 0) {
                arrow = line.indexOf("→");
                length = 1;
            }
            if (arrow < 0) {
                arrow = line.indexOf("::=");
                length = 3;
            }
            if (arrow < 0) throw new IllegalArgumentException("Zeile " + lineNo + ": Regel als »S -> aSb | ε« schreiben");
            String lhs = line.substring(0, arrow).strip();
            if (lhs.isEmpty() || !Character.isUpperCase(lhs.charAt(0)) || lhs.length() > 2
                    || (lhs.length() == 2 && lhs.charAt(1) != '\'')) {
                throw new IllegalArgumentException("Zeile " + lineNo + ": Links muss ein Nichtterminal (Großbuchstabe) stehen");
            }
            if (start == null) start = lhs;
            for (String alternative : line.substring(arrow + length).split("\\|", -1)) {
                rules.add(new Rule(lhs, symbols(alternative, lineNo)));
            }
        }
        if (rules.isEmpty()) throw new IllegalArgumentException("Die Grammatik hat keine Regeln");
        return new Grammar(start, rules);
    }

    private static List<String> symbols(String text, int lineNo) {
        var out = new ArrayList<String>();
        String t = text.strip();
        if (t.equals("ε") || t.equals("eps") || t.isEmpty()) return out;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (c == 'ε') throw new IllegalArgumentException("Zeile " + lineNo + ": ε darf nur allein stehen");
            if (Character.isUpperCase(c)) {
                if (i + 1 < t.length() && t.charAt(i + 1) == '\'') {
                    out.add(c + "'");
                    i++;
                } else {
                    out.add(String.valueOf(c));
                }
            } else {
                out.add(String.valueOf(c));
            }
        }
        return out;
    }

    public String toText() {
        var groups = new LinkedHashMap<String, List<String>>();
        for (Rule r : rules) groups.computeIfAbsent(r.lhs, k -> new ArrayList<>()).add(r.rhs.isEmpty() ? "ε" : String.join("", r.rhs));
        var sb = new StringBuilder();
        for (var e : groups.entrySet()) sb.append(e.getKey()).append(" -> ").append(String.join(" | ", e.getValue())).append('\n');
        return sb.toString();
    }

    // ---------- Top-Down-Ableitung mit Bäumen ----------
    /** Bis zu {@code limit} verschiedene Ableitungsbäume für das Wort (limit 2 genügt für den Mehrdeutigkeitstest). */
    public List<Tree> parses(String word, int limit) {
        var ctx = new ParseContext(word, limit);
        List<Tree> result = ctx.derive(start, 0, word.length());
        return result.size() > limit ? result.subList(0, limit) : result;
    }

    public boolean accepts(String word) {
        return !parses(word, 1).isEmpty();
    }

    private final class ParseContext {
        final String word;
        final int limit;
        int budget = 400_000;
        final Set<String> active = new HashSet<>();

        ParseContext(String word, int limit) {
            this.word = word;
            this.limit = limit;
        }

        List<Tree> derive(String symbol, int i, int j) {
            if (!isNt(symbol)) {
                if (j == i + 1 && word.charAt(i) == symbol.charAt(0)) return List.of(new Tree(symbol, false, List.of(), null));
                return List.of();
            }
            if (--budget < 0) return List.of();
            String key = symbol + "|" + i + "|" + j;
            if (!active.add(key)) return List.of();
            var out = new ArrayList<Tree>();
            var seen = new HashSet<String>();
            for (Rule rule : rules) {
                if (!rule.lhs.equals(symbol)) continue;
                if (rule.rhs.isEmpty()) {
                    if (i == j) add(out, seen, new Tree(symbol, true, List.of(new Tree("ε", false, List.of(), null)), rule));
                    continue;
                }
                for (List<Tree> kids : sequence(rule.rhs, 0, i, j)) {
                    add(out, seen, new Tree(symbol, true, kids, rule));
                    if (out.size() >= limit) break;
                }
                if (out.size() >= limit) break;
            }
            active.remove(key);
            return out;
        }

        void add(List<Tree> out, Set<String> seen, Tree tree) {
            if (seen.add(tree.signature())) out.add(tree);
        }

        List<List<Tree>> sequence(List<String> rhs, int k, int i, int j) {
            if (k == rhs.size()) return i == j ? List.of(List.of()) : List.of();
            var out = new ArrayList<List<Tree>>();
            String symbol = rhs.get(k);
            boolean last = k == rhs.size() - 1;
            for (int m = last ? j : i; m <= j; m++) {
                if (!isNt(symbol) && m != i + 1) continue;
                List<Tree> heads = derive(symbol, i, m);
                if (heads.isEmpty()) continue;
                List<List<Tree>> tails = sequence(rhs, k + 1, m, j);
                for (Tree head : heads) {
                    for (List<Tree> tail : tails) {
                        var kids = new ArrayList<Tree>();
                        kids.add(head);
                        kids.addAll(tail);
                        out.add(kids);
                        if (out.size() >= limit * 4) return out;
                    }
                }
                if (budget < 0) return out;
            }
            return out;
        }
    }

    /** Linksableitung (links = true) oder Rechtsableitung aus einem Baum, Satzform für Satzform. */
    public static List<DerivationStep> derivation(Tree tree, boolean leftmost) {
        var steps = new ArrayList<DerivationStep>();
        var form = new ArrayList<Tree>();
        form.add(tree);
        steps.add(new DerivationStep(formText(form), null, null));
        while (true) {
            int index = -1;
            if (leftmost) {
                for (int i = 0; i < form.size(); i++) if (form.get(i).nonterminal) { index = i; break; }
            } else {
                for (int i = form.size() - 1; i >= 0; i--) if (form.get(i).nonterminal) { index = i; break; }
            }
            if (index < 0) break;
            Tree node = form.remove(index);
            var kids = new ArrayList<Tree>();
            for (Tree k : node.kids) if (!(k.symbol.equals("ε") && !k.nonterminal)) kids.add(k);
            form.addAll(index, kids);
            steps.add(new DerivationStep(formText(form), node.rule, node));
        }
        return steps;
    }

    private static String formText(List<Tree> form) {
        if (form.isEmpty()) return "ε";
        var sb = new StringBuilder();
        for (Tree t : form) sb.append(t.symbol);
        return sb.toString();
    }

    // ---------- Chomsky-Normalform und CYK ----------
    public boolean nullable(String symbol, Set<String> nullables) {
        return nullables.contains(symbol);
    }

    private Set<String> nullableSet() {
        var set = new HashSet<String>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Rule r : rules) {
                if (!set.contains(r.lhs) && set.containsAll(r.rhs)) {
                    set.add(r.lhs);
                    changed = true;
                }
            }
        }
        return set;
    }

    /** Chomsky-Normalform (ε nur über die neue Startregel). */
    public Grammar toCnf() {
        var nullables = nullableSet();
        String newStart = start + "0";
        var work = new ArrayList<Rule>();
        work.add(new Rule(newStart, List.of(start)));
        work.addAll(rules);
        // ε-Regeln entfernen
        var noEps = new LinkedHashSet<Rule>();
        for (Rule r : work) {
            var variants = new ArrayList<List<String>>();
            variants.add(new ArrayList<>());
            for (String s : r.rhs) {
                var next = new ArrayList<List<String>>();
                for (var v : variants) {
                    var with = new ArrayList<>(v);
                    with.add(s);
                    next.add(with);
                    if (nullables.contains(s)) next.add(new ArrayList<>(v));
                }
                variants = next;
            }
            for (var v : variants) if (!v.isEmpty()) noEps.add(new Rule(r.lhs, v));
        }
        // Einheitsregeln entfernen
        var nts = new LinkedHashSet<String>();
        for (Rule r : noEps) nts.add(r.lhs);
        var result = new LinkedHashSet<Rule>();
        for (String a : nts) {
            var reach = new LinkedHashSet<String>();
            reach.add(a);
            boolean changed = true;
            while (changed) {
                changed = false;
                for (Rule r : noEps) {
                    if (reach.contains(r.lhs) && r.rhs.size() == 1 && isNt(r.rhs.get(0)) && reach.add(r.rhs.get(0))) changed = true;
                }
            }
            for (Rule r : noEps) {
                boolean unit = r.rhs.size() == 1 && isNt(r.rhs.get(0));
                if (reach.contains(r.lhs) && !unit) result.add(new Rule(a, r.rhs));
            }
        }
        // Terminale in langen Regeln ersetzen und binarisieren
        var finalRules = new LinkedHashSet<Rule>();
        int counter = 0;
        for (Rule r : result) {
            var rhs = new ArrayList<String>();
            for (String s : r.rhs) {
                if (r.rhs.size() >= 2 && !isNt(s)) {
                    String proxy = "T_" + s;
                    finalRules.add(new Rule(proxy, List.of(s)));
                    rhs.add(proxy);
                } else {
                    rhs.add(s);
                }
            }
            String left = r.lhs;
            while (rhs.size() > 2) {
                String fresh = r.lhs + "_" + (++counter);
                finalRules.add(new Rule(left, List.of(rhs.get(0), fresh)));
                rhs = new ArrayList<>(rhs.subList(1, rhs.size()));
                left = fresh;
            }
            finalRules.add(new Rule(left, rhs));
        }
        var all = new ArrayList<>(finalRules);
        if (nullables.contains(start)) all.add(new Rule(newStart, List.of()));
        return new Grammar(newStart, all);
    }

    /** CYK-Tabelle: table.get(länge-1).get(anfang) enthält die Nichtterminale, die das Teilwort erzeugen. */
    public CykResult cyk(String word) {
        if (cnfCache == null) cnfCache = toCnf();
        Grammar cnf = cnfCache;
        var letters = new ArrayList<String>();
        for (char c : word.toCharArray()) letters.add(String.valueOf(c));
        if (word.isEmpty()) {
            boolean ok = cnf.rules.stream().anyMatch(r -> r.lhs.equals(cnf.start) && r.rhs.isEmpty());
            return new CykResult(ok, letters, List.of());
        }
        int n = word.length();
        var table = new ArrayList<List<Set<String>>>();
        for (int len = 1; len <= n; len++) {
            var row = new ArrayList<Set<String>>();
            for (int i = 0; i + len <= n; i++) row.add(new TreeSet<>());
            table.add(row);
        }
        for (int i = 0; i < n; i++) {
            for (Rule r : cnf.rules) {
                if (r.rhs.size() == 1 && r.rhs.get(0).equals(letters.get(i))) table.get(0).get(i).add(r.lhs);
            }
        }
        for (int len = 2; len <= n; len++) {
            for (int i = 0; i + len <= n; i++) {
                for (int split = 1; split < len; split++) {
                    Set<String> left = table.get(split - 1).get(i);
                    Set<String> right = table.get(len - split - 1).get(i + split);
                    for (Rule r : cnf.rules) {
                        if (r.rhs.size() == 2 && left.contains(r.rhs.get(0)) && right.contains(r.rhs.get(1))) {
                            table.get(len - 1).get(i).add(r.lhs);
                        }
                    }
                }
            }
        }
        return new CykResult(table.get(n - 1).get(0).contains(cnf.start), letters, table);
    }

    /** Schnelles Wortproblem über CYK. */
    public boolean cykAccepts(String word) {
        return cyk(word).accepted();
    }

    /**
     * Kürzestes Wort bis maxLen mit mindestens zwei verschiedenen Ableitungsbäumen, sonst null. Grenze: Zyklische
     * Ableitungen (z. B. S -> SS | ε, bei der ε unendlich viele Bäume hat) zählt der Test nicht mit, weil Bäume mit
     * gleichem Zwischenschritt zusammenfallen; solche Grammatiken fallen meist an anderen Wörtern auf.
     */
    public String findAmbiguousWord(int maxLen) {
        var alphabet = new ArrayList<>(terminals());
        var level = new ArrayList<String>();
        level.add("");
        for (int len = 0; len <= maxLen; len++) {
            for (String w : level) if (parses(w, 2).size() >= 2) return w;
            var next = new ArrayList<String>();
            if (len < maxLen) for (String w : level) for (char c : alphabet) next.add(w + c);
            level = next;
        }
        return null;
    }

    public Map<String, List<Rule>> byLhs() {
        var map = new LinkedHashMap<String, List<Rule>>();
        for (Rule r : rules) map.computeIfAbsent(r.lhs, k -> new ArrayList<>()).add(r);
        return map;
    }
}
