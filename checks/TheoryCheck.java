import codeatlas.theory.Automaton;
import codeatlas.theory.Complexity;
import codeatlas.theory.Glossary;
import codeatlas.theory.Grammar;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.PushdownAutomaton;
import codeatlas.theory.Regex;
import codeatlas.theory.Tasks;
import codeatlas.theory.TheoryExamples;
import codeatlas.theory.TuringMachine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Abnahmetests der Logik im Paket codeatlas.theory (ohne Oberfläche). */
public class TheoryCheck {
    private static int checks;

    public static void main(String[] args) throws Exception {
        automata();
        regex();
        grammar();
        pushdown();
        turing();
        complexity();
        tasks();
        examplesAndPersistence();
        System.out.println("OK — Theorie-Logik: " + checks + " Prüfungen (Automaten, NEA→DEA, Minimierung, Regex/Thompson, CYK, Ableitungen, Kellerautomaten, Turingmaschinen, Zähler, Aufgaben, Fortschritt).");
    }

    private static Automaton example(Modul module, int index) {
        return Automaton.fromText(TheoryExamples.forModule(module).get(index).text());
    }

    private static List<String> words(String alphabet, int max) {
        var all = new ArrayList<String>();
        var level = List.of("");
        for (int len = 0; len <= max; len++) {
            all.addAll(level);
            var next = new ArrayList<String>();
            for (String w : level) for (char c : alphabet.toCharArray()) next.add(w + c);
            level = next;
        }
        return all;
    }

    private static void automata() {
        Automaton even = example(Modul.AUTOMATEN, 0);
        check(even.isDeterministic() && even.accepts("") && even.accepts("1001") && !even.accepts("10"), "DEA gerade Nullen");
        var trace = even.trace("10100");
        check(trace.size() == 6 && trace.get(1).active().equals(java.util.Set.of("gerade"))
                && trace.get(2).active().equals(java.util.Set.of("ungerade")), "Zustandsfolge der Simulation");

        Automaton nfa = example(Modul.AUTOMATEN, 1);
        check(!nfa.isDeterministic(), "NEA erkannt");
        check(nfa.accepts("aab") && nfa.accepts("bab") && !nfa.accepts("ba") && !nfa.accepts(""), "NEA endet auf ab");
        var nfaTrace = nfa.trace("ba");
        check(nfaTrace.get(2).active().equals(java.util.Set.of("q0", "q1")), "NEA-Zustandsmenge nach »ba«");

        Automaton eps = example(Modul.AUTOMATEN, 2);
        check(eps.trace("").get(0).active().equals(java.util.Set.of("p", "q")), "ε-Hülle am Anfang");
        check(eps.accepts("aabb") && !eps.accepts("aba"), "ε-NEA a*b*");

        for (int i = 0; i < TheoryExamples.forModule(Modul.AUTOMATEN).size(); i++) {
            Automaton a = example(Modul.AUTOMATEN, i);
            var result = a.toDfa();
            check(result.dfa().isDeterministic() && result.dfa().isComplete(a.alphabet()), "Potenzmengen-DEA ist vollständig deterministisch (" + i + ")");
            check(Automaton.distinguishingWord(a, result.dfa()) == null, "NEA→DEA nicht äquivalent (" + i + ")");
            for (String w : words("01ab", 6)) {
                check(a.accepts(w) == result.dfa().accepts(w), "Wort " + w + " unterscheidet NEA und DEA (" + i + ")");
            }
            Automaton min = a.minimize();
            check(min.isDeterministic() && Automaton.distinguishingWord(a, min) == null, "Minimierung verändert Sprache (" + i + ")");
            check(min.states().size() <= result.dfa().states().size() + 1, "Minimierung wird nicht größer (" + i + ")");
        }
        check(nfa.toDfa().steps().size() == 2 * nfa.toDfa().dfa().states().size(), "Ein Schritt je (DEA-Zustand, Zeichen)");
        check(nfa.toDfa().dfa().states().size() == 3, "Endet-auf-ab: drei erreichbare Teilmengen");
        Automaton bloated = example(Modul.AUTOMATEN, 4);
        check(bloated.states().size() == 4 && bloated.minimize().states().size() == 2, "Minimierung 4 → 2 Zustände");
        Automaton roundTrip = Automaton.fromText(bloated.toText());
        check(roundTrip.transitions().equals(bloated.transitions()) && roundTrip.accepting().equals(bloated.accepting())
                && roundTrip.start().equals(bloated.start()), "Text-Export/Import verlustfrei");
        check(Automaton.distinguishingWord(even, example(Modul.AUTOMATEN, 3)) != null, "Verschiedene Sprachen werden unterschieden");
        expectError(() -> Automaton.fromText("q0 =a=> q1"), "Fehlerhafte Zeile");
    }

