package codeatlas.ui;

import codeatlas.theory.Automaton;
import codeatlas.theory.Automaton.Transition;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.Regex;
import codeatlas.theory.TheoryExamples;

import javax.swing.*;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Modul 2: Reguläre Ausdrücke, Thompson-Konstruktion und Wortproblem. */
final class RegexPanel extends JPanel {
    private final AutomatonCanvas canvas = new AutomatonCanvas();
    private final JTextField expression = TheoryUi.field("(a|b)*abb", 22);
    private final JTextField word = TheoryUi.field("", 14);
    private final JLabel status = Theme.label("Gib einen Ausdruck ein.", 14, true, Theme.TEXT);
    private final JLabel error = Theme.label(" ", 12, false, Theme.GOLD);
    private final JTextArea words = TheoryUi.area(true, 8);
    private final JTextArea verdicts = TheoryUi.area(false, 8);
    private final JComboBox<TheoryExamples.Example> examples = new JComboBox<>();
    private final TheoryUi.TimelineBar timeline;
    private final TheoryUi.TaskPanel tasks;
    private Automaton nfa;
    private List<Automaton.Step> trace = List.of();

    RegexPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::showStep, 600);
        tasks = new TheoryUi.TaskPanel(Modul.REGEX, expression::getText, progress, progressChanged);
        canvas.setEditable(false);

        for (var e : TheoryExamples.forModule(Modul.REGEX)) examples.addItem(e);
        examples.setSelectedIndex(-1);
        examples.addActionListener(e -> {
            var example = (TheoryExamples.Example) examples.getSelectedItem();
            if (example != null) {
                expression.setText(example.text());
                word.setText(example.input());
                error.setForeground(Theme.GOLD);
                error.setText("Probier aus: " + example.tip());
                build();
            }
        });
        var top = TheoryUi.flow(Theme.label("Beispiel:", 12, false, Theme.MUTED), examples,
                Theme.label("Ausdruck:", 13, true, Theme.TEXT), expression);
        var build = Theme.button("Automat bauen", true);
        build.addActionListener(e -> build());
        expression.addActionListener(e -> build());
        top.add(build);
        var open = Theme.button("Laden…", false);
        open.addActionListener(e -> {
            String text = TheoryUi.load(this);
            if (text != null) {
                expression.setText(text.strip());
                build();
            }
        });
        var save = Theme.button("Speichern…", false);
        save.addActionListener(e -> TheoryUi.save(this, expression.getText() + "\n", "ausdruck.txt"));
        top.add(open);
        top.add(save);
        var north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(top, BorderLayout.CENTER);
        north.add(error, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        var simulation = new JPanel();
        simulation.setLayout(new BoxLayout(simulation, BoxLayout.Y_AXIS));
        simulation.setBackground(Theme.PANEL);
        simulation.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(6, 10, 6)));
        var line = TheoryUi.flow(Theme.label("Wort testen:", 13, true, Theme.TEXT), word);
        line.setAlignmentX(LEFT_ALIGNMENT);
        word.getDocument().addDocumentListener((AutomatonPanel.SimpleDocumentListener) this::rebuildTrace);
        timeline.setAlignmentX(LEFT_ALIGNMENT);
        status.setAlignmentX(LEFT_ALIGNMENT);
        simulation.add(line);
        simulation.add(timeline);
        simulation.add(status);
        var left = new JPanel(new BorderLayout(0, 8));
        left.setOpaque(false);
        left.add(TheoryUi.titled("Thompson-Automat (NEA mit ε-Übergängen)", canvas), BorderLayout.CENTER);
        left.add(simulation, BorderLayout.SOUTH);

        var side = new JTabbedPane();
        side.addTab("Lernen", Theme.scroll(learn()));
        side.addTab("Wortproblem", wordProblem());
        side.addTab("Aufgaben", tasks);
        add(TheoryUi.withSidebar(left, side), BorderLayout.CENTER);
        examples.setSelectedIndex(0);
    }

    private JComponent learn() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Reguläre Ausdrücke", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Ein regulärer Ausdruck beschreibt eine Sprache kompakt:
                • ab  Verkettung: erst a, dann b
                • a|b  Auswahl: a oder b
                • a*  beliebig oft (auch 0-mal),  a+  mindestens einmal,  a?  optional
                • ( )  Gruppieren,  ε  das leere Wort

                Jeder reguläre Ausdruck lässt sich mit der Thompson-Konstruktion in einen NEA übersetzen: Jeder Operator wird ein kleines Bauteil, verbunden durch ε-Übergänge (siehe Bild).

                Experiment: Ändere den Ausdruck und beobachte, wie das Bild wächst. Teste ein Wort mit »Weiter«: Du siehst alle aktiven Zustände gleichzeitig. Dann im Reiter »Aufgaben« selbst Ausdrücke schreiben."""));
        return p;
    }

    private JComponent wordProblem() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(TheoryUi.info("Wortproblem: Gehört ein Wort zur Sprache? Ein Wort pro Zeile eingeben (leere Zeile = ε)."), BorderLayout.NORTH);
        words.setText("abb\nbabb\nab\n\naabb");
        var run = Theme.button("Alle testen", true);
        run.addActionListener(e -> testAll());
        var center = TheoryUi.split(JSplitPane.VERTICAL_SPLIT, Theme.scroll(words), Theme.scroll(verdicts), 0.5);
        p.add(center, BorderLayout.CENTER);
        p.add(TheoryUi.flow(run), BorderLayout.SOUTH);
        return p;
    }

    private void build() {
        try {
            nfa = Regex.parse(expression.getText()).toNfa();
            error.setForeground(Theme.MUTED);
            if (!error.getText().startsWith("Probier")) error.setText(nfa.states().size() + " Zustände, " + nfa.transitions().size() + " Übergänge.");
        } catch (IllegalArgumentException e) {
            nfa = null;
            error.setForeground(Theme.GOLD);
            error.setText("Fehler im Ausdruck: " + e.getMessage());
            canvas.setAutomaton(new Automaton());
        }
        if (nfa != null) {
            canvas.setAutomaton(nfa);
            if (!error.getText().startsWith("Probier")) { /* Zähler bleibt stehen */ }
        }
        rebuildTrace();
        testAll();
    }

    private void rebuildTrace() {
        trace = nfa == null ? List.of() : nfa.trace(word.getText().strip());
        timeline.reset(Math.max(0, trace.size() - 1));
    }

    private void showStep(int index) {
        if (nfa == null || index >= trace.size()) {
            status.setText("Kein gültiger Ausdruck.");
            return;
        }
        var step = trace.get(index);
        var used = new HashSet<Transition>();
        if (index > 0) {
            var before = trace.get(index - 1).active();
            for (Transition t : nfa.transitions()) {
                if (t.symbol() == step.read() && before.contains(t.from()) && step.active().contains(t.to())) used.add(t);
            }
        }
        canvas.setHighlight(step.active(), used);
        String w = word.getText().strip();
        String text = "Gelesen »" + w.substring(0, Math.min(index, w.length())) + "« · " + step.active().size() + " Zustände aktiv";
        if (index == trace.size() - 1) {
            boolean ok = step.active().stream().anyMatch(nfa.accepting()::contains);
            text += ok ? "  →  Wort gehört zur Sprache ✓" : "  →  Wort gehört nicht zur Sprache ✗";
            status.setForeground(ok ? Theme.GREEN : Theme.AMBER);
        } else {
            status.setForeground(Theme.TEXT);
        }
        status.setText(text);
    }

    private void testAll() {
        if (nfa == null) {
            verdicts.setText("");
            return;
        }
        var sb = new StringBuilder();
        for (String line : words.getText().split("\\R", -1)) {
            String w = line.strip();
            sb.append(w.isEmpty() ? "ε" : w).append("   ").append(nfa.accepts(w) ? "✓ gehört dazu" : "✗ gehört nicht dazu").append('\n');
        }
        verdicts.setText(sb.toString());
    }

    // ---------- Zugriff für Tests ----------
    JTextField expressionField() { return expression; }
    JTextField wordField() { return word; }
    JLabel statusLabel() { return status; }
    JLabel errorLabel() { return error; }
    JTextArea verdicts() { return verdicts; }
    Automaton nfa() { return nfa; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    void rebuild() { build(); }
    void refreshProgress() { tasks.refresh(); }
}
