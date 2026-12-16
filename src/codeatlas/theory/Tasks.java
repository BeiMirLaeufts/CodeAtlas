package codeatlas.theory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** Aufgabenkarten mit automatischer Rückmeldung (Prüfung gegen Testwörter, Gegenbeispiel bei Fehlern). */
public final class Tasks {
    private Tasks() {}

    public record Feedback(boolean ok, String message) {}

    /** Was die Lernenden abgeben: ein Modelltext oder eine Zahl. */
    public enum Input { AUTOMAT, REGEX, GRAMMATIK, KELLER, TURING, ZAHL }

    public record Task(String id, Modul module, String title, String text, String hint, Input input,
                       Function<String, Feedback> check) {
        public Feedback check(String submission) {
            try {
                return check.apply(submission == null ? "" : submission);
            } catch (IllegalArgumentException e) {
                return new Feedback(false, "Das Modell lässt sich nicht lesen: " + e.getMessage());
            }
        }
    }

    private static final int MAX_LEN = 7;
    /** Grammatiken werden bis zu dieser Länge getestet (CYK mit zwischengespeicherter Normalform). */
    private static final int MAX_LEN_GRAMMAR = 12;

    private static List<Task> tasks;

    public static synchronized List<Task> all() {
        if (tasks == null) tasks = build();
        return tasks;
    }

    public static List<Task> forModule(Modul module) {
        return all().stream().filter(t -> t.module() == module).toList();
    }

    public static Task byId(String id) {
        return all().stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
    }

    static String show(String word) {
        return word.isEmpty() ? "ε (leeres Wort)" : "»" + word + "«";
    }

    /** Alle Wörter bis maxLen, kürzeste zuerst. */
    static List<String> words(String alphabet, int maxLen) {
        var out = new ArrayList<String>();
        var level = new ArrayList<String>();
        level.add("");
        for (int len = 0; len <= maxLen; len++) {
            out.addAll(level);
            var next = new ArrayList<String>();
            if (len < maxLen) for (String w : level) for (char c : alphabet.toCharArray()) next.add(w + c);
            level = next;
        }
        return out;
    }

    /** Prüft eine Sprache: liefert das kürzeste Gegenbeispiel (Wort, erwartet) oder null. */
    static Feedback compare(Predicate<String> actual, Predicate<String> expected, String alphabet, String what) {
        return compare(actual, expected, alphabet, what, MAX_LEN);
    }

    static Feedback compare(Predicate<String> actual, Predicate<String> expected, String alphabet, String what, int maxLen) {
        for (String w : words(alphabet, maxLen)) {
            boolean should = expected.test(w);
            boolean does = actual.test(w);
            if (should != does) {
                return new Feedback(false, "Gegenbeispiel: " + show(w) + " sollte "
                        + (should ? "akzeptiert" : "abgelehnt") + " werden, wird aber "
                        + (does ? "akzeptiert" : "abgelehnt") + ". (" + what + ")");
            }
        }
        return null;
    }

    static final String OK_SUFFIX = " – geprüft an allen Wörtern bis Länge " + MAX_LEN + ".";
    static final String OK_EXACT = " – exakt geprüft: Dein Automat ist äquivalent zur Musterlösung (kein Stichprobentest).";
    static final String OK_GRAMMAR = " – geprüft an allen Wörtern bis Länge " + MAX_LEN_GRAMMAR
            + ". Das ist ein Test, kein Beweis: Bei längeren Wörtern könnte noch ein Unterschied auftreten.";

    /** Exakter Vergleich mit einer Musterlösung über das kürzeste unterscheidende Wort. */
    static Feedback equivalent(Automaton mine, Automaton reference, String what) {
        String w = Automaton.distinguishingWord(mine, reference);
        if (w == null) return null;
        boolean should = reference.accepts(w);
        return new Feedback(false, "Gegenbeispiel: " + show(w) + " sollte " + (should ? "akzeptiert" : "abgelehnt")
                + " werden, wird aber " + (should ? "abgelehnt" : "akzeptiert") + ". (" + what + ")");
    }