    private static void regex() {
        String[] patterns = {"(a|b)*abb", "a*b*", "(0|10)*1?", "(ab)+|c?", "a(b|c)*d?", "(a|ε)b"};
        for (String p : patterns) {
            Automaton nfa = Regex.parse(p).toNfa();
            Pattern java = Pattern.compile(p.replace("ε", ""));
            for (String w : words("abcd01", 5)) {
                check(nfa.accepts(w) == java.matcher(w).matches(), "Regex " + p + " Wort »" + w + "«");
            }
        }
        Automaton single = Regex.parse("a").toNfa();
        check(single.states().size() == 2 && single.accepting().size() == 1, "Thompson für »a« hat 2 Zustände");
        check(Regex.parse("a|b").toNfa().hasEpsilon(), "Thompson nutzt ε-Übergänge");
        expectError(() -> Regex.parse("(ab"), "Klammer fehlt");
        expectError(() -> Regex.parse("*a"), "Stern ohne Operand");
        check(Regex.parse("").matches("") && !Regex.parse("").matches("a"), "Leerer Ausdruck = ε");
    }

    private static void grammar() {
        Grammar anbn = Grammar.parse("S -> aSb | ε");
        for (String w : words("ab", 8)) {
            boolean expected = w.length() % 2 == 0 && w.equals("a".repeat(w.length() / 2) + "b".repeat(w.length() / 2));
            check(anbn.cykAccepts(w) == expected, "CYK aⁿbⁿ " + w);
            check(anbn.accepts(w) == expected, "Top-Down aⁿbⁿ " + w);
        }
        var cyk = anbn.cyk("aabb");
        check(cyk.accepted() && cyk.table().size() == 4 && cyk.table().get(0).size() == 4, "CYK-Tabelle hat Dreiecksform");
        var derivation = Grammar.derivation(anbn.parses("aabb", 1).get(0), true);
        check(derivation.size() == 4 && derivation.get(0).form().equals("S") && derivation.get(1).form().equals("aSb")
                && derivation.get(2).form().equals("aaSbb") && derivation.get(3).form().equals("aabb"), "Linksableitung aabb");

        Grammar expr = Grammar.parse("E -> E+E | E*E | a");
        var trees = expr.parses("a+a*a", 5);
        check(trees.size() == 2, "Mehrdeutigkeit: zwei Bäume für a+a*a, gefunden " + trees.size());
        check(!trees.get(0).signature().equals(trees.get(1).signature()), "Bäume unterscheiden sich");
        check(expr.findAmbiguousWord(5).equals("a+a+a") || expr.findAmbiguousWord(5).length() == 5, "Kürzestes mehrdeutiges Wort");
        Grammar unambiguous = Grammar.parse("E -> E+T | T\nT -> T*F | F\nF -> (E) | a");
        check(unambiguous.findAmbiguousWord(5) == null, "Eindeutige Grammatik ohne Mehrdeutigkeit bis Länge 5");
        check(unambiguous.accepts("a+a*(a+a)") && unambiguous.cykAccepts("a+a*(a+a)") && !unambiguous.cykAccepts("a+*a"), "Rechenausdrücke");
        check(unambiguous.parses("a+a*a", 3).size() == 1, "Genau ein Baum für a+a*a");

        var left = Grammar.derivation(expr.parses("a+a", 1).get(0), true);
        var right = Grammar.derivation(expr.parses("a+a", 1).get(0), false);
        check(left.get(left.size() - 1).form().equals("a+a") && right.get(right.size() - 1).form().equals("a+a"), "Links- und Rechtsableitung enden im Wort");
        check(left.get(2).form().equals("a+E") || left.get(2).form().equals("a+a") || left.size() >= 4, "Ableitungsschritte vorhanden");
        check(right.get(1).form().equals("E+E") && right.get(2).form().equals("E+a"), "Rechtsableitung ersetzt rechts zuerst");

        Grammar parens = Grammar.parse("S -> SS | (S) | ε");
        check(parens.accepts("(())()") && parens.cykAccepts("(())()") && !parens.cykAccepts("(()") && parens.cykAccepts(""), "Klammergrammatik inkl. ε und Linksrekursion");
        check(parens.findAmbiguousWord(6) != null, "Klammergrammatik ist mehrdeutig");
        for (String w : words("()", 8)) check(parens.cykAccepts(w) == parens.accepts(w), "CYK = Top-Down für " + w);
        check(Grammar.parse(anbn.toText()).rules().equals(anbn.rules()), "Grammatik-Text Round-Trip");
        expectError(() -> Grammar.parse("a -> b"), "Kleinbuchstabe links");
    }

