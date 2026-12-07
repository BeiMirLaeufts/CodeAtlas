package codeatlas.ui;

import codeatlas.theory.Grammar;
import codeatlas.theory.Grammar.DerivationStep;
import codeatlas.theory.Grammar.Tree;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.TheoryExamples;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Modul 3: Kontextfreie Grammatiken, Ableitungen, Bäume, Mehrdeutigkeit, CYK. */
final class GrammarPanel extends JPanel {
    private final JTextArea rules = TheoryUi.area(true, 6);
    private final JTextField word = TheoryUi.field("", 16);
    private final TreeCanvas canvas = new TreeCanvas();
    private final JTextArea derivationText = TheoryUi.area(false, 6);
    private final JTextArea cykText = TheoryUi.area(false, 12);
    private final JLabel status = Theme.label("Grammatik und Wort eingeben, dann »Ableiten«.", 14, true, Theme.TEXT);
    private final JComboBox<TheoryExamples.Example> examples = new JComboBox<>();
    private final JToggleButton leftmost = TheoryUi.chip("Linksableitung");
    private final JToggleButton rightmost = TheoryUi.chip("Rechtsableitung");
    private final JToggleButton tree1 = TheoryUi.chip("Baum 1");
    private final JToggleButton tree2 = TheoryUi.chip("Baum 2");
    private final TheoryUi.TimelineBar timeline;
    private final TheoryUi.TaskPanel tasks;
    private final JTabbedPane side = new JTabbedPane();

    private Grammar grammar;
    private List<Tree> trees = List.of();
    private int selectedTree;
    private List<DerivationStep> steps = List.of();

    GrammarPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::showStep, 800);
        tasks = new TheoryUi.TaskPanel(Modul.GRAMMATIK, rules::getText, progress, progressChanged);

        for (var e : TheoryExamples.forModule(Modul.GRAMMATIK)) examples.addItem(e);
        examples.setSelectedIndex(-1);
        examples.addActionListener(e -> {
            var example = (TheoryExamples.Example) examples.getSelectedItem();
            if (example != null) {
                rules.setText(example.text());
                word.setText(example.input());
                derive();
                status.setText(status.getText() + "   Probier aus: " + example.tip());
            }
        });
        var group = new ButtonGroup();
        group.add(leftmost);
        group.add(rightmost);
        leftmost.setSelected(true);
        leftmost.addActionListener(e -> recomputeDerivation());
        rightmost.addActionListener(e -> recomputeDerivation());
        var treeGroup = new ButtonGroup();
        treeGroup.add(tree1);
        treeGroup.add(tree2);
        tree1.setSelected(true);
        tree1.addActionListener(e -> selectTree(0));
        tree2.addActionListener(e -> selectTree(1));
        tree1.setVisible(false);
        tree2.setVisible(false);

        var files = TheoryUi.flow(Theme.label("Beispiel:", 12, false, Theme.MUTED), examples);
        var open = Theme.button("Laden…", false);
        open.addActionListener(e -> {
            String text = TheoryUi.load(this);
            if (text != null) rules.setText(text);
        });
        var save = Theme.button("Speichern…", false);
        save.addActionListener(e -> TheoryUi.save(this, rules.getText(), "grammatik.txt"));
        files.add(open);
        files.add(save);
        add(files, BorderLayout.NORTH);

        var input = new JPanel(new BorderLayout(0, 4));
        input.setOpaque(false);
        input.add(TheoryUi.titled("Grammatik (S -> aSb | ε)", Theme.scroll(rules)), BorderLayout.CENTER);
        var controls = new JPanel(new GridLayout(0, 1, 0, 2));
        controls.setOpaque(false);
        var wordRow = TheoryUi.flow(Theme.label("Wort:", 13, true, Theme.TEXT), word);
        var derive = Theme.button("Ableiten", true);
        derive.addActionListener(e -> derive());
        word.addActionListener(e -> derive());
        var ambiguity = Theme.button("Mehrdeutigkeit prüfen", false);
        ambiguity.addActionListener(e -> checkAmbiguity());
        wordRow.add(derive);
        controls.add(wordRow);
        controls.add(TheoryUi.flow(ambiguity));
        var modes = TheoryUi.flow(leftmost, rightmost, tree1, tree2);
        var south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(controls, BorderLayout.NORTH);
        south.add(modes, BorderLayout.SOUTH);
        input.add(south, BorderLayout.SOUTH);
        input.setPreferredSize(new Dimension(340, 300));

        var middle = new JPanel(new BorderLayout(0, 6));
        middle.setOpaque(false);
        middle.add(TheoryUi.titled("Ableitungsbaum", canvas), BorderLayout.CENTER);
        var bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setBackground(Theme.PANEL);
        bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(6, 10, 6)));
        derivationText.setRows(5);
        bottom.add(timeline, BorderLayout.NORTH);
        bottom.add(Theme.scroll(derivationText), BorderLayout.CENTER);
        bottom.add(status, BorderLayout.SOUTH);
        bottom.setPreferredSize(new Dimension(300, 210));
        middle.add(bottom, BorderLayout.SOUTH);

        var left = TheoryUi.split(JSplitPane.HORIZONTAL_SPLIT, input, middle, 0.0);

        side.addTab("Lernen", Theme.scroll(learn()));
        side.addTab("CYK", cyk());
        side.addTab("Aufgaben", tasks);
        add(TheoryUi.withSidebar(left, side), BorderLayout.CENTER);
        examples.setSelectedIndex(0);
    }

    private JComponent learn() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Kontextfreie Grammatiken", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Eine Grammatik erzeugt Wörter durch Ersetzen. Großbuchstaben sind Nichtterminale (Platzhalter), alles andere sind Terminale. Das erste Nichtterminal ist das Startsymbol. Mit | trennst du Alternativen, ε ist das leere Wort.

                Experiment:
                1. Beispiel »aⁿbⁿ« laden und »Ableiten«. Mit »Weiter« wächst der Ableitungsbaum Schritt für Schritt; unten steht die Satzform.
                2. Wechsle zwischen Links- und Rechtsableitung: Der Baum bleibt gleich, nur die Reihenfolge der Ersetzungen ändert sich.
                3. Lade »Mehrdeutige Rechenausdrücke«, gib a+a*a ein: Es gibt zwei Bäume (Baum 1 / Baum 2). Das ist Mehrdeutigkeit. Vergleiche mit der eindeutigen Grammatik.
                4. Reiter »CYK«: Die Tabelle zeigt, welches Nichtterminal welches Teilwort erzeugt.
                5. Reiter »Aufgaben«: Schreibe eigene Grammatiken, du bekommst ein Gegenbeispiel bei Fehlern."""));
        return p;
    }

    private JComponent cyk() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(TheoryUi.info("CYK-Algorithmus (Cocke-Younger-Kasami): Die Grammatik wird in Chomsky-Normalform gebracht. Zeile k der Tabelle enthält, welche Nichtterminale die Teilwörter der Länge k erzeugen. Das Wort gehört zur Sprache, wenn das Startsymbol ganz oben steht."), BorderLayout.NORTH);
        p.add(Theme.scroll(cykText), BorderLayout.CENTER);
        var run = Theme.button("CYK für das Wort berechnen", true);
        run.addActionListener(e -> showCyk());
        p.add(TheoryUi.flow(run), BorderLayout.SOUTH);
        return p;
    }

    private boolean parseGrammar() {
        try {
            grammar = Grammar.parse(rules.getText());
            return true;
        } catch (IllegalArgumentException e) {
            grammar = null;
            status.setForeground(Theme.GOLD);
            status.setText("Fehler in der Grammatik: " + e.getMessage());
            return false;
        }
    }

    void derive() {
        if (!parseGrammar()) return;
        String w = word.getText().strip();
        trees = grammar.parses(w, 2);
        selectedTree = 0;
        tree1.setSelected(true);
        tree1.setVisible(trees.size() > 1);
        tree2.setVisible(trees.size() > 1);
        if (trees.isEmpty()) {
            canvas.show(null, Set.of());
            steps = List.of();
            timeline.reset(0);
            derivationText.setText("");
            status.setForeground(Theme.GOLD);
            status.setText("»" + w + "« ist aus " + grammar.start() + " nicht ableitbar. Der CYK-Reiter zeigt, wo es scheitert.");
            showCyk();
            return;
        }
        recomputeDerivation();
        showCyk();
    }

    private void selectTree(int index) {
        selectedTree = index;
        recomputeDerivation();
    }

    private void recomputeDerivation() {
        if (trees.isEmpty()) return;
        steps = Grammar.derivation(trees.get(selectedTree), leftmost.isSelected());
        timeline.reset(steps.size() - 1);
    }

    private void showStep(int index) {
        if (steps.isEmpty() || index >= steps.size()) return;
        var expanded = new HashSet<Tree>();
        var sb = new StringBuilder();
        for (int i = 0; i <= index; i++) {
            var step = steps.get(i);
            if (step.expanded() != null) expanded.add(step.expanded());
            sb.append(i == 0 ? "   " : "⇒ ").append(step.form());
            if (step.rule() != null) sb.append("      [").append(step.rule()).append("]");
            sb.append('\n');
        }
        canvas.show(trees.get(selectedTree), expanded);
        derivationText.setText(sb.toString());
        derivationText.setCaretPosition(derivationText.getDocument().getLength());
        String mode = leftmost.isSelected() ? "Linksableitung" : "Rechtsableitung";
        status.setForeground(Theme.TEXT);
        if (index == steps.size() - 1) {
            status.setForeground(Theme.MINT);
            status.setText("✓ " + mode + " fertig: " + steps.get(index).form()
                    + (trees.size() > 1 ? "  – ACHTUNG: es gibt mindestens 2 Bäume (mehrdeutig)." : ""));
        } else {
            status.setText(mode + ": Schritt " + index + " von " + (steps.size() - 1));
        }
    }

    private void checkAmbiguity() {
        if (!parseGrammar()) return;
        String found = grammar.findAmbiguousWord(6);
        if (found == null) {
            status.setForeground(Theme.TEXT);
            status.setText("Bis Länge 6 hat kein Wort zwei verschiedene Ableitungsbäume (das beweist noch keine Eindeutigkeit).");
            return;
        }
        word.setText(found);
        derive();
        status.setForeground(Theme.GOLD);
        status.setText("Mehrdeutig! Das Wort »" + found + "« hat zwei Ableitungsbäume – schalte zwischen Baum 1 und Baum 2 um.");
    }

    private void showCyk() {
        if (grammar == null && !parseGrammar()) return;
        String w = word.getText().strip();
        var cnf = grammar.toCnf();
        var result = grammar.cyk(w);
        var sb = new StringBuilder("Chomsky-Normalform (Start " + cnf.start() + "):\n");
        sb.append(cnf.toText()).append('\n');
        if (w.isEmpty()) {
            sb.append("Leeres Wort: akzeptiert genau dann, wenn ").append(cnf.start()).append(" → ε vorkommt: ")
                    .append(result.accepted() ? "ja ✓" : "nein ✗").append('\n');
        } else {
            sb.append("Tabelle für »").append(w).append("« (oben das ganze Wort):\n");
            var table = result.table();
            for (int len = table.size(); len >= 1; len--) {
                sb.append("Länge ").append(len).append(":  ");
                for (var cell : table.get(len - 1)) {
                    sb.append(String.format("%-14s", cell.isEmpty() ? "–" : String.join(",", cell)));
                }
                sb.append('\n');
            }
            sb.append("          ");
            for (String letter : result.word()) sb.append(String.format("%-14s", letter));
            sb.append("\n\n").append(result.accepted() ? "Startsymbol steht oben: Wort gehört zur Sprache ✓" : "Startsymbol fehlt oben: Wort gehört nicht zur Sprache ✗").append('\n');
        }
        cykText.setText(sb.toString());
        cykText.setCaretPosition(0);
    }

    // ---------- Zugriff für Tests ----------
    JTextArea rulesArea() { return rules; }
    JTextField wordField() { return word; }
    JLabel statusLabel() { return status; }
    JTextArea derivationText() { return derivationText; }
    JTextArea cykText() { return cykText; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    TreeCanvas treeCanvas() { return canvas; }
    int treeCount() { return trees.size(); }
    void ambiguity() { checkAmbiguity(); }
    void refreshProgress() { tasks.refresh(); }

    /** Zeichnet einen Ableitungsbaum; nur Knoten, deren Eltern schon ersetzt wurden, sind sichtbar. */
    static final class TreeCanvas extends JComponent {
        private Tree root;
        private Set<Tree> expanded = Set.of();
        int visibleNodes;

        void show(Tree root, Set<Tree> expanded) {
            this.root = root;
            this.expanded = expanded;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            visibleNodes = 0;
            if (root == null) {
                g.setColor(Theme.DIM);
                g.drawString("Noch kein Baum.", 18, 28);
                g.dispose();
                return;
            }
            var xs = new IdentityHashMap<Tree, Double>();
            var depths = new IdentityHashMap<Tree, Integer>();
            int[] leaf = {0};
            int[] maxDepth = {0};
            place(root, 0, leaf, xs, depths, maxDepth);
            double w = Math.max(1, leaf[0]);
            double stepX = Math.min(60, (getWidth() - 40) / w);
            double stepY = Math.min(64, (getHeight() - 50) / Math.max(1, maxDepth[0]));
            double r = Math.max(10, Math.min(19, Math.min(stepX, stepY) * 0.42));
            double offsetX = (getWidth() - (w - 1) * stepX) / 2;
            draw(g, root, true, xs, depths, stepX, stepY, offsetX, 28, r);
            g.dispose();
        }

        private void place(Tree t, int depth, int[] leaf, Map<Tree, Double> xs, Map<Tree, Integer> depths, int[] maxDepth) {
            depths.put(t, depth);
            maxDepth[0] = Math.max(maxDepth[0], depth);
            if (t.kids.isEmpty()) {
                xs.put(t, (double) leaf[0]++);
                return;
            }
            double sum = 0;
            for (Tree k : t.kids) {
                place(k, depth + 1, leaf, xs, depths, maxDepth);
                sum += xs.get(k);
            }
            xs.put(t, sum / t.kids.size());
        }

        private void draw(Graphics2D g, Tree t, boolean visible, Map<Tree, Double> xs, Map<Tree, Integer> depths,
                          double stepX, double stepY, double offsetX, double top, double r) {
            if (!visible) return;
            visibleNodes++;
            double x = offsetX + xs.get(t) * stepX;
            double y = top + depths.get(t) * stepY;
            boolean open = expanded.contains(t);
            for (Tree k : t.kids) {
                if (!open) break;
                double kx = offsetX + xs.get(k) * stepX;
                double ky = top + depths.get(k) * stepY;
                g.setColor(Theme.EDGE);
                g.setStroke(new BasicStroke(1.8f));
                g.draw(new java.awt.geom.Line2D.Double(x, y, kx, ky));
            }
            for (Tree k : t.kids) draw(g, k, open, xs, depths, stepX, stepY, offsetX, top, r);
            var circle = new java.awt.geom.Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
            g.setColor(t.nonterminal ? (open ? Theme.GREEN_SURFACE : Theme.GOLD_SURFACE) : Theme.SURFACE);
            g.fill(circle);
            g.setColor(t.nonterminal ? (open ? Theme.MINT : Theme.GOLD) : Theme.BLUE);
            g.setStroke(new BasicStroke(2f));
            g.draw(circle);
            g.setColor(Theme.TEXT);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.max(11, r * 0.95)));
            var fm = g.getFontMetrics();
            g.drawString(t.symbol, (float) (x - fm.stringWidth(t.symbol) / 2.0), (float) (y + fm.getAscent() / 2.0 - 2));
        }
    }
}
