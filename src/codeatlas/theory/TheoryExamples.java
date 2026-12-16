package codeatlas.theory;

import java.util.List;

/** Ladbare Beispielmodelle je Modul. {@code input} ist ein sinnvolles Testwort bzw. die Bandeingabe. */
public final class TheoryExamples {
    private TheoryExamples() {}

    public record Example(Modul module, String name, String text, String input, String tip) {
        @Override
        public String toString() { return name; }
    }

    public static List<Example> forModule(Modul module) {
        return all().stream().filter(e -> e.module() == module).toList();
    }

    public static List<Example> all() {
        return List.of(
                new Example(Modul.AUTOMATEN, "Gerade viele 0 (DEA)", """
                        Zustände: gerade, ungerade
                        Start: gerade
                        Akzeptierend: gerade
                        gerade -0-> ungerade
                        gerade -1-> gerade
                        ungerade -0-> gerade
                        ungerade -1-> ungerade
                        """, "10100",
                        "Gib 10100 ein und gehe mit »Weiter« durch: Nur die 0 wechselt den Zustand. Warum genügt das als Gedächtnis?"),
                new Example(Modul.AUTOMATEN, "Endet auf ab (NEA)", """
                        Zustände: q0, q1, q2
                        Start: q0
                        Akzeptierend: q2
                        q0 -a-> q0
                        q0 -b-> q0
                        q0 -a-> q1
                        q1 -b-> q2
                        """, "baab",
                        "Beobachte die aktive Zustandsmenge: Bei jedem a »rät« der NEA, ob das Ende beginnt. Dann: Reiter »Konstruktionen« → Potenzmengenkonstruktion."),
                new Example(Modul.AUTOMATEN, "a*b* mit ε-Übergang (NEA)", """
                        Zustände: p, q
                        Start: p
                        Akzeptierend: q
                        p -a-> p
                        p -ε-> q
                        q -b-> q
                        """, "aabb",
                        "Der ε-Übergang kostet kein Zeichen: Schon vor dem ersten Zeichen sind p und q aktiv."),
                new Example(Modul.AUTOMATEN, "Enthält 11 (DEA)", """
                        Zustände: s, e, f
                        Start: s
                        Akzeptierend: f
                        s -0-> s
                        s -1-> e
                        e -0-> s
                        e -1-> f
                        f -0-> f
                        f -1-> f
                        """, "0110",
                        "Teste 1010 und 0110. Wo liegt der Unterschied im Weg durch den Automaten?"),
                new Example(Modul.AUTOMATEN, "Aufgeblähter DEA (zum Minimieren)", """
                        Zustände: p0, p1, q0, q1
                        Start: p0
                        Akzeptierend: p0, p1
                        p0 -0-> q0
                        p0 -1-> p1
                        p1 -0-> q1
                        p1 -1-> p0
                        q0 -0-> p0
                        q0 -1-> q1
                        q1 -0-> p1
                        q1 -1-> q0
                        """, "1001",
                        "Dieser Automat erkennt »gerade viele 0«, hat aber 4 Zustände. Starte die Minimierung: Welche Zustände sind äquivalent?"),

                new Example(Modul.REGEX, "(a|b)*abb", "(a|b)*abb", "babb", "Alle Wörter, die auf abb enden. Prüfe in der Konstruktion, wo die Schleife (a|b)* sitzt."),
                new Example(Modul.REGEX, "a*b*", "a*b*", "aaabb", "Erst beliebig viele a, dann beliebig viele b. Teste »ba«."),
                new Example(Modul.REGEX, "Kein 11", "(0|10)*1?", "10101", "Jede 1 wird von einer 0 gefolgt, außer am Wortende."),
                new Example(Modul.REGEX, "Auswahl und Optionales", "(ab)+|c?", "abab", "+ heißt mindestens einmal, ? heißt optional. Teste das leere Wort."),

                new Example(Modul.GRAMMATIK, "aⁿbⁿ", "S -> aSb | ε", "aabb", "Das ist nicht regulär (ein Automat müsste beliebig weit zählen). Schau dir die Satzformen an."),
                new Example(Modul.GRAMMATIK, "Palindrome", "S -> aSa | bSb | a | b | ε", "abbba", "Der Baum ist ein Spiegel um die Mitte."),
                new Example(Modul.GRAMMATIK, "Klammern", "S -> SS | (S) | ε", "(())()", "Diese Grammatik ist mehrdeutig! Drücke »Mehrdeutigkeit prüfen«."),
                new Example(Modul.GRAMMATIK, "Mehrdeutige Rechenausdrücke", "E -> E+E | E*E | a", "a+a*a", "Zwei Bäume: (a+a)*a oder a+(a*a). Welcher entspricht Punkt-vor-Strich?"),
                new Example(Modul.GRAMMATIK, "Eindeutige Rechenausdrücke", """
                        E -> E+T | T
                        T -> T*F | F
                        F -> (E) | a
                        """, "a+a*a", "Die Ebenen E, T, F erzwingen Punkt-vor-Strich: Es gibt nur noch einen Baum."),

                new Example(Modul.TURING, "Binärzähler (+1)", """
                        # Läuft ans Ende, dann von rechts mit Übertrag zurück
                        Start: q0
                        Ende: qe
                        q0 0 -> q0 0 R
                        q0 1 -> q0 1 R
                        q0 _ -> q1 _ L
                        q1 1 -> q1 0 L
                        q1 0 -> qe 1 N
                        q1 _ -> qe 1 N
                        """, "1011", "1011 + 1 = 1100. Probiere 111: Der Übertrag läuft über die ganze Zahl hinaus."),
                new Example(Modul.TURING, "Palindrom-Erkenner", """
                        # Streicht links ein Zeichen, prüft das letzte, wiederholt
                        Start: q0
                        Ende: qe
                        q0 a -> qA _ R
                        q0 b -> qB _ R
                        q0 _ -> qe _ N
                        qA a -> qA a R
                        qA b -> qA b R
                        qA _ -> qA2 _ L
                        qA2 a -> qL _ L
                        qA2 _ -> qe _ N
                        qB a -> qB a R
                        qB b -> qB b R
                        qB _ -> qB2 _ L
                        qB2 b -> qL _ L
                        qB2 _ -> qe _ N
                        qL a -> qL a L
                        qL b -> qL b L
                        qL _ -> q0 _ R
                        """, "abaaba", "Endzustand = Palindrom. Bei »ab« bleibt die Maschine stehen (kein Übergang) = abgelehnt."),
                new Example(Modul.TURING, "Unäre Addition", """
                        # 111+11 → 11111
                        Start: q0
                        Ende: qe
                        q0 1 -> q0 1 R
                        q0 + -> q1 1 R
                        q1 1 -> q1 1 R
                        q1 _ -> q2 _ L
                        q2 1 -> qe _ N
                        """, "111+11", "Das Plus wird zur 1, am Ende wird eine 1 gestrichen: 3 + 2 = 5 Einsen.")
        );
    }
}