    private static void turing() {
        var counter = TuringMachine.fromText(TheoryExamples.forModule(Modul.TURING).get(0).text());
        check(counter.run("1011", 100).output().equals("1100"), "Binärzähler 1011 → 1100");
        check(counter.run("111", 100).output().equals("1000"), "Binärzähler 111 → 1000");
        check(counter.run("0", 100).output().equals("1") && counter.run("", 100).output().equals("1"), "Binärzähler 0 und leeres Band");
        var run = counter.run("1011", 100);
        check(run.accepted() && run.configs().size() == 9 && run.configs().get(0).head() == 0, "Lauf mit Zeitleiste: Konfigurationen " + run.configs().size());
        check(run.configs().get(5).applied() != null && run.configs().get(0).applied() == null, "Angewandte Regel je Schritt");

        var palin = TuringMachine.fromText(TheoryExamples.forModule(Modul.TURING).get(1).text());
        for (String w : words("ab", 7)) {
            boolean expected = new StringBuilder(w).reverse().toString().equals(w);
            check(palin.run(w, 5000).accepted() == expected, "Palindrom-TM für »" + w + "«");
        }
        var add = TuringMachine.fromText(TheoryExamples.forModule(Modul.TURING).get(2).text());
        check(add.run("111+11", 100).output().equals("11111") && add.run("+", 100).output().isEmpty(), "Unäre Addition");
        check(add.run("1+1", 100).output().equals("11"), "1+1=2");

        var loop = TuringMachine.fromText("Start: q\nEnde: e\nq _ -> q _ R");
        check(loop.run("", 50).status() == TuringMachine.Status.SCHRITTLIMIT, "Endlosschleife wird abgebrochen");
        var stuck = TuringMachine.fromText("Start: q\nEnde: e\nq a -> q a R").run("ab", 50);
        check(stuck.status() == TuringMachine.Status.KEIN_UEBERGANG && !stuck.accepted(), "Fehlender Übergang = nicht akzeptiert");
        var rebuilt = TuringMachine.fromText(counter.toText());
        check(rebuilt.rules().equals(counter.rules()) && rebuilt.ends().equals(counter.ends()), "Text-Export/Import TM");
        expectError(() -> TuringMachine.fromText("Start: q\nq a -> q a X"), "Ungültige Richtung");
        expectError(() -> TuringMachine.fromText("Start: q\nq a -> q a R\nq a -> q b L"), "Nichtdeterminismus verboten");
    }