    private static Automaton regexRef(String pattern) {
        return Regex.parse(pattern).toNfa();
    }

    private static Task automaton(String id, String title, String text, String hint, String alphabet,
                                  Automaton reference, boolean needDfa, int maxStates) {
        return new Task(id, Modul.AUTOMATEN, title, text, hint, Input.AUTOMAT, submission -> {
            Automaton a = Automaton.fromText(submission);
            String noStart = a.problem(null);
            if (noStart != null) return new Feedback(false, noStart);
            if (needDfa && !a.isDeterministic()) {
                return new Feedback(false, "Gefordert ist ein DEA: ohne ε-Übergänge und mit höchstens einem Übergang je Zustand und Zeichen.");
            }
            if (needDfa && !a.isComplete(alphabetSet(alphabet))) {
                return new Feedback(false, "Der DEA ist nicht vollständig: Es fehlt ein Übergang für eines der Zeichen aus {"
                        + alphabet + "}. Ergänze einen Fehlerzustand.");
            }
            String problem = a.problem(alphabetSet(alphabet));
            if (problem != null) return new Feedback(false, problem);
            Feedback f = equivalent(a, reference, "Gib dieses Wort in die Simulation ein und verfolge den Weg");
            if (f != null) return f;
            if (maxStates > 0) {
                int minimal = a.minimize().states().size();
                if (a.states().size() > maxStates) {
                    return new Feedback(false, "Die Sprache stimmt, aber dein Automat hat " + a.states().size()
                            + " Zustände. Es geht mit " + maxStates + ". Tipp: Zustände mit gleichem Verhalten zusammenlegen (Minimierung; minimal wären " + minimal + ").");
                }
            }
            return new Feedback(true, "Richtig" + OK_EXACT);
        });
    }

    static java.util.Set<Character> alphabetSet(String alphabet) {
        var set = new java.util.TreeSet<Character>();
        for (char c : alphabet.toCharArray()) set.add(c);
        return set;
    }

    private static Task regex(String id, String title, String text, String hint, String alphabet, Automaton reference) {
        return new Task(id, Modul.REGEX, title, text, hint, Input.REGEX, submission -> {
            Automaton nfa = Regex.parse(submission.strip()).toNfa();
            String problem = nfa.problem(alphabetSet(alphabet));
            if (problem != null) return new Feedback(false, problem);
            Feedback f = equivalent(nfa, reference, "Ausdruck: " + submission.strip());
            return f != null ? f : new Feedback(true, "Richtig" + OK_EXACT);
        });
    }

    private static Task grammar(String id, String title, String text, String hint, String alphabet, Predicate<String> language) {
        return new Task(id, Modul.GRAMMATIK, title, text, hint, Input.GRAMMATIK, submission -> {
            Grammar g = Grammar.parse(submission);
            Feedback f = compare(g::cykAccepts, language, alphabet, "CYK-Test", MAX_LEN_GRAMMAR);
            return f != null ? f : new Feedback(true, "Richtig" + OK_GRAMMAR);
        });
    }

    private static Task numeric(String id, Modul module, String title, String text, String hint, long answer, String explanation) {
        return new Task(id, module, title, text, hint, Input.ZAHL, submission -> {
            long value;
            try {
                value = parseWholeNumber(submission);
            } catch (NumberFormatException e) {
                return new Feedback(false, "Bitte eine ganze Zahl eingeben (Tausendertrenner wie 1.048.576 oder 1 048 576 sind erlaubt).");
            }
            return value == answer
                    ? new Feedback(true, "Richtig. " + explanation)
                    : new Feedback(false, "Nicht ganz (" + value + "). Tipp: " + hint);
        });
    }

