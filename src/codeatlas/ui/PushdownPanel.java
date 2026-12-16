package codeatlas.ui;

import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.PushdownAutomaton;
import codeatlas.theory.PushdownAutomaton.Node;
import codeatlas.theory.PushdownAutomaton.Transition;
import codeatlas.theory.TheoryExamples;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Modul Kellerautomaten: grafisch bauen, Konfigurationen Schritt für Schritt mit sichtbarem Keller, Konfigurationsbaum. */
final class PushdownPanel extends JPanel {
    /** Höchstens so viele Knoten zeigt der Konfigurationsbaum als Text. */
    static final int TREE_SHOWN = 250;

    private final AutomatonCanvas canvas = new AutomatonCanvas();
    private final StackView stackView = new StackView();
    private final JTextField word = TheoryUi.field("", 14);
    private final JLabel status = Theme.label("Wähle ein Beispiel oder baue einen Kellerautomaten.", 14, true, Theme.TEXT);
    private final JLabel kind = Theme.label("", 12, false, Theme.MUTED);
    private final JTextArea model = TheoryUi.area(true, 12);
    private final JTextArea sequence = TheoryUi.area(false, 6);
    private final JTextArea tree = TheoryUi.area(false, 14);
    private final JLabel tip = Theme.label(" ", 12, false, Theme.GOLD);
    private final JComboBox<TheoryExamples.Example> examples = new JComboBox<>();
    private final TheoryUi.TimelineBar timeline;
    private final TheoryUi.TaskPanel tasks;
    private final JTabbedPane side = new JTabbedPane();

    private PushdownAutomaton automaton = new PushdownAutomaton();
    private PushdownAutomaton.Run run;

    PushdownPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::showStep, 800);
        tasks = new TheoryUi.TaskPanel(Modul.KELLER, () -> automaton.toText(), progress, progressChanged);
        for (var e : TheoryExamples.forModule(Modul.KELLER)) examples.addItem(e);
        examples.setSelectedIndex(-1);
        examples.addActionListener(e -> {
            var example = (TheoryExamples.Example) examples.getSelectedItem();
            if (example != null) {
                load(PushdownAutomaton.fromText(example.text()));
                word.setText(example.input());
                tip.setText("Probier aus: " + example.tip());
                rebuild();
            }
        });
        add(toolbar(), BorderLayout.NORTH);

        var left = new JPanel(new BorderLayout(0, 8));
        left.setOpaque(false);
        canvas.onChange(this::canvasChanged);
        var drawing = new JPanel(new BorderLayout(8, 0));
        drawing.setOpaque(false);
        drawing.add(TheoryUi.titled("Kellerautomat", canvas), BorderLayout.CENTER);
        drawing.add(TheoryUi.titled("Keller", stackView), BorderLayout.EAST);
        left.add(drawing, BorderLayout.CENTER);
        left.add(simulationBar(), BorderLayout.SOUTH);

        side.addTab("Lernen", Theme.scroll(learnTab()));
        side.addTab("Konfigurationen", treeTab());
        side.addTab("Modell", modelTab());
        side.addTab("Aufgaben", tasks);
        add(TheoryUi.withSidebar(left, side), BorderLayout.CENTER);
        examples.setSelectedIndex(0);
    }

    private JComponent toolbar() {
        var box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setOpaque(false);
        var group = new ButtonGroup();
        var tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        tools.setOpaque(false);
        tools.add(Theme.label("Werkzeug:", 12, false, Theme.MUTED));
        for (var tool : new Object[][]{
                {"Ziehen", AutomatonCanvas.Tool.VERSCHIEBEN}, {"Zustand +", AutomatonCanvas.Tool.ZUSTAND},
                {"Übergang →", AutomatonCanvas.Tool.UEBERGANG}, {"Startzustand", AutomatonCanvas.Tool.START},
                {"Endzustand", AutomatonCanvas.Tool.ENDZUSTAND}, {"Löschen", AutomatonCanvas.Tool.LOESCHEN}}) {
            var chip = TheoryUi.chip((String) tool[0]);
            chip.setSelected(tool[1] == AutomatonCanvas.Tool.VERSCHIEBEN);
            chip.addActionListener(e -> canvas.setTool((AutomatonCanvas.Tool) tool[1]));
            group.add(chip);
            tools.add(chip);
        }
        tools.add(kind);
        var files = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        files.setOpaque(false);
        var fresh = Theme.button("Neu", false);
        fresh.addActionListener(e -> {
            var empty = new PushdownAutomaton();
            load(empty);
            word.setText("");
            rebuild();
        });
        var open = Theme.button("Laden…", false);
        open.addActionListener(e -> {
            String text = TheoryUi.load(this);
            if (text != null) importText(text);
        });
        var save = Theme.button("Speichern…", false);
        save.addActionListener(e -> TheoryUi.save(this, automaton.toText(), "kellerautomat.txt"));
        files.add(Theme.label("Beispiel:", 12, false, Theme.MUTED));
        files.add(examples);
        files.add(fresh);
        files.add(open);
        files.add(save);
        box.add(files);
        box.add(tools);
        return box;
    }

    private JComponent simulationBar() {
        var box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBackground(Theme.PANEL);
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(6, 10, 6)));
        var input = TheoryUi.flow(Theme.label("Eingabewort:", 13, true, Theme.TEXT), word,
                Theme.label("(leer = ε)", 12, false, Theme.DIM));
        word.getDocument().addDocumentListener((AutomatonPanel.SimpleDocumentListener) this::rebuild);
        var scroll = Theme.scroll(sequence);
        scroll.setPreferredSize(new Dimension(300, 110));
        for (JComponent c : List.of(input, timeline, status, tip, scroll)) c.setAlignmentX(LEFT_ALIGNMENT);
        box.add(input);
        box.add(timeline);
        box.add(Box.createVerticalStrut(4));
        box.add(status);
        box.add(tip);
        box.add(Box.createVerticalStrut(4));
        box.add(scroll);
        return box;
    }

    private JComponent learnTab() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Kellerautomaten", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Ein endlicher Automat kann nicht beliebig weit zählen – aⁿbⁿ schafft er nicht. Der Kellerautomat bekommt \
                deshalb einen Stapelspeicher, den Keller. Er sieht immer nur das oberste Kellersymbol.

                Ein Übergang hat die Beschriftung »a, X / YX«:
                • a: gelesenes Eingabezeichen (ε = nichts lesen),
                • X: oberstes Kellersymbol, das dabei entfernt wird,
                • YX: Kellerwort, das stattdessen oben aufgelegt wird (linkes Zeichen kommt nach oben; ε = nur entfernen).
                »a, X / YX« legt also Y auf X, »b, A / ε« nimmt ein A weg, »c, A / A« lässt den Keller gleich.

                Zu Beginn liegt nur das Kellerstartsymbol # im Keller. Akzeptiert wird, wenn das Wort ganz gelesen ist und der \
                Automat (eventuell nach ε-Übergängen) in einem Endzustand steht – der Kellerinhalt ist dann egal.

                Eine Konfiguration (q, Resteingabe, Keller) beschreibt den Automaten vollständig, z. B. (q0, abb, A#). \
                Unten siehst du die Konfigurationsfolge (q0, aabb, #) → (q0, abb, A#) → … (im Unterricht oft mit ⊢ geschrieben).

                So arbeitest du:
                1. Beispiel laden, Wort eingeben, mit »Weiter« Schritt für Schritt: Rechts wächst und schrumpft der Keller.
                2. Übergang bauen: Werkzeug »Übergang →«, von Zustand zu Zustand ziehen, »a, # / A#« eintippen \
                (mehrere Übergänge durch ; trennen).
                3. Nichtdeterminismus: Sind mehrere Übergänge möglich, verfolgt die Simulation alle Äste. Der Reiter \
                »Konfigurationen« zeigt den Konfigurationsbaum; gezeigt wird ein akzeptierender Weg, falls es einen gibt.
                4. Reiter »Aufgaben«: Baue selbst. Geprüft wird an allen Wörtern bis zu einer festen Länge."""));
        return p;
    }

    private JComponent treeTab() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(TheoryUi.info("Konfigurationsbaum (Breitensuche): Jede Zeile ist eine Konfiguration, eingerückt unter ihrer Vorgängerin. "
                + "✓ akzeptierend, ✗ Sackgasse (kein Übergang mehr möglich). Bereits erreichte Konfigurationen werden nicht doppelt verfolgt."),
                BorderLayout.NORTH);
        p.add(Theme.scroll(tree), BorderLayout.CENTER);
        return p;
    }

    private JComponent modelTab() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(TheoryUi.info("Das Modell als Text zum Speichern und Weitergeben. Zeilen: »q0 -a, # / A#-> q1«, »Start: q0«, "
                + "»Kellerstart: #«, »Akzeptierend: q2«. ε (oder eps) steht für »nichts lesen« bzw. »nichts auflegen«."), BorderLayout.NORTH);
        p.add(Theme.scroll(model), BorderLayout.CENTER);
        var apply = Theme.button("Text übernehmen", true);
        apply.addActionListener(e -> importText(model.getText()));
        p.add(TheoryUi.flow(apply), BorderLayout.SOUTH);
        return p;
    }

    // ---------- Modell ----------
    private void importText(String text) {
        try {
            load(PushdownAutomaton.fromText(text));
            examples.setSelectedIndex(-1);
            rebuild();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, "Das Modell lässt sich nicht lesen:\n" + e.getMessage());
        }
    }

    void load(PushdownAutomaton a) {
        automaton = a;
        canvas.setDiagram(diagram(a));
        syncText();
    }

    private void syncText() {
        model.setText(automaton.toText());
        int n = automaton.states().size();
        kind.setText(n == 0 ? "" : "   " + (automaton.isDeterministic() ? "deterministisch (DKA)" : "nichtdeterministisch (NKA)")
                + " · " + n + " Zustände · Kellerstart " + automaton.stackStart());
    }

    private void canvasChanged() {
        syncText();
        rebuild();
    }

    /** Verbindet die Zeichenfläche mit dem Kellerautomaten. */
    static AutomatonCanvas.Diagram diagram(PushdownAutomaton a) {
        return new AutomatonCanvas.Diagram() {
            public Set<String> states() { return a.states(); }
            public Set<String> accepting() { return a.accepting(); }
            public String start() { return a.start(); }
            public int[] position(String state) { return a.position(state); }
            public boolean addState(String name) { return a.addState(name); }
            public void removeState(String name) { a.removeState(name); }
            public void setStart(String name) { a.setStart(name); }
            public void setAccepting(String name, boolean value) { a.setAccepting(name, value); }
            public void setPosition(String name, int x, int y) { a.setPosition(name, x, y); }
            public void removeTransitions(String from, String to) { a.removeTransitions(from, to); }

            public Map<String, List<String>> labels() {
                var out = new LinkedHashMap<String, List<String>>();
                for (Transition t : a.transitions()) {
                    out.computeIfAbsent(AutomatonCanvas.key(t.from(), t.to()), k -> new ArrayList<>()).add(t.label());
                }
                return out;
            }

            public String prompt(String from, String to) {
                return "Übergang " + from + " → " + to + " als »Eingabe, Kellersymbol / neues Kellerwort«, z. B. »a, # / A#«\n"
                        + "(mehrere durch ; trennen, ε oder eps für leer):";
            }

            public String add(String from, String to, String input) {
                var errors = new ArrayList<String>();
                for (String part : input.split(";")) {
                    if (part.isBlank()) continue;
                    try {
                        String[] l = PushdownAutomaton.parseLabel(part);
                        a.addTransition(from, l[0].charAt(0), l[1].charAt(0), l[2], to);
                    } catch (IllegalArgumentException e) {
                        errors.add(e.getMessage());
                    }
                }
                return errors.isEmpty() ? null : String.join("\n", errors);
            }

            public String display(String state) { return state; }
        };
    }

    // ---------- Simulation ----------
    private void rebuild() {
        String w = word.getText().strip();
        run = automaton.states().isEmpty() || automaton.start() == null ? null : automaton.run(w);
        tree.setText(run == null ? "" : treeText(automaton, run));
        tree.setCaretPosition(0);
        timeline.reset(run == null ? 0 : run.path().size() - 1);
    }

    private void showStep(int index) {
        if (run == null || index >= run.path().size()) {
            status.setForeground(Theme.TEXT);
            status.setText("Noch kein Kellerautomat – wähle ein Beispiel.");
            canvas.setHighlightEdges(Set.of(), Set.of());
            stackView.show("", null);
            sequence.setText("");
            return;
        }
        String w = run.word();
        Node node = run.path().get(index);
        var c = node.config();
        canvas.setHighlightEdges(Set.of(c.state()),
                node.via() == null ? Set.of() : Set.of(AutomatonCanvas.key(node.via().from(), node.via().to())));
        stackView.show(c.stack(), node.via());
        var sb = new StringBuilder();
        for (int i = 0; i < run.path().size(); i++) {
            Node n = run.path().get(i);
            sb.append(i == index ? "▶ " : "   ").append(i == 0 ? "   " : "⊢ ").append(n.config().show(w));
            if (n.via() != null) sb.append("    mit ").append(n.via().label());
            sb.append('\n');
        }
        sequence.setText(sb.toString());
        sequence.setCaretPosition(Math.min(sequence.getText().length(), sb.indexOf("▶")));
        String text = c.show(w) + (node.via() == null ? " · Start" : " · mit " + node.via().label());
        boolean last = index == run.path().size() - 1;
        if (last) {
            if (run.accepted()) {
                text += "  →  akzeptiert ✓";
                status.setForeground(Theme.GREEN);
            } else if (run.limitHit()) {
                text += "  →  Suche abgebrochen (zu viele Konfigurationen) – Ergebnis unsicher";
                status.setForeground(Theme.AMBER);
            } else {
                text += "  →  verworfen ✗" + (c.position() < w.length() ? " (kein passender Übergang)" : "")
                        + (automaton.isDeterministic() ? "" : " · alle " + run.nodes().size() + " Konfigurationen untersucht");
                status.setForeground(Theme.AMBER);
            }
        } else {
            status.setForeground(Theme.TEXT);
        }
        status.setText(text);
    }

    /** Konfigurationsbaum als eingerückter Text (begrenzt). */
    static String treeText(PushdownAutomaton a, PushdownAutomaton.Run run) {
        var sb = new StringBuilder();
        var levels = new StringBuilder();
        for (int d = 0; d <= run.depth(); d++) {
            levels.append(d == 0 ? "" : " · ").append(d).append(": ").append(run.level(d).size());
        }
        sb.append(run.nodes().size()).append(" Konfigurationen untersucht")
                .append(run.limitHit() ? " (Grenze erreicht – unvollständig)" : "")
                .append("\nJe Schritt: ").append(levels).append("\n\n");
        int[] shown = {0};
        print(a, run, run.nodes().getFirst(), 0, sb, shown);
        if (shown[0] >= TREE_SHOWN) sb.append("… (gekürzt: nur die ersten ").append(TREE_SHOWN).append(" Konfigurationen)\n");
        return sb.toString();
    }

    private static void print(PushdownAutomaton a, PushdownAutomaton.Run run, Node node, int indent, StringBuilder sb, int[] shown) {
        if (shown[0]++ >= TREE_SHOWN) return;
        var kids = run.children(node.id());
        boolean accepting = run.accepted() && run.path().getLast().id() == node.id();
        sb.append("  ".repeat(indent)).append(indent == 0 ? "" : "⊢ ").append(node.config().show(run.word()))
                .append(accepting ? "  ✓ akzeptiert" : !kids.isEmpty() ? ""
                        : a.successors(node.config(), run.word()).isEmpty() ? "  ✗" : "  … (nicht weiter verfolgt)")
                .append('\n');
        for (Node k : kids) print(a, run, k, indent + 1, sb, shown);
    }

    /** Zeichnet den Keller als Stapel: oben das oberste Symbol. */
    static final class StackView extends JComponent {
        private String stack = "";
        private Transition via;

        StackView() {
            setPreferredSize(new Dimension(Theme.scaled(110), 200));
        }

        void show(String stack, Transition via) {
            this.stack = stack;
            this.via = via;
            repaint();
        }

        String stack() { return stack; }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            int cell = Theme.scaled(30);
            int w = Math.min(getWidth() - 24, Theme.scaled(70));
            int x = (getWidth() - w) / 2;
            int bottom = getHeight() - 16;
            int fit = Math.max(1, (bottom - 40) / cell);
            g.setFont(Theme.sans(Font.BOLD, 15));
            var fm = g.getFontMetrics();
            int pushed = via == null ? 0 : via.push().length();
            int count = Math.min(stack.length(), fit);
            for (int i = 0; i < count; i++) {
                int fromBottom = stack.length() - 1 - i;
                // Zeichne von unten nach oben; i = 0 ist das unterste Symbol.
                char symbol = stack.charAt(fromBottom);
                int y = bottom - (i + 1) * cell;
                boolean top = fromBottom == 0;
                boolean fresh = fromBottom < pushed;
                g.setColor(top ? Theme.GOLD_SURFACE : Theme.SURFACE);
                g.fillRoundRect(x, y, w, cell - 3, 8, 8);
                g.setColor(top ? Theme.GOLD : fresh ? Theme.MINT : Theme.EDGE);
                g.setStroke(new BasicStroke(top ? 2.4f : 1.4f));
                g.drawRoundRect(x, y, w, cell - 3, 8, 8);
                g.setColor(Theme.TEXT);
                String s = String.valueOf(symbol);
                g.drawString(s, x + (w - fm.stringWidth(s)) / 2, y + (cell - 3 + fm.getAscent()) / 2 - 2);
            }
            g.setFont(Theme.sans(Font.PLAIN, 11));
            g.setColor(Theme.MUTED);
            if (stack.isEmpty()) {
                g.drawString("leer", x + 4, bottom - 8);
            } else {
                int topY = bottom - count * cell;
                g.drawString(stack.length() > count ? "oben (+" + (stack.length() - count) + " unten)" : "oben ↓", x, topY - 6);
            }
            if (via != null) {
                g.setColor(Theme.GOLD);
                String t = via.label();
                g.drawString(t, Math.max(2, (getWidth() - g.getFontMetrics().stringWidth(t)) / 2), 14);
            }
            g.dispose();
        }
    }

    // ---------- Zugriff für Tests ----------
    PushdownAutomaton automaton() { return automaton; }
    PushdownAutomaton.Run run() { return run; }
    JTextField wordField() { return word; }
    JLabel statusLabel() { return status; }
    AutomatonCanvas canvas() { return canvas; }
    StackView stackView() { return stackView; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    JTextArea treeArea() { return tree; }
    JTextArea sequenceArea() { return sequence; }
    JComboBox<TheoryExamples.Example> examples() { return examples; }
    void selectTab(int i) { side.setSelectedIndex(i); }
}