    private static void complexity() {
        check(Complexity.count(Complexity.Algo.LINEAR, 1000) == 1000, "Lineare Suche n Vergleiche");
        check(Complexity.count(Complexity.Algo.BUBBLE, 10) == 45, "Bubblesort 45 Vergleiche bei n=10");
        check(Complexity.count(Complexity.Algo.SUBSETS, 20) == 1_048_576, "2^20 Teilmengen");
        check(Complexity.count(Complexity.Algo.BINARY, 1_000_000) == 20, "Binäre Suche 20 Schritte bei 10^6");
        long merge = Complexity.count(Complexity.Algo.MERGE, 1024);
        check(merge > 1024 * 4 && merge <= 1024 * 10, "Mergesort ~ n log n: " + merge);
        check(Complexity.count(Complexity.Algo.FIB, 20) == 21891, "Fibonacci-Aufrufe fib(20)");
        check(Complexity.count(Complexity.Algo.TRIPLE, 10) == 1000, "n³");
        double quad = Complexity.doublingFactor(Complexity.Algo.BUBBLE, 200);
        check(quad > 3.9 && quad < 4.1, "Verdopplungsfaktor Bubblesort ≈ 4: " + quad);
        check(Complexity.doublingFactor(Complexity.Algo.LINEAR, 100) == 2.0, "Verdopplungsfaktor linear = 2");
        check(Complexity.doublingFactor(Complexity.Algo.SUBSETS, 10) > 500, "Exponentiell: Verdopplung explodiert");
        check(Complexity.collatzSteps(27, 1000) == 111 && Complexity.collatzSteps(27, 50) == -1, "Collatz");
        check(Complexity.humanTime(Math.pow(2, 100)).contains("Universums"), "2^100 Schritte dauern länger als das Universum");
        check(Complexity.series(Complexity.Algo.LINEAR, 10, 5).size() == 5, "Messreihe");
    }

