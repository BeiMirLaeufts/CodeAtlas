package codeatlas.ui;

import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.TheoryExamples;
import codeatlas.theory.TuringMachine;
import codeatlas.theory.TuringMachine.Config;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

/** Modul 4: Turingmaschinen mit Band, Kopf, Übergangstabelle und Zeitleiste. */
final class TuringPanel extends JPanel {
    private final JTextArea program = TheoryUi.area(true, 14);
    private final JTextField input = TheoryUi.field("", 16);
    private final TapeCanvas tape = new TapeCanvas();
    private final JLabel status = Theme.label("Beispiel laden und »Starten«.", 14, true, Theme.TEXT);
    private final JLabel ruleLabel = Theme.label(" ", 13, false, Theme.GOLD);
    private final JLabel error = Theme.label(" ", 12, false, Theme.GOLD);
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Zustand", "liest", "→ Zustand", "schreibt", "Kopf"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);
    private final JComboBox<TheoryExamples.Example> examples = new JComboBox<>();
    private final TheoryUi.TimelineBar timeline;
    private final TheoryUi.TaskPanel tasks;

    private TuringMachine machine;
    private TuringMachine.Run run;

    TuringPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::showStep, 350);
        tasks = new TheoryUi.TaskPanel(Modul.TURING, program::getText, progress, progressChanged);
        table.setBackground(Theme.SURFACE);
        table.setForeground(Theme.TEXT);
        table.setGridColor(Theme.EDGE);
        table.setSelectionBackground(Theme.GOLD_SURFACE);
        table.setSelectionForeground(Theme.GOLD);
        table.setFont(Theme.MONO);
        table.getTableHeader().setBackground(Theme.PANEL);
        table.getTableHeader().setForeground(Theme.MUTED);

        for (var e : TheoryExamples.forModule(Modul.TURING)) examples.addItem(e);
        examples.setSelectedIndex(-1);
        examples.addActionListener(e -> {
            var example = (TheoryExamples.Example) examples.getSelectedItem();
            if (example != null) {
                program.setText(example.text());
                input.setText(example.input());
                start();
                error.setForeground(Theme.MUTED);
                error.setText("Probier aus: " + example.tip());
            }
        });
        var top = TheoryUi.flow(Theme.label("Beispiel:", 12, false, Theme.MUTED), examples);
        var open = Theme.button("Laden…", false);
        open.addActionListener(e -> {
            String text = TheoryUi.load(this);
            if (text != null) {
                program.setText(text);
                start();
            }
        });
        var save = Theme.button("Speichern…", false);
        save.addActionListener(e -> TheoryUi.save(this, program.getText(), "turingmaschine.txt"));
        top.add(open);
        top.add(save);
        var north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(top, BorderLayout.CENTER);
        north.add(error, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        var editor = new JPanel(new BorderLayout(0, 4));
        editor.setOpaque(false);
        editor.add(TheoryUi.titled("Maschine (q0 a -> q1 b R)", Theme.scroll(program)), BorderLayout.CENTER);
        var startButton = Theme.button("Starten", true);
        startButton.addActionListener(e -> start());
        input.addActionListener(e -> start());
        editor.add(TheoryUi.flow(Theme.label("Band:", 13, true, Theme.TEXT), input, startButton), BorderLayout.SOUTH);
        editor.setPreferredSize(new Dimension(330, 300));

        var center = new JPanel(new BorderLayout(0, 6));
        center.setOpaque(false);
        center.add(TheoryUi.titled("Band und Kopf", tape), BorderLayout.CENTER);
        var bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setBackground(Theme.PANEL);
        bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(6, 10, 6)));
        timeline.setAlignmentX(LEFT_ALIGNMENT);
        ruleLabel.setAlignmentX(LEFT_ALIGNMENT);
        status.setAlignmentX(LEFT_ALIGNMENT);
        bottom.add(timeline);
        bottom.add(ruleLabel);
        bottom.add(status);
        center.add(bottom, BorderLayout.SOUTH);

        var left = TheoryUi.split(JSplitPane.HORIZONTAL_SPLIT, editor, center, 0.0);

        var side = new JTabbedPane();
        side.addTab("Lernen", Theme.scroll(learn()));
        side.addTab("Tabelle", Theme.scroll(table));
        side.addTab("Aufgaben", tasks);
        add(TheoryUi.withSidebar(left, side), BorderLayout.CENTER);
        examples.setSelectedIndex(0);
    }

    private JComponent learn() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Turingmaschinen", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Eine Turingmaschine hat ein Band mit Zellen, einen Kopf und endlich viele Zustände. In jedem Schritt: Zeichen unter dem Kopf lesen, ein Zeichen schreiben, den Kopf um eine Zelle bewegen (L, R oder N) und in den Folgezustand wechseln.

                Regelformat: »q0 1 -> q1 0 R« bedeutet: Im Zustand q0 und beim Lesen von 1 schreibe 0, gehe nach rechts und wechsle nach q1. Das Blank ist _.
                Die Maschine hält im Endzustand (Zeile »Ende:«) oder bleibt stehen, wenn keine Regel passt. Bei Wortproblemen bedeutet Endzustand: akzeptiert.

                Experiment:
                1. Lade den Binärzähler, gib 111 ein und starte. Verfolge den Übertrag mit »Weiter« und der markierten Regel im Reiter »Tabelle«.
                2. Lade den Palindrom-Erkenner: abba hält im Endzustand, ab nicht.
                3. Ändere eine Regel und starte neu: Was geht kaputt?
                4. Reiter »Aufgaben«: Baue eigene Maschinen, getestet an allen kurzen Eingaben."""));
        return p;
    }

    void start() {
        try {
            machine = TuringMachine.fromText(program.getText());
        } catch (IllegalArgumentException e) {
            machine = null;
            run = null;
            error.setForeground(Theme.GOLD);
            error.setText("Fehler: " + e.getMessage());
            timeline.reset(0);
            tape.show(null, null);
            status.setText("Die Maschine lässt sich nicht lesen.");
            return;
        }
        error.setText(" ");
        tableModel.setRowCount(0);
        for (var r : machine.rules()) {
            tableModel.addRow(new Object[]{r.state(), r.read(), r.next(), r.write(), r.move()});
        }
        run = machine.run(input.getText().strip(), 2000);
        timeline.reset(run.configs().size() - 1);
    }

    private void showStep(int index) {
        if (run == null || index >= run.configs().size()) return;
        Config c = run.configs().get(index);
        tape.show(c, machine);
        table.clearSelection();
        if (c.applied() != null) {
            int row = machine.rules().indexOf(c.applied());
            if (row >= 0) table.setRowSelectionInterval(row, row);
            ruleLabel.setText("Zuletzt angewendet: " + c.applied());
        } else {
            ruleLabel.setText("Startkonfiguration");
        }
        if (index == run.configs().size() - 1) {
            switch (run.status()) {
                case ENDZUSTAND -> {
                    status.setForeground(Theme.MINT);
                    status.setText("✓ Endzustand " + c.state() + " nach " + c.step() + " Schritten. Bandinhalt: »" + run.output() + "«");
                }
                case KEIN_UEBERGANG -> {
                    status.setForeground(Theme.GOLD);
                    status.setText("✗ Kein Übergang für Zustand " + c.state() + " und »" + c.tape().charAt(c.head())
                            + "« – die Maschine bleibt stehen (nicht akzeptiert) nach " + c.step() + " Schritten.");
                }
                case SCHRITTLIMIT -> {
                    status.setForeground(Theme.GOLD);
                    status.setText("Abgebrochen nach 2000 Schritten – läuft die Maschine endlos? (Halteproblem!)");
                }
            }
        } else {
            status.setForeground(Theme.TEXT);
            status.setText("Zustand " + c.state() + " · Schritt " + c.step());
        }
    }

    // ---------- Zugriff für Tests ----------
    JTextArea programArea() { return program; }
    JTextField inputField() { return input; }
    JLabel statusLabel() { return status; }
    TuringMachine.Run currentRun() { return run; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    JTable table() { return table; }
    void refreshProgress() { tasks.refresh(); }

    /** Bandstreifen mit Kopfmarke. */
    static final class TapeCanvas extends JComponent {
        private Config config;
        private TuringMachine machine;

        TapeCanvas() { setPreferredSize(new Dimension(400, 170)); }

        void show(Config config, TuringMachine machine) {
            this.config = config;
            this.machine = machine;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (config == null) {
                g.dispose();
                return;
            }
            int cell = Math.max(26, Math.min(46, getWidth() / 15));
            int visible = Math.max(5, getWidth() / cell);
            int first = config.head() - visible / 2;
            int y = getHeight() / 2 - cell / 2 + 10;
            for (int i = 0; i < visible; i++) {
                int pos = first + i;
                int x = (getWidth() - visible * cell) / 2 + i * cell;
                char symbol = pos >= 0 && pos < config.tape().length() ? config.tape().charAt(pos) : TuringMachine.BLANK;
                boolean head = pos == config.head();
                g.setColor(head ? Theme.GOLD_SURFACE : Theme.SURFACE);
                g.fillRect(x, y, cell, cell);
                g.setColor(head ? Theme.GOLD : Theme.EDGE);
                g.setStroke(new BasicStroke(head ? 3f : 1.5f));
                g.drawRect(x, y, cell, cell);
                g.setColor(symbol == TuringMachine.BLANK ? Theme.DIM : Theme.TEXT);
                g.setFont(new Font(Font.MONOSPACED, Font.BOLD, cell / 2 + 4));
                var fm = g.getFontMetrics();
                String s = String.valueOf(symbol);
                g.drawString(s, x + (cell - fm.stringWidth(s)) / 2, y + (cell + fm.getAscent()) / 2 - 3);
                if (head) {
                    int cx = x + cell / 2;
                    var triangle = new Polygon(new int[]{cx - 10, cx + 10, cx}, new int[]{y - 26, y - 26, y - 8}, 3);
                    g.setColor(Theme.GOLD);
                    g.fill(triangle);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
                    String state = config.state() + (machine != null && machine.ends().contains(config.state()) ? " (Ende)" : "");
                    g.drawString(state, cx - g.getFontMetrics().stringWidth(state) / 2, y - 32);
                }
            }
            g.dispose();
        }
    }
}
