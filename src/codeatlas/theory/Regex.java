package codeatlas.theory;

/**
 * Reguläre Ausdrücke mit |, Verkettung, *, +, ?, Klammern und ε. Die Umwandlung in einen NEA
 * folgt der Thompson-Konstruktion (jeder Operator erzeugt genau ein kleines Teilstück mit ε-Übergängen).
 */
public final class Regex {
    private sealed interface Node permits Lit, Cat, Alt, Star, Plus, Opt, Empty {}
    private record Lit(char c) implements Node {}
    private record Cat(Node a, Node b) implements Node {}
    private record Alt(Node a, Node b) implements Node {}
    private record Star(Node a) implements Node {}
    private record Plus(Node a) implements Node {}
    private record Opt(Node a) implements Node {}
    private record Empty() implements Node {}

    static final String SYNTAX_HINT = "In CodeAtlas gelten nur | * + ? ( ) und ε. Statt [ab] schreibst du (a|b), "
            + "statt . ein (a|b) über das Alphabet, statt a{2} einfach aa. Soll das Zeichen selbst gemeint sein, setze \\ davor.";

    private final Node root;
    private final String source;
    private int counter;
    private Automaton nfa;

    private Regex(String source, Node root) {
        this.source = source;
        this.root = root;
    }

    public static Regex parse(String text) {
        var parser = new Parser(text.replace(" ", ""));
        Node node = parser.alternation();
        if (parser.pos < parser.text.length()) {
            throw new IllegalArgumentException("Unerwartetes Zeichen »" + parser.text.charAt(parser.pos)
                    + "« an Position " + (parser.pos + 1));
        }
        return new Regex(text, node);
    }

    public String source() { return source; }

    /** Thompson-Konstruktion. */
    public Automaton toNfa() {
        nfa = new Automaton();
        counter = 0;
        String[] ends = build(root);
        nfa.setStart(ends[0]);
        nfa.setAccepting(ends[1], true);
        nfa.autoLayout();
        Automaton result = nfa;
        nfa = null;
        return result;
    }

    public boolean matches(String word) {
        return toNfa().accepts(word);
    }

    private String fresh() {
        String name = "q" + counter++;
        nfa.addState(name);
        return name;
    }

    private void eps(String from, String to) {
        nfa.addTransition(from, Automaton.EPS, to);
    }

    private String[] build(Node node) {
        String s = fresh();
        switch (node) {
            case Lit l -> {
                String e = fresh();
                nfa.addTransition(s, l.c, e);
                return new String[]{s, e};
            }
            case Empty x -> {
                String e = fresh();
                eps(s, e);
                return new String[]{s, e};
            }
            case Cat c -> {
                String[] a = build(c.a);
                String[] b = build(c.b);
                eps(s, a[0]);
                eps(a[1], b[0]);
                String e = fresh();
                eps(b[1], e);
                return new String[]{s, e};
            }
            case Alt c -> {
                String[] a = build(c.a);
                String[] b = build(c.b);
                String e = fresh();
                eps(s, a[0]);
                eps(s, b[0]);
                eps(a[1], e);
                eps(b[1], e);
                return new String[]{s, e};
            }
            case Star c -> {
                String[] a = build(c.a);
                String e = fresh();
                eps(s, a[0]);
                eps(s, e);
                eps(a[1], a[0]);
                eps(a[1], e);
                return new String[]{s, e};
            }
            case Plus c -> {
                String[] a = build(c.a);
                String e = fresh();
                eps(s, a[0]);
                eps(a[1], a[0]);
                eps(a[1], e);
                return new String[]{s, e};
            }
            case Opt c -> {
                String[] a = build(c.a);
                String e = fresh();
                eps(s, a[0]);
                eps(s, e);
                eps(a[1], e);
                return new String[]{s, e};
            }
        }
    }

    private static final class Parser {
        final String text;
        int pos;

        Parser(String text) { this.text = text; }

        Node alternation() {
            Node left = concatenation();
            while (pos < text.length() && text.charAt(pos) == '|') {
                pos++;
                left = new Alt(left, concatenation());
            }
            return left;
        }

        Node concatenation() {
            Node left = null;
            while (pos < text.length() && text.charAt(pos) != '|' && text.charAt(pos) != ')') {
                Node next = repetition();
                left = left == null ? next : new Cat(left, next);
            }
            return left == null ? new Empty() : left;
        }

        Node repetition() {
            Node atom = atom();
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == '*') atom = new Star(atom);
                else if (c == '+') atom = new Plus(atom);
                else if (c == '?') atom = new Opt(atom);
                else break;
                pos++;
            }
            return atom;
        }

        Node atom() {
            char c = text.charAt(pos);
            if (c == '(') {
                pos++;
                Node inner = alternation();
                if (pos >= text.length() || text.charAt(pos) != ')') {
                    throw new IllegalArgumentException("Schließende Klammer fehlt");
                }
                pos++;
                return inner;
            }
            if (c == '*' || c == '+' || c == '?') {
                throw new IllegalArgumentException("»" + c + "« braucht davor ein Zeichen oder eine Klammer (Position " + (pos + 1) + ")");
            }
            pos++;
            if (c == 'ε') return new Empty();
            if (c == '\\') {
                if (pos >= text.length()) throw new IllegalArgumentException("Nach \\ fehlt ein Zeichen");
                char escaped = text.charAt(pos++);
                if (Character.isLetterOrDigit(escaped)) {
                    throw new IllegalArgumentException("»\\" + escaped + "« gibt es in CodeAtlas nicht. " + SYNTAX_HINT);
                }
                return new Lit(escaped);
            }
            if ("[]{}.^$".indexOf(c) >= 0) {
                throw new IllegalArgumentException("Das Zeichen »" + c + "« (Position " + pos + ") hat in CodeAtlas keine Sonderbedeutung "
                        + "und wäre ein gewöhnliches Zeichen. " + SYNTAX_HINT);
            }
            return new Lit(c);
        }
    }
}