    /**
     * Liest eine ganze Zahl in deutscher Schreibweise: Punkt, Leerzeichen und Unterstrich gelten nur als Tausendertrenner
     * (Gruppen zu genau drei Ziffern), sonst wird abgelehnt – »2.0« ist also nicht 20.
     */
    static long parseWholeNumber(String text) {
        String t = text.strip().replace('\u00a0', ' ').replace('\u202f', ' ');
        if (t.matches("[+-]?\\d+")) return Long.parseLong(t);
        if (t.matches("[+-]?\\d{1,3}([. _]\\d{3})+") && t.replaceAll("[0-9+-]", "").chars().distinct().count() == 1) {
            return Long.parseLong(t.replaceAll("[. _]", ""));
        }
        throw new NumberFormatException(text);
    }

    private static boolean evenZeros(String w) {
        return w.chars().filter(c -> c == '0').count() % 2 == 0;
    }

    private static boolean balanced(String w) {
        int depth = 0;
        for (char c : w.toCharArray()) {
            depth += c == '(' ? 1 : -1;
            if (depth < 0) return false;
        }
        return depth == 0;
    }

    private static boolean isPalindrome(String w) {
        return new StringBuilder(w).reverse().toString().equals(w);
    }

    private static boolean anBn(String w) {
        int n = w.length() / 2;
        return w.length() % 2 == 0 && w.equals("a".repeat(n) + "b".repeat(n));
    }

    private static Task turingOutput(String id, String title, String text, String hint, String alphabet,
                                     Function<String, String> expected) {
        return new Task(id, Modul.TURING, title, text, hint, Input.TURING, submission -> {
            TuringMachine tm = TuringMachine.fromText(submission);
            for (String w : words(alphabet, alphabet.length() == 1 ? 12 : 6)) {
                var run = tm.run(w, 2000);
                String want = expected.apply(w);
                if (!run.accepted()) {
                    return new Feedback(false, "Gegenbeispiel: Bei Eingabe " + show(w) + " hält die Maschine nicht im Endzustand ("
                            + (run.status() == TuringMachine.Status.SCHRITTLIMIT ? "mehr als 2000 Schritte" : "kein Übergang für Zustand "
                            + run.last().state() + " und Zeichen »" + run.last().tape().charAt(run.last().head()) + "«") + ").");
                }
                if (!run.output().equals(want)) {
                    return new Feedback(false, "Gegenbeispiel: Eingabe " + show(w) + " – erwartet wurde auf dem Band »" + want
                            + "«, die Maschine hinterlässt »" + run.output() + "«.");
                }
            }
            return new Feedback(true, "Richtig – geprüft an allen Eingaben bis Länge " + (alphabet.length() == 1 ? 12 : 6) + " über {" + alphabet
                    + "} (ein Test, kein Beweis).");
        });
    }

    static final String OK_KELLER = " Das ist ein Test, kein Beweis: Bei längeren Wörtern könnte noch ein Unterschied auftreten.";

    /** Kellerautomaten-Aufgabe: Vergleich an allen Wörtern bis maxLen (ehrlich als Test, nicht als Beweis). */
    private static Task pushdown(String id, String title, String text, String hint, String alphabet, int maxLen,
                                 Predicate<String> expected) {
        return new Task(id, Modul.KELLER, title, text, hint, Input.KELLER, submission -> {
            PushdownAutomaton a = PushdownAutomaton.fromText(submission);
            String problem = a.problem(alphabetSet(alphabet));
            if (problem != null) return new Feedback(false, problem);
            for (String w : words(alphabet, maxLen)) {
                var verdict = a.verdict(w);
                if (verdict == PushdownAutomaton.Verdict.UNSICHER) {
                    return new Feedback(false, "Bei " + show(w) + " brach die Simulation ab: Der Keller wächst durch ε-Übergänge "
                            + "immer weiter (oder es gibt zu viele Konfigurationen). Prüfe deine ε-Übergänge.");
                }
                boolean does = verdict == PushdownAutomaton.Verdict.AKZEPTIERT;
                boolean should = expected.test(w);
                if (does != should) {
                    return new Feedback(false, "Gegenbeispiel: " + show(w) + " sollte " + (should ? "akzeptiert" : "abgelehnt")
                            + " werden, wird aber " + (does ? "akzeptiert" : "abgelehnt")
                            + ". (Gib es in die Simulation ein und verfolge die Konfigurationen.)");
                }
            }
            return new Feedback(true, "Richtig – geprüft an allen Wörtern bis Länge " + maxLen + "." + OK_KELLER);
        });
    }