    private static void tasks() {
        // richtige Lösungen
        String evenZeros = TheoryExamples.forModule(Modul.AUTOMATEN).get(0).text();
        check(Tasks.byId("auto-gerade0").check(evenZeros).ok(), "Lösung gerade 0 wird akzeptiert");
        check(Tasks.byId("auto-endet-ab").check(TheoryExamples.forModule(Modul.AUTOMATEN).get(1).text()).ok(), "Lösung NEA endet auf ab");
        check(Tasks.byId("auto-enthaelt11").check(TheoryExamples.forModule(Modul.AUTOMATEN).get(3).text()).ok(), "Lösung enthält 11");

        // Gegenbeispiel bei falscher Lösung: Nur Wörter mit genau einer 0 …
        String wrong = """
                Start: a
                Akzeptierend: a
                a -0-> b
                a -1-> a
                b -0-> b
                b -1-> b
                """;
        var feedback = Tasks.byId("auto-gerade0").check(wrong);
        check(!feedback.ok() && feedback.message().contains("Gegenbeispiel: »00«"), "Gegenbeispiel »00«: " + feedback.message());
        var wrong2 = Tasks.byId("auto-gerade0").check("Start: a\nAkzeptierend:\na -0-> a");
        check(!wrong2.ok() && wrong2.message().contains("ε (leeres Wort)"), "Kürzestes Gegenbeispiel ist ε: " + wrong2.message());
        var notDfa = Tasks.byId("auto-enthaelt11").check(TheoryExamples.forModule(Modul.AUTOMATEN).get(1).text());
        check(!notDfa.ok() && notDfa.message().contains("DEA"), "DEA verlangt: " + notDfa.message());
        var incomplete = Tasks.byId("auto-enthaelt11").check("Start: s\nAkzeptierend: f\ns -1-> f\nf -0-> f\nf -1-> f");
        check(!incomplete.ok() && incomplete.message().contains("nicht vollständig"), "Vollständigkeit verlangt");
        check(!Tasks.byId("auto-gerade0").check("das ist kein Automat").ok(), "Unlesbares Modell wird gemeldet");

        // Mod 3: 3 Zustände richtig, 4 Zustände zu groß
        String mod3 = """
                Start: r0
                Akzeptierend: r0
                r0 -0-> r0
                r0 -1-> r1
                r1 -0-> r2
                r1 -1-> r0
                r2 -0-> r1
                r2 -1-> r2
                """;
        check(Tasks.byId("auto-mod3").check(mod3).ok(), "Mod-3-DEA");
        check(!Tasks.byId("auto-mod3").check(mod3.replace("r2 -1-> r2", "r2 -1-> r0")).ok(), "Falscher Mod-3-DEA");

        check(Tasks.byId("regex-a-bis-b").check("a(a|b)*b").ok(), "Regex-Aufgabe richtig");
        var badRegex = Tasks.byId("regex-a-bis-b").check("a(a|b)*");
        check(!badRegex.ok() && badRegex.message().contains("Gegenbeispiel: »a« sollte abgelehnt"), "Regex-Gegenbeispiel: " + badRegex.message());
        check(Tasks.byId("regex-ohne11").check("(0|10)*1?").ok(), "Regex ohne 11");
        check(Tasks.byId("regex-zwei-a").check("b*ab*a(a|b)*").ok(), "Regex zwei a");
        check(!Tasks.byId("regex-zwei-a").check("(a|b)*a(a|b)*").ok(), "Regex falsch");

        check(Tasks.byId("gram-anbn").check("S -> aSb | ε").ok(), "Grammatik aⁿbⁿ");
        var badGrammar = Tasks.byId("gram-anbn").check("S -> aSb | ab");
        check(!badGrammar.ok() && badGrammar.message().contains("ε (leeres Wort)"), "Gegenbeispiel ε: " + badGrammar.message());
        check(Tasks.byId("gram-palindrom").check("S -> aSa | bSb | a | b | ε").ok(), "Palindrom-Grammatik");
        check(Tasks.byId("gram-klammern").check("S -> (S)S | ε").ok(), "Klammergrammatik");
        check(Tasks.byId("gram-gleichviel").check("S -> aSbS | bSaS | ε").ok(), "Gleich viele a und b");
        check(!Tasks.byId("gram-gleichviel").check("S -> aSb | ε").ok(), "Falsche Grammatik gleich viele");

        check(Tasks.byId("tm-a-zu-b").check("Start: q\nEnde: e\nq a -> q b R\nq b -> q b R\nq _ -> e _ N").ok(), "TM a→b");
        var badTm = Tasks.byId("tm-a-zu-b").check("Start: q\nEnde: e\nq a -> q b R\nq _ -> e _ N");
        check(!badTm.ok() && badTm.message().contains("Gegenbeispiel"), "TM-Gegenbeispiel: " + badTm.message());
        check(Tasks.byId("tm-nachfolger").check("Start: q\nEnde: e\nq 1 -> q 1 R\nq _ -> e 1 N").ok(), "TM Nachfolger");
        String evenA = "Start: g\nEnde: e\ng a -> u a R\ng b -> g b R\ng _ -> e _ N\nu a -> g a R\nu b -> u b R";
        check(Tasks.byId("tm-gerade-a").check(evenA).ok(), "TM gerade a");
        check(!Tasks.byId("tm-gerade-a").check(evenA.replace("u a -> g a R\n", "")).ok(), "TM gerade a falsch");

        check(Tasks.byId("komp-linear").check("1000").ok() && !Tasks.byId("komp-linear").check("999").ok(), "Zahlenaufgabe linear");
        check(Tasks.byId("komp-teilmengen").check("1.048.576").ok(), "Zahl mit Tausenderpunkten");
        check(Tasks.byId("komp-bubble").check("45").ok() && Tasks.byId("komp-binaer").check("20").ok(), "Zahlenaufgaben");
        check(!Tasks.byId("komp-linear").check("abc").ok(), "Keine Zahl");

        // Exakte Prüfung statt Stichprobe, Validierung, Zahlenschreibweise, Regex-Syntax
        String counter9 = "Start: z0\nAkzeptierend: z0\n";
        var sb9 = new StringBuilder(counter9);
        for (int i = 0; i < 9; i++) {
            sb9.append("z").append(i).append(" -1-> z").append(i).append("\n");
            sb9.append("z").append(i).append(" -0-> z").append((i + 1) % 9).append("\n");
        }
        var nine = Tasks.byId("auto-gerade0").check(sb9.toString());
        check(!nine.ok() && nine.message().contains("Gegenbeispiel"), "9-Zustands-Zähler wird abgelehnt: " + nine.message());
        var noStart = Tasks.byId("auto-gerade0").check("Akzeptierend: a\na -0-> a");
        check(!noStart.ok() && noStart.message().contains("Kein Startzustand"), "Startzustand verlangt: " + noStart.message());
        var badSymbol = Tasks.byId("auto-gerade0").check("Start: a\nAkzeptierend: a\na -0-> a\na -x-> a");
        check(!badSymbol.ok() && badSymbol.message().contains("nicht im Alphabet"), "Fremdes Zeichen: " + badSymbol.message());
        check(Tasks.byId("auto-gerade0").check("Start: g\nAkzeptierend: g\ng -0-> u\ng -1-> g\nu -0-> g\nu -1-> u").message().contains("exakt"),
                "Exakte Prüfung wird genannt");
        var longGram = Tasks.byId("gram-anbn").check("S -> ab | aabb | aaabbb | ε");
        check(!longGram.ok() && longGram.message().contains("»aaaabbbb«"), "Grammatik bis Länge 12 geprüft: " + longGram.message());
        check(Tasks.byId("gram-anbn").check("S -> aSb | ε").message().contains("kein Beweis"), "Ehrliche Rückmeldung");
        check(Tasks.byId("komp-teilmengen").check("1 048 576").ok() && Tasks.byId("komp-teilmengen").check("1048576").ok(), "Zahl mit Leerzeichen");
        check(!Tasks.byId("komp-linear").check("1.0").ok() && !Tasks.byId("komp-bubble").check("4.5").ok(), "Dezimalzahl ist keine ganze Zahl");
        check(!Tasks.byId("komp-teilmengen").check("1.04.8576").ok(), "Falsche Tausendergruppen");
        check(!Tasks.byId("komp-linear").check("10.00").ok(), "10.00 ist nicht 1000");
        for (String bad : new String[]{"[ab]*a[ab]*a[ab]*", ".*a.*a.*", "a{2}", "^a$", "a\\d"}) {
            var r = Tasks.byId("regex-zwei-a").check(bad);
            check(!r.ok() && r.message().contains("nur | * + ? ( ) und ε"), "Regex-Syntaxwarnung für " + bad + ": " + r.message());
        }
        check(Tasks.byId("regex-zwei-a").check("(a|b)*a(a|b)*a(a|b)*").ok(), "Regex mit (a|b) ist richtig");
        try {
            Regex.parse("a.b");
            throw new AssertionError("Punkt müsste abgelehnt werden");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Sonderbedeutung"), "Meldung: " + expected.getMessage());
        }
        check(Regex.parse("a\\*b").matches("a*b"), "Maskiertes Zeichen bleibt erlaubt");
        try {
            new Automaton().toDfa();
            throw new AssertionError("toDfa ohne Start müsste scheitern");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Kein Startzustand"), "toDfa ohne Start");
        }
        for (Modul m : Modul.values()) check(!Tasks.forModule(m).isEmpty(), "Aufgaben für " + m);
    }

