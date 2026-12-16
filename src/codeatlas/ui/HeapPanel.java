package codeatlas.ui;

import codeatlas.model.BinaryHeap;
import codeatlas.model.BinaryHeap.Step;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/** Kleines Heap-Werkzeug: Baum und Array nebeneinander, Einfügen (hochsickern), Entnehmen (versickern), Heapsort. */
final class HeapPanel extends JPanel {
    private final BinaryHeap heap = new BinaryHeap(true);
    private final JTextField values = TheoryUi.field("", 16);
    private final JRadioButton maxHeap = new JRadioButton("Max-Heap", true);
    private final JRadioButton minHeap = new JRadioButton("Min-Heap");
    private final JButton remove = Theme.compactButton("Maximum entfernen", false);
    private final JLabel status = Theme.label(" ", 13, true, Theme.TEXT);
    private final JLabel info = Theme.label(" ", 12, false, Theme.MUTED);
    private final View view = new View();
    private final TheoryUi.TimelineBar timeline;
    private final Random random = new Random();
    private final Predicate<String> codeSink;
    private List<Step> steps = List.of();
    private int[] lastSorted;

    HeapPanel(Predicate<String> codeSink) {
        super(new BorderLayout(0, 8));
        this.codeSink = codeSink;
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        timeline = new TheoryUi.TimelineBar(this::show, 700);

        var kind = new ButtonGroup();
        for (var r : List.of(maxHeap, minHeap)) {
            r.setOpaque(false);
            r.setForeground(Theme.TEXT);
            kind.add(r);
            r.addActionListener(e -> switchKind());
        }
        values.setToolTipText("Eine oder mehrere ganze Zahlen, z. B. 40 10 70 30 90");
        values.addActionListener(e -> insertValues());
        var tools = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 8, 4));
        tools.setOpaque(false);
        tools.add(maxHeap);
        tools.add(minHeap);
        tools.add(Theme.label("Zahlen:", 13, true, Theme.TEXT));
        tools.add(values);
        tools.add(button("Einfügen", this::insertValues));
        remove.addActionListener(e -> removeTop());
        tools.add(remove);
        tools.add(button("Heapsort", this::heapsort));
        tools.add(button("Zufällig", this::randomHeap));
        tools.add(button("Leeren", this::clear));
        var code = button("Als Java-Code übernehmen", this::transferCode);
        code.setToolTipText("Erzeugt ein Heapsort-Programm mit den aktuellen Werten.");
        tools.add(code);
        add(tools, BorderLayout.NORTH);

        var card = Theme.card();
        card.add(view);
        add(card, BorderLayout.CENTER);

        var south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.setOpaque(false);
        for (JComponent c : List.of(timeline, status, info)) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            south.add(c);
        }
        add(south, BorderLayout.SOUTH);
        info.setText("Heap-Eigenschaft: Jeder Elternknoten ist " + "größer oder gleich seinen Kindern (Max-Heap). "
                + "Im Array stehen die Kinder von Index i bei 2i+1 und 2i+2, der Elternknoten bei (i−1)/2.");
        setSteps(List.of(), "Zahlen eintippen und »Einfügen« – oder »Zufällig«.");
    }

    private JButton button(String title, Runnable action) {
        var b = Theme.compactButton(title, false);
        b.setFocusable(false);
        b.addActionListener(e -> action.run());
        return b;
    }

    private List<Integer> parse() {
        String raw = values.getText().strip();
        if (raw.isEmpty()) throw new IllegalArgumentException("Bitte Zahlen eintippen, z. B. 40 10 70 30 90.");
        var out = new ArrayList<Integer>();
        for (String t : raw.split("[,;\\s]+")) {
            try {
                out.add(Integer.parseInt(t));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("„" + t + "“ ist keine ganze Zahl.");
            }
        }
        return out;
    }

    private void setSteps(List<Step> list, String message) {
        steps = list;
        timeline.reset(Math.max(0, list.size() - 1));
        if (list.isEmpty()) {
            status.setForeground(Theme.TEXT);
            status.setText(message);
        }
        remove.setText(heap.isMax() ? "Maximum entfernen" : "Minimum entfernen");
    }

    private void warn(String message) {
        status.setForeground(Theme.GOLD);
        status.setText(message);
    }

    void insertValues() {
        try {
            var all = new ArrayList<Step>();
            for (int v : parse()) all.addAll(heap.insert(v));
            lastSorted = null;
            values.setText("");
            setSteps(all, "");
        } catch (IllegalArgumentException e) {
            warn(e.getMessage());
        }
    }

    void removeTop() {
        if (heap.isEmpty()) {
            warn("Der Heap ist leer.");
            return;
        }
        lastSorted = null;
        setSteps(heap.removeTop(), "");
    }

    void heapsort() {
        int[] input;
        if (!values.getText().isBlank()) {
            try {
                input = parse().stream().mapToInt(Integer::intValue).toArray();
            } catch (IllegalArgumentException e) {
                warn(e.getMessage());
                return;
            }
        } else {
            input = heap.array();
        }
        if (input.length == 0) {
            warn("Erst Zahlen eintippen oder einfügen – Heapsort sortiert die Zahlen im Feld oder das Heap-Array.");
            return;
        }
        if (input.length > BinaryHeap.MAX) {
            warn("Höchstens " + BinaryHeap.MAX + " Zahlen.");
            return;
        }
        lastSorted = input;
        setSteps(BinaryHeap.heapsort(input, heap.isMax()), "");
    }

    void randomHeap() {
        heap.clear();
        var all = new ArrayList<Step>();
        for (int i = 0; i < 9; i++) all.addAll(heap.insert(1 + random.nextInt(99)));
        lastSorted = null;
        setSteps(all, "");
        timeline.go(timeline.last());
    }

    void clear() {
        heap.clear();
        lastSorted = null;
        setSteps(List.of(), "Heap geleert.");
        view.repaint();
    }

    private void switchKind() {
        boolean max = maxHeap.isSelected();
        var list = heap.setMax(max);
        info.setText("Heap-Eigenschaft: Jeder Elternknoten ist " + (max ? "größer" : "kleiner") + " oder gleich seinen Kindern ("
                + heap.kind() + "). Im Array stehen die Kinder von Index i bei 2i+1 und 2i+2, der Elternknoten bei (i−1)/2.");
        lastSorted = null;
        setSteps(list, "Jetzt " + heap.kind() + ".");
        if (list.isEmpty()) view.repaint();
    }

    void transferCode() {
        int[] v = lastSorted != null ? lastSorted : heap.array();
        if (v.length == 0) {
            warn("Erst Zahlen einfügen.");
            return;
        }
        if (codeSink == null) {
            warn("Hier lässt sich kein Code übernehmen.");
            return;
        }
        if (codeSink.test(BinaryHeap.javaCode(v))) {
            status.setForeground(Theme.TEXT);
            status.setText("Heapsort-Programm übernommen. Dialog schließen und Schritt für Schritt ausführen.");
        } else {
            status.setText("Code nicht ersetzt.");
        }
    }

    private void show(int index) {
        view.repaint();
        if (steps.isEmpty() || index >= steps.size()) return;
        var s = steps.get(index);
        status.setForeground(index == steps.size() - 1 ? Theme.GREEN : Theme.TEXT);
        status.setText((index + 1) + "/" + steps.size() + ": " + s.text());
    }

    /** Aktuell gezeigter Schritt oder null (dann der Heap selbst). */
    private Step current() {
        if (steps.isEmpty()) return null;
        return steps.get(Math.min(timeline.index(), steps.size() - 1));
    }

    /** Baum oben, Array unten. */
    final class View extends JComponent {
        View() {
            setPreferredSize(new Dimension(640, 380));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            Step s = current();
            int[] a = s == null ? heap.array() : s.array();
            int size = s == null ? a.length : s.heapSize();
            int hi = s == null ? -1 : s.a();
            int hj = s == null ? -1 : s.b();
            if (a.length == 0) {
                g.setColor(Theme.MUTED);
                g.setFont(Theme.sans(Font.PLAIN, 14));
                g.drawString("Leerer Heap. Oben Zahlen eintippen und Enter drücken.", 20, 34);
                g.dispose();
                return;
            }
            int arrayTop = getHeight() - Theme.scaled(70);
            int levels = 32 - Integer.numberOfLeadingZeros(a.length);
            double radius = Math.max(11, Math.min(20, (arrayTop - 30) / (levels * 3.2)));
            var points = new Point2D[a.length];
            for (int i = 0; i < a.length; i++) {
                int level = 31 - Integer.numberOfLeadingZeros(i + 1);
                int first = (1 << level) - 1;
                double slots = 1 << level;
                double x = 20 + (getWidth() - 40) * ((i - first) + 0.5) / slots;
                double y = 30 + (arrayTop - 95) * (levels == 1 ? 0 : (double) level / (levels - 1));
                points[i] = new Point2D.Double(x, y);
            }
            for (int i = 1; i < a.length; i++) {
                int p = (i - 1) / 2;
                boolean inHeap = i < size;
                boolean active = (i == hi && p == hj) || (i == hj && p == hi);
                GraphPainter.edge(g, points[p], points[i], radius, 0, active ? Theme.GOLD : inHeap ? Theme.edgeLine() : Theme.EDGE,
                        active ? 3f : inHeap ? 2f : 1f, false, null);
            }
            for (int i = 0; i < a.length; i++) {
                boolean mark = i == hi || i == hj;
                boolean sorted = i >= size;
                GraphPainter.node(g, points[i], radius, Integer.toString(a[i]),
                        mark ? Theme.GOLD_SURFACE : sorted ? Theme.PANEL : Theme.SURFACE,
                        mark ? Theme.GOLD : sorted ? Theme.MINT : i == 0 ? Theme.BLUE : Theme.DIM, mark ? 3f : 1.5f);
            }
            // Array
            int cell = Math.max(24, Math.min(Theme.scaled(44), (getWidth() - 40) / Math.max(1, a.length)));
            int x0 = (getWidth() - cell * a.length) / 2;
            g.setFont(Theme.sans(Font.BOLD, 14));
            var fm = g.getFontMetrics();
            for (int i = 0; i < a.length; i++) {
                boolean mark = i == hi || i == hj;
                boolean sorted = i >= size;
                int x = x0 + i * cell;
                g.setColor(mark ? Theme.GOLD_SURFACE : sorted ? Theme.PANEL : Theme.SURFACE);
                g.fillRect(x, arrayTop, cell, 30);
                g.setColor(mark ? Theme.GOLD : sorted ? Theme.MINT : Theme.EDGE);
                g.drawRect(x, arrayTop, cell, 30);
                g.setColor(sorted && !mark ? Theme.MINT : Theme.TEXT);
                String v = Integer.toString(a[i]);
                g.drawString(v, x + (cell - fm.stringWidth(v)) / 2f, arrayTop + 21);
            }
            g.setFont(Theme.sans(Font.PLAIN, 11));
            var small = g.getFontMetrics();
            g.setColor(Theme.MUTED);
            for (int i = 0; i < a.length; i++) {
                String t = Integer.toString(i);
                g.drawString(t, x0 + i * cell + (cell - small.stringWidth(t)) / 2f, arrayTop + 44);
            }
            g.drawString("Index", Math.max(2, x0 - small.stringWidth("Index") - 6), arrayTop + 44);
            if (size < a.length) {
                g.setColor(Theme.MINT);
                g.drawString("sortiert →", x0 + size * cell, arrayTop - 6);
            }
            g.dispose();
        }
    }

    // ---------- Zugriff für Tests ----------
    BinaryHeap heap() { return heap; }
    JTextField valueField() { return values; }
    TheoryUi.TimelineBar timeline() { return timeline; }
    String statusText() { return status.getText(); }
    List<Step> steps() { return steps; }
    void useMin() { minHeap.setSelected(true); switchKind(); }

    /** Öffnet das Werkzeug als Dialog. */
    static void open(Component parent, Predicate<String> codeSink) {
        var panel = new HeapPanel(codeSink);
        var owner = SwingUtilities.getWindowAncestor(parent);
        var dialog = new JDialog(owner, "Heap: einfügen, entfernen, Heapsort", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setContentPane(panel);
        dialog.setSize(Theme.scaled(860), Theme.scaled(620));
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
    }
}