    /** Korrekt geschachtelte Klammern aus () und []. */
    static boolean nested(String w) {
        var stack = new StringBuilder();
        for (char c : w.toCharArray()) {
            if (c == '(' || c == '[') stack.append(c);
            else {
                if (stack.isEmpty()) return false;
                char open = stack.charAt(stack.length() - 1);
                if ((c == ')') != (open == '(')) return false;
                stack.setLength(stack.length() - 1);
            }
        }
        return stack.isEmpty();
    }

    private static List<Task> build() {
        var t = new ArrayList<Task>();
        t.add(automaton("auto-gerade0", "Gerade viele Nullen",
                "Baue einen Automaten über {0,1}, der genau die Wörter mit gerade vielen 0 akzeptiert (0 Nullen zählen als gerade).",
                "Zwei Zustände genügen: »gerade bisher« und »ungerade bisher«. Eine 1 ändert nichts.",
                "01", regexRef("1*(01*01*)*"), false, 0));
        t.add(automaton("auto-endet-ab", "Endet auf ab",
                "Baue einen Automaten (auch ein NEA ist erlaubt) über {a,b}, der genau die Wörter akzeptiert, die auf »ab« enden.",
                "Im NEA darfst du »raten«, wann das Ende beginnt: Schleife in q0, dann a und b zum Endzustand.",
                "ab", regexRef("(a|b)*ab"), false, 0));
        t.add(automaton("auto-enthaelt11", "Enthält 11 (vollständiger DEA)",
                "Baue einen vollständigen DEA über {0,1} für alle Wörter, die das Teilwort »11« enthalten.",
                "Drei Zustände: noch keine 1 / eben eine 1 gelesen / »11« gefunden (Endzustand mit Schleifen für 0 und 1).",
                "01", regexRef("(0|1)*11(0|1)*"), true, 0));
        t.add(automaton("auto-mod3", "Durch 3 teilbar",
                "Binärzahlen werden von links nach rechts gelesen. Baue einen DEA mit höchstens 3 Zuständen für alle Wörter über {0,1}, deren Wert durch 3 teilbar ist (ε zählt als 0).",
                "Merke dir den Rest r. Lies Bit b: neuer Rest = (2·r + b) mod 3. Zustände = Reste 0, 1, 2.",
                "01", Automaton.fromText("""
                        Zustände: r0, r1, r2
                        Start: r0
                        Akzeptierend: r0
                        r0 -0-> r0
                        r0 -1-> r1
                        r1 -0-> r2
                        r1 -1-> r0
                        r2 -0-> r1
                        r2 -1-> r2
                        """), true, 3));

        t.add(regex("regex-a-bis-b", "Beginnt mit a, endet mit b",
                "Schreibe einen regulären Ausdruck über {a,b} für alle Wörter, die mit a beginnen und mit b enden (mindestens Länge 2).",
                "Anfang a, beliebige Mitte, Ende b: a(a|b)*b",
                "ab", regexRef("a(a|b)*b")));
        t.add(regex("regex-ohne11", "Kein 11",
                "Schreibe einen regulären Ausdruck über {0,1} für alle Wörter, die nicht das Teilwort »11« enthalten.",
                "Jede 1 muss von einer 0 gefolgt werden, außer am Ende: (0|10)*1? ",
                "01", regexRef("(0|10)*1?")));
        t.add(regex("regex-zwei-a", "Mindestens zwei a",
                "Schreibe einen regulären Ausdruck über {a,b} für alle Wörter mit mindestens zwei a.",
                "b* a b* a (a|b)*",
                "ab", regexRef("b*ab*a(a|b)*")));

        t.add(grammar("gram-anbn", "aⁿbⁿ",
                "Gib eine Grammatik an, die genau die Wörter aⁿbⁿ (n ≥ 0) über {a,b} erzeugt: ε, ab, aabb, aaabbb, …",
                "S -> aSb | ε : jede Anwendung setzt außen ein a und ein b.",
                "ab", Tasks::anBn));
        t.add(grammar("gram-palindrom", "Palindrome",
                "Gib eine Grammatik an, die genau die Palindrome über {a,b} erzeugt (inklusive ε, a, b).",
                "Außen gleiche Zeichen anlegen (aSa | bSb), innen ε oder ein einzelnes Zeichen.",
                "ab", Tasks::isPalindrome));
        t.add(grammar("gram-klammern", "Korrekte Klammerung",
                "Gib eine Grammatik für alle korrekt geklammerten Wörter über { ( , ) } an (ε ist korrekt).",
                "S -> (S)S | ε : erst ein Klammerpaar, dahinter beliebig viel mehr.",
                "()", Tasks::balanced));
        t.add(grammar("gram-gleichviel", "Gleich viele a und b",
                "Gib eine Grammatik für alle Wörter über {a,b} an, die gleich viele a wie b enthalten (Reihenfolge beliebig).",
                "S -> aSbS | bSaS | ε",
                "ab", w -> w.chars().filter(c -> c == 'a').count() == w.chars().filter(c -> c == 'b').count()));

        t.add(turingOutput("tm-a-zu-b", "Ersetze a durch b",
                "Baue eine Turingmaschine, die auf dem Band alle a durch b ersetzt (Eingabe über {a,b}) und im Endzustand hält.",
                "Kopf nach rechts laufen lassen: bei a schreibe b, bei b lasse es; beim Blank in den Endzustand.",
                "ab", w -> w.replace('a', 'b')));
        t.add(turingOutput("tm-nachfolger", "Unärer Nachfolger",
                "Das Band enthält n Einsen (n ≥ 0). Die Maschine soll eine weitere 1 anhängen und im Endzustand halten.",
                "Nach rechts bis zum Blank laufen, dort 1 schreiben, Endzustand.",
                "1", w -> w + "1"));
        t.add(new Task("tm-gerade-a", Modul.TURING, "Gerade viele a",
                "Baue eine Turingmaschine, die bei Eingaben über {a,b} genau dann im Endzustand hält, wenn die Anzahl der a gerade ist. Bei ungerader Anzahl soll sie ohne passenden Übergang stehenbleiben.",
                "Lies von links nach rechts und merke dir die Parität im Zustand (wie im Automaten).",
                Input.TURING, submission -> {
            TuringMachine tm = TuringMachine.fromText(submission);
            for (String w : words("ab", 8)) {
                var run = tm.run(w, 2000);
                boolean even = w.chars().filter(c -> c == 'a').count() % 2 == 0;
                if (run.status() == TuringMachine.Status.SCHRITTLIMIT) {
                    return new Feedback(false, "Gegenbeispiel: Bei Eingabe " + show(w) + " läuft die Maschine endlos (Schrittlimit).");
                }
                if (run.accepted() != even) {
                    return new Feedback(false, "Gegenbeispiel: Eingabe " + show(w) + " hat " + (even ? "gerade" : "ungerade")
                            + " viele a und sollte " + (even ? "im Endzustand halten" : "nicht im Endzustand halten")
                            + ", " + (run.accepted() ? "hält aber im Endzustand." : "hält aber nicht im Endzustand."));
                }
            }
            return new Feedback(true, "Richtig – geprüft an allen Eingaben bis Länge 8 (ein Test, kein Beweis).");
        }));

        t.add(pushdown("kel-anb2n", "aⁿb²ⁿ",
                "Baue einen Kellerautomaten für alle Wörter aⁿb²ⁿ mit n ≥ 0 (auf n a folgen doppelt so viele b), z. B. ε, abb, aabbbb.",
                "Lege für jedes a zwei Symbole in den Keller (a, A / AAA) und nimm für jedes b eines heraus.",
                "ab", 9, w -> {
                    int n = w.indexOf('b') < 0 ? w.length() : w.indexOf('b');
                    return w.equals("a".repeat(n) + "b".repeat(w.length() - n)) && w.length() - n == 2 * n;
                }));
        t.add(pushdown("kel-gleich", "Gleich viele a und b",
                "Baue einen Kellerautomaten für alle Wörter über {a,b}, die gleich viele a wie b enthalten (in beliebiger Reihenfolge), z. B. ε, ab, ba, abba.",
                "Der Keller speichert den Überschuss: liegt oben A und kommt ein b, wird ein A entfernt; sonst wird gestapelt.",
                "ab", 8, w -> w.chars().filter(c -> c == 'a').count() * 2 == w.length()));
        t.add(pushdown("kel-ambn", "Erst a, dann höchstens so viele b",
                "Baue einen Kellerautomaten für alle Wörter aus erst m-mal a und dann n-mal b mit m ≥ n ≥ 0, z. B. ε, a, aab, aabb – aber nicht abb oder ba.",
                "Wie bei aⁿbⁿ – aber am Ende dürfen noch A im Keller liegen. Ein ε-Übergang in den Endzustand hilft.",
                "ab", 9, w -> {
                    int m = w.indexOf('b') < 0 ? w.length() : w.indexOf('b');
                    return w.substring(m).chars().allMatch(c -> c == 'b') && m >= w.length() - m;
                }));
        t.add(pushdown("kel-zwei-klammern", "Zwei Klammersorten",
                "Baue einen Kellerautomaten für korrekt geschachtelte Klammerausdrücke aus ( ) und [ ], z. B. ε, ([]), []().",
                "Jede öffnende Klammer kommt als eigenes Symbol in den Keller. Eine schließende passt nur, wenn oben das passende Symbol liegt.",
                "()[]", 6, Tasks::nested));

        t.add(numeric("komp-linear", Modul.KOMPLEXITAET, "Lineare Suche",
                "Wie viele Vergleiche braucht die lineare Suche im schlechtesten Fall (Element fehlt) bei n = 1000? Miss es im Experiment.",
                "Sie schaut jedes Element genau einmal an.", Complexity.count(Complexity.Algo.LINEAR, 1000),
                "Das sind genau n Vergleiche: O(n)."));
        t.add(numeric("komp-bubble", Modul.KOMPLEXITAET, "Bubblesort zählen",
                "Wie viele Vergleiche führt Bubblesort bei n = 10 Elementen aus? (Der Zähler im Experiment zeigt es.)",
                "n·(n−1)/2", Complexity.count(Complexity.Algo.BUBBLE, 10),
                "n(n−1)/2 = 45 Vergleiche, das wächst quadratisch: O(n²)."));
        t.add(numeric("komp-teilmengen", Modul.KOMPLEXITAET, "Exponentielles Wachstum",
                "Wie viele Teilmengen hat eine Menge mit 20 Elementen? Das ist die Zahl der Schleifendurchläufe beim Aufzählen aller Teilmengen.",
                "Jedes Element ist drin oder nicht drin: 2 hoch 20.", 1L << 20,
                "2²⁰ = 1 048 576; bei 40 Elementen wären es über eine Billion."));
        t.add(numeric("komp-binaer", Modul.KOMPLEXITAET, "Binäre Suche",
                "Wie viele Vergleiche braucht die binäre Suche (Element fehlt, größer als alle) bei n = 1 000 000 Elementen?",
                "Jeder Schritt halbt die Suche: wie oft kann man 1 000 000 halbieren?",
                Complexity.count(Complexity.Algo.BINARY, 1_000_000),
                "log₂(1 000 000) ≈ 20: O(log n) – eine Million Elemente, nur 20 Schritte."));
        return List.copyOf(t);
    }
}