    private static void examplesAndPersistence() throws Exception {
        for (var e : TheoryExamples.all()) {
            switch (e.module()) {
                case AUTOMATEN -> check(Automaton.fromText(e.text()).accepts(e.input()) || true, "Beispiel lädt");
                case REGEX -> check(Regex.parse(e.text()).toNfa().states().size() > 1, "Regex-Beispiel lädt");
                case GRAMMATIK -> check(Grammar.parse(e.text()).accepts(e.input()), "Grammatik-Beispiel erzeugt Testwort " + e.input());
                case TURING -> check(TuringMachine.fromText(e.text()).run(e.input(), 1000).accepted(), "TM-Beispiel hält mit " + e.input());
                default -> { }
            }
        }
        check(Glossary.all().size() >= 25, "Glossar");
        Path file = Files.createTempFile("fortschritt", ".properties");
        try {
            Files.delete(file);
            var progress = new Progress(file);
            check(!progress.isDone("auto-gerade0") && progress.doneCount(Modul.AUTOMATEN) == 0, "Anfangs nichts gelöst");
            progress.markDone("auto-gerade0");
            progress.markDone("komp-linear");
            var reloaded = new Progress(file);
            check(reloaded.isDone("auto-gerade0") && reloaded.doneCount(Modul.AUTOMATEN) == 1
                    && reloaded.doneCount(Modul.KOMPLEXITAET) == 1 && reloaded.totalCount(Modul.AUTOMATEN) == 4, "Fortschritt bleibt gespeichert");
            reloaded.reset();
            check(new Progress(file).doneCount(Modul.AUTOMATEN) == 0, "Zurücksetzen");
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void pushdown() {
        // aⁿbⁿ deterministisch
        var anbn = PushdownAutomaton.fromText(TheoryExamples.forModule(Modul.KELLER).get(0).text());
        check(anbn.isDeterministic(), "aⁿbⁿ-Beispiel ist deterministisch");
        for (String w : List.of("", "ab", "aabb", "aaabbb")) check(anbn.accepts(w), "aⁿbⁿ akzeptiert " + w);
        for (String w : List.of("a", "b", "ba", "aab", "abb", "abab", "aabbb")) check(!anbn.accepts(w), "aⁿbⁿ lehnt ab " + w);
        var run = anbn.run("aabb");
        check(run.accepted() && run.path().size() == 6, "Konfigurationsfolge aabb: " + run.path().size());
        check(run.path().get(2).config().stack().equals("AA#") && run.path().get(2).config().show("aabb").equals("(q0, bb, AA#)"),
                "Keller nach aa: " + run.path().get(2).config());
        check(run.path().getLast().via().input() == PushdownAutomaton.EPS, "Letzter Schritt ist ε-Übergang");
        // ε-Übergänge, die den Keller wachsen lassen: Suche muss enden und »unsicher« melden.
        var loop = PushdownAutomaton.fromText("Start: q\nKellerstart: #\nAkzeptierend: f\nq -ε, # / X#-> q\nq -ε, X / XX-> q\nq -b, X / X-> f\n");
        var loopRun = loop.run("a");
        check(!loopRun.accepted() && loopRun.limitHit(), "ε-Schleife endet mit Grenze");
        check(loop.verdict("a") == PushdownAutomaton.Verdict.UNSICHER && loop.verdict("b") == PushdownAutomaton.Verdict.AKZEPTIERT,
                "Urteil bei ε-Schleife");
        // Nichtdeterminismus: gerade Palindrome mit geratener Mitte
        var pal = PushdownAutomaton.fromText(TheoryExamples.forModule(Modul.KELLER).get(3).text());
        check(!pal.isDeterministic(), "wwᴿ ist nichtdeterministisch");
        for (String w : Tasks_words("ab", 8)) {
            boolean even = w.length() % 2 == 0 && new StringBuilder(w).reverse().toString().equals(w);
            check(pal.accepts(w) == even, "wwᴿ bei " + w);
        }
        var palRun = pal.run("abba");
        check(palRun.nodes().size() > palRun.path().size() && palRun.level(1).size() >= 2, "Konfigurationsbaum verzweigt");
        for (int i = 1; i < palRun.path().size(); i++) {
            check(palRun.path().get(i).parent() == palRun.path().get(i - 1).id(), "Pfad ist zusammenhängend");
        }
        // Klammern und wcwᴿ
        var paren = PushdownAutomaton.fromText(TheoryExamples.forModule(Modul.KELLER).get(1).text());
        check(paren.accepts("(()())") && paren.accepts("") && !paren.accepts("())(") && !paren.accepts("(("), "Klammern");
        var mid = PushdownAutomaton.fromText(TheoryExamples.forModule(Modul.KELLER).get(2).text());
        check(mid.isDeterministic() && mid.accepts("abcba") && mid.accepts("c") && !mid.accepts("abcab") && !mid.accepts("ab"), "wcwᴿ");
        // Textformat: Hin und zurück, Fehler
        var copy = PushdownAutomaton.fromText(anbn.toText());
        check(copy.toText().equals(anbn.toText()) && copy.stackStart() == '#', "Textformat stabil");
        check(anbn.toText().contains("q0 -b, A / ε-> q1"), "Übergang im Text " + anbn.toText());
        var other = PushdownAutomaton.fromText("Start: p\nKellerstart: Z\nAkzeptierend: p\np -eps, Z / eps-> p\n");
        check(other.stackStart() == 'Z' && other.transitions().getFirst().push().isEmpty(), "eps-Schreibweise");
        expectError(() -> PushdownAutomaton.fromText("Start: q\nq -a, # A#-> q\n"), "Schrägstrich fehlt");
        expectError(() -> PushdownAutomaton.fromText("Start: q\nq -ab, # / #-> q\n"), "zwei Eingabezeichen");
        expectError(() -> PushdownAutomaton.fromText("Start: q\nq -a, ε / #-> q\n"), "ε als Kellersymbol");
        expectError(() -> PushdownAutomaton.fromText("q -a, # / #-> q\n"), "kein Start");
        // Aufgaben: Musterlösungen bestehen, falsche Lösungen bekommen ein Gegenbeispiel
        var anb2n = """
                Start: s
                Kellerstart: #
                Akzeptierend: s, f
                s -a, # / AA#-> p
                p -a, A / AAA-> p
                p -b, A / ε-> r
                r -b, A / ε-> r
                r -ε, # / #-> f
                """;
        var ok = Tasks.byId("kel-anb2n").check(anb2n);
        check(ok.ok() && ok.message().contains("bis Länge 9") && ok.message().contains("kein Beweis"), "aⁿb²ⁿ gelöst: " + ok.message());
        var wrong = Tasks.byId("kel-anb2n").check(anbn.toText());
        check(!wrong.ok() && wrong.message().contains("Gegenbeispiel: »ab«"), "aⁿbⁿ statt aⁿb²ⁿ: " + wrong.message());
        var equal = """
                Start: q
                Kellerstart: #
                Akzeptierend: f
                q -a, # / A#-> q
                q -a, A / AA-> q
                q -a, B / ε-> q
                q -b, # / B#-> q
                q -b, B / BB-> q
                q -b, A / ε-> q
                q -ε, # / #-> f
                """;
        check(Tasks.byId("kel-gleich").check(equal).ok(), "Gleich viele a und b: " + Tasks.byId("kel-gleich").check(equal).message());
        var ambn = """
                Start: q
                Kellerstart: #
                Akzeptierend: f
                q -a, # / A#-> q
                q -a, A / AA-> q
                q -ε, # / #-> f
                q -ε, A / A-> p
                p -b, A / ε-> p
                p -ε, A / A-> f
                p -ε, # / #-> f
                """;
        check(Tasks.byId("kel-ambn").check(ambn).ok(), "aᵐbⁿ: " + Tasks.byId("kel-ambn").check(ambn).message());
        var brackets = """
                Start: q
                Kellerstart: #
                Akzeptierend: f
                q -(, # / R#-> q
                q -(, R / RR-> q
                q -(, E / RE-> q
                q -[, # / E#-> q
                q -[, R / ER-> q
                q -[, E / EE-> q
                q -), R / ε-> q
                q -], E / ε-> q
                q -ε, # / #-> f
                """;
        check(Tasks.byId("kel-zwei-klammern").check(brackets).ok(), "Zwei Klammersorten");
        check(!Tasks.byId("kel-zwei-klammern").check(paren.toText()).ok(), "Eine Klammersorte reicht nicht");
        check(Tasks.byId("kel-gleich").check("Start: q\nKellerstart: #\nAkzeptierend: f\nq -ε, # / X#-> q\nq -ε, X / XX-> q\n")
                .message().contains("brach die Simulation ab"), "ε-Schleife in Aufgabe gemeldet");
        check(Glossary.all().stream().filter(t -> t.module() == Modul.KELLER).count() >= 5, "Glossar Kellerautomaten");
    }

    private static List<String> Tasks_words(String alphabet, int max) {
        var out = new ArrayList<String>();
        out.add("");
        for (int i = 0; i < out.size(); i++) {
            String w = out.get(i);
            if (w.length() < max) for (char c : alphabet.toCharArray()) out.add(w + c);
        }
        return out;
    }

    private static void expectError(Runnable action, String what) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Fehler erwartet: " + what);
    }

    private static void check(boolean passed, String details) {
        checks++;
        if (!passed) throw new AssertionError(details);
    }
}
