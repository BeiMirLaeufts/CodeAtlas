package codeatlas.ui;

import codeatlas.theory.Automaton;
import codeatlas.theory.Automaton.SubsetResult;
import codeatlas.theory.Automaton.Transition;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.TheoryExamples;

import javax.swing.*;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Modul 1: Endliche Automaten bauen, simulieren, umwandeln. */
final class AutomatonPanel extends JPanel {
    private final AutomatonCanvas canvas = new AutomatonCanvas();
    private final AutomatonCanvas preview = new AutomatonCanvas();
    private final JTextField word = TheoryUi.field("", 14);
    private final JLabel status = Theme.label("Wähle ein Beispiel oder baue einen Automaten.", 14, true, Theme.TEXT);
    private final JLabel kind = Theme.label("", 12, false, Theme.MUTED);
    private final JTextArea model = TheoryUi.area(true, 12);
    private final JTextArea log = TheoryUi.area(false, 8);
    private final JLabel tip = Theme.label(" ", 12, false, Theme.GOLD);
    private final JComboBox<TheoryExamples.Example> examples = new JComboBox<>();
    private final TheoryUi.TimelineBar timeline;
    private final TheoryUi.TimelineBar subsetTimeline;
    private final TheoryUi.TaskPanel tasks;
    private final JTabbedPane side = new JTabbedPane();

    private Automaton automaton = new Automaton();
    private Automaton backup;
    private List<Automaton.Step> trace = List.of();
    private SubsetResult subset;
    private boolean syncing;

    AutomatonPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::showStep, 700);
        subsetTimeline = new TheoryUi.TimelineBar(this::showSubsetStep, 900);
        tasks = new TheoryUi.TaskPanel(Modul.AUTOMATEN, () -> automaton.toText(), progress, progressChanged);

        for (var e : TheoryExamples.forModule(Modul.AUTOMATEN)) examples.addItem(e);
        examples.setSelectedIndex(-1);
        examples.addActionListener(e -> {
            var example = (TheoryExamples.Example) examples.getSelectedItem();
            if (example != null) {
                load(Automaton.fromText(example.text()));
                word.setText(example.input());
                tip.setText("Probier aus: " + example.tip());
                rebuildSimulation();
            }
        });
        add(toolbar(), BorderLayout.NORTH);

        var left = new JPanel(new BorderLayout(0, 8));
        left.setOpaque(false);
        canvas.onChange(this::canvasChanged);
        left.add(TheoryUi.titled("Automat", canvas), BorderLayout.CENTER);
        left.add(simulationBar(), BorderLayout.SOUTH);

        side.addTab("Lernen", Theme.scroll(learnTab()));
        side.addTab("Umwandeln", constructionTab());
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
            load(new Automaton());
            word.setText("");
            rebuildSimulation();
        });
        var open = Theme.button("Laden…", false);
        open.addActionListener(e -> {
            String text = TheoryUi.load(this);
            if (text != null) importText(text);
        });
        var save = Theme.button("Speichern…", false);
        save.addActionListener(e -> TheoryUi.save(this, automaton.toText(), "automat.txt"));
        files.add(Theme.label("Beispiel:", 12, false, Theme.MUTED));
        files.add(examples);
        files.add(fresh);
        files.add(ExportImages.saveButton(() -> canvas, "automat"));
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
        word.getDocument().addDocumentListener((SimpleDocumentListener) this::rebuildSimulation);
        status.setAlignmentX(LEFT_ALIGNMENT);
        input.setAlignmentX(LEFT_ALIGNMENT);
        timeline.setAlignmentX(LEFT_ALIGNMENT);
        tip.setAlignmentX(LEFT_ALIGNMENT);
        box.add(input);
        box.add(timeline);
        box.add(Box.createVerticalStrut(4));
        box.add(status);
        box.add(tip);
        return box;
    }

    private JComponent learnTab() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Endliche Automaten", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Ein endlicher Automat liest ein Wort Zeichen für Zeichen und merkt sich nur seinen aktuellen Zustand. \
                Endet er in einem Endzustand (Doppelkreis), wird das Wort akzeptiert.

                So arbeitest du:
                1. Beispiel laden und ein Wort eingeben. Mit »Weiter« siehst du den aktiven Zustand wandern (gelb).
                2. Ändere den Automaten: Werkzeug »Zustand +« und in die Fläche klicken, »Übergang →« von Zustand zu Zustand ziehen und beschriften.
                3. Beim NEA sind oft mehrere Zustände gleichzeitig aktiv: Das Wort wird akzeptiert, wenn mindestens einer ein Endzustand ist.
                4. Reiter »Umwandeln«: NEA → DEA Schritt für Schritt, Minimierung.
                5. Reiter »Aufgaben«: Baue den Automaten selbst. Bei Fehlern bekommst du ein Gegenbeispiel.

                Tipp: Das Löschen-Werkzeug entfernt auch einen Übergang, wenn du auf seine Beschriftung klickst."""));
        return p;
    }

    private JComponent constructionTab() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        var start = Theme.button("NEA → DEA starten", true);
        start.addActionListener(e -> startSubset());
        var adopt = Theme.button("DEA übernehmen", false);
        adopt.addActionListener(e -> adoptSubset());
        var minimize = Theme.button("Minimieren", false);
        minimize.addActionListener(e -> minimize());
        var restore = Theme.button("Zurück zum Original", false);
        restore.addActionListener(e -> {
            if (backup != null) {
                load(backup);
                backup = null;
                rebuildSimulation();
            }
        });
        var buttons = new JPanel(new GridLayout(2, 2, 6, 6));
        buttons.setOpaque(false);
        buttons.add(start);
        buttons.add(adopt);
        buttons.add(minimize);
        buttons.add(restore);
        var top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(TheoryUi.info("Potenzmengenkonstruktion: Jede Menge gleichzeitig aktiver NEA-Zustände wird ein Zustand des DEA. Mit »Weiter« entsteht Zeile für Zeile der DEA."), BorderLayout.NORTH);
        top.add(buttons, BorderLayout.CENTER);
        top.add(subsetTimeline, BorderLayout.SOUTH);
        p.add(top, BorderLayout.NORTH);
        preview.setEditable(false);
        preview.setPreferredSize(new Dimension(300, 200));
        var center = TheoryUi.split(JSplitPane.VERTICAL_SPLIT, TheoryUi.titled("Entstehender DEA", preview), Theme.scroll(log), 0.6);
        p.add(center, BorderLayout.CENTER);
        subsetTimeline.reset(0);
        return p;
    }

    private JComponent modelTab() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(TheoryUi.info("Das Modell als Text. Du kannst es bearbeiten, speichern und an Mitschüler oder die Lehrkraft weitergeben. Zeilen: »q0 -a-> q1«, »Start: q0«, »Akzeptierend: q1«."), BorderLayout.NORTH);
        p.add(Theme.scroll(model), BorderLayout.CENTER);
        var apply = Theme.button("Text übernehmen", true);
        apply.addActionListener(e -> importText(model.getText()));
        p.add(TheoryUi.flow(apply), BorderLayout.SOUTH);
        return p;
    }

    // ---------- Modell ----------
    private void importText(String text) {
        try {
            load(Automaton.fromText(text));
            examples.setSelectedIndex(-1);
            rebuildSimulation();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, "Das Modell lässt sich nicht lesen:\n" + e.getMessage());
        }
    }

    void load(Automaton a) {
        automaton = a;
        canvas.setAutomaton(a);
        syncText();
        subset = null;
        subsetTimeline.reset(0);
        preview.setAutomaton(new Automaton());
        log.setText("");
    }

    private void syncText() {
        syncing = true;
        model.setText(automaton.toText());
        syncing = false;
        int n = automaton.states().size();
        kind.setText(n == 0 ? "" : "   " + (automaton.isDeterministic() ? "DEA" : "NEA") + " · " + n + " Zustände");
    }

    private void canvasChanged() {
        syncText();
        rebuildSimulation();
    }

    // ---------- Simulation ----------
    private void rebuildSimulation() {
        trace = automaton.states().isEmpty() ? List.of() : automaton.trace(word.getText().strip());
        timeline.reset(Math.max(0, trace.size() - 1));
    }

    private void showStep(int index) {
        if (trace.isEmpty() || index >= trace.size()) {
            status.setText("Noch kein Automat – wähle ein Beispiel.");
            canvas.setHighlight(Set.of(), Set.of());
            return;
        }
        var step = trace.get(index);
        var usedEdges = new HashSet<Transition>();
        if (index > 0) {
            var before = trace.get(index - 1).active();
            for (Transition t : automaton.transitions()) {
                if (t.symbol() == step.read() && before.contains(t.from()) && step.active().contains(t.to())) usedEdges.add(t);
            }
        }
        for (Transition t : automaton.transitions()) {
            if (t.symbol() == Automaton.EPS && step.active().contains(t.from()) && step.active().contains(t.to())) usedEdges.add(t);
        }
        canvas.setHighlight(step.active(), usedEdges);
        String w = word.getText().strip();
        String active = step.active().isEmpty() ? "∅ (kein Zustand aktiv – Sackgasse)" : Automaton.setName(step.active());
        String text = "Gelesen »" + w.substring(0, Math.min(index, w.length())) + "«"
                + (index < w.length() ? ", als Nächstes »" + w.charAt(index) + "«" : "") + " · aktiv: " + active;
        if (index == trace.size() - 1) {
            boolean ok = step.active().stream().anyMatch(automaton.accepting()::contains);
            text += ok ? "  →  akzeptiert ✓" : "  →  verworfen ✗";
            status.setForeground(ok ? Theme.GREEN : Theme.AMBER);
        } else {
            status.setForeground(Theme.TEXT);
        }
        status.setText(text);
    }

    // ---------- Umwandlungen ----------
    private void startSubset() {
        if (automaton.states().isEmpty()) return;
        subset = automaton.toDfa();
        log.setText("");
        subsetTimeline.reset(subset.steps().size());
        side.setSelectedIndex(1);
        showSubsetStep(0);
    }

    private void showSubsetStep(int index) {
        if (subset == null) return;
        var full = subset.dfa();
        var partial = new Automaton();
        var sb = new StringBuilder();
        String startName = Automaton.stateName(automaton.closure(Set.of(automaton.start())));
        partial.addState(startName);
        partial.setStart(startName);
        copy(full, partial, startName);
        sb.append("Startzustand = ε-Hülle({").append(automaton.start()).append("}) = ")
                .append(Automaton.setName(automaton.closure(Set.of(automaton.start())))).append('\n');
        for (int i = 0; i < index; i++) {
            var s = subset.steps().get(i);
            String from = Automaton.stateName(s.from());
            String to = Automaton.stateName(s.to());
            if (!partial.states().contains(to)) {
                partial.addState(to);
                copy(full, partial, to);
            }
            partial.addTransition(from, s.symbol(), to);
            sb.append(i + 1).append(". δ(").append(Automaton.setName(s.from())).append(", ").append(s.symbol()).append(") = ")
                    .append(Automaton.setName(s.moved()));
            if (automaton.hasEpsilon()) sb.append(" → mit ε-Hülle ").append(Automaton.setName(s.to()));
            sb.append(s.isNew() ? "   ← neuer DEA-Zustand\n" : "\n");
        }
        for (String st : partial.states()) partial.setAccepting(st, full.accepting().contains(st));
        if (index == subset.steps().size()) {
            sb.append("\nFertig: ").append(full.states().size()).append(" DEA-Zustände. Endzustände sind alle Mengen, die einen NEA-Endzustand enthalten. »DEA übernehmen« lädt ihn in den Editor.");
        }
        preview.setAutomaton(partial);
        log.setText(sb.toString());
        log.setCaretPosition(0);
    }

    private static void copy(Automaton full, Automaton partial, String state) {
        int[] p = full.position(state);
        if (p != null) partial.setPosition(state, p[0], p[1]);
    }

    private void adoptSubset() {
        if (subset == null) startSubset();
        if (subset == null) return;
        backup = automaton;
        load(subset.dfa());
        rebuildSimulation();
        tip.setText("Jetzt ein DEA mit " + automaton.states().size() + " Zuständen – gleiche Sprache. »Zurück zum Original« im Reiter Umwandeln.");
    }

    private void minimize() {
        if (automaton.states().isEmpty()) return;
        int before = automaton.states().size();
        var minimal = automaton.minimize();
        if (backup == null) backup = automaton;
        load(minimal);
        rebuildSimulation();
        log.setText("Minimierung (Zustände, die sich durch kein Wort unterscheiden lassen, werden zusammengelegt):\n"
                + before + " Zustände → " + minimal.states().size() + " Zustände.\nNeue Namen m0, m1, … bezeichnen Äquivalenzklassen.\nHinweis: Ein NEA wird zuvor in einen DEA umgewandelt; fehlende Übergänge führen dabei in einen Fehlerzustand (Falle), der mitgezählt werden kann.");
        tip.setText("Minimiert: " + before + " → " + minimal.states().size() + " Zustände. Teste dieselben Wörter noch einmal: gleiches Ergebnis.");
    }

    // ---------- Zugriff für Tests ----------
    Automaton automaton() { return automaton; }
    JTextField wordField() { return word; }
    JLabel statusLabel() { return status; }
    AutomatonCanvas canvas() { return canvas; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    void refreshProgress() { tasks.refresh(); }
    void selectTab(int i) { side.setSelectedIndex(i); }
    JButton findButton(String text) { return TheoryPane.findButton(this, text); }

    @FunctionalInterface
    interface SimpleDocumentListener extends javax.swing.event.DocumentListener {
        void changed();

        @Override
        default void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }

        @Override
        default void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }

        @Override
        default void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
    }
}
