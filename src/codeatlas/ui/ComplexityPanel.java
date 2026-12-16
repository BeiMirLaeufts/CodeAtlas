package codeatlas.ui;

import codeatlas.theory.Complexity;
import codeatlas.theory.Complexity.Algo;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Modul 5: Laufzeitwachstum messen und Grenzen der Berechenbarkeit. */
final class ComplexityPanel extends JPanel {
    /** Kurvenfarben der Komplexitätsklassen; folgen dem Design (hell/dunkel), daher nie zwischenspeichern. */
    private static Color curveColor(int index) {
        int[] dark = {0xD9A441, 0xDD8450, 0x8FB06A, 0xE27A6A, 0xE6D3A3, 0xC79A6B, 0xA9A04E};
        int[] bright = {0x7A5200, 0xA2491F, 0x3F6B24, 0xA63A2E, 0x5A4A3A, 0x7A4A2A, 0x5E5F14};
        return new Color((Theme.isLight() ? bright : dark)[index % dark.length]);
    }

    private final Map<Algo, JCheckBox> boxes = new EnumMap<>(Algo.class);
    private final Map<Algo, Map<Integer, Long>> cache = new EnumMap<>(Algo.class);
    private final JSlider range = new JSlider(8, 200, 24);
    private final JCheckBox log = new JCheckBox("logarithmische Achse", true);
    private final Chart chart = new Chart();
    private final JLabel rangeLabel = Theme.label("", 12, false, Theme.MUTED);
    private final JComboBox<Algo> algoChoice = new JComboBox<>(Algo.values());
    private final JTextField nField = TheoryUi.field("1000", 8);
    private final JTextArea measurement = TheoryUi.area(false, 12);
    private final JTextField collatzField = TheoryUi.field("27", 8);
    private final JLabel collatzResult = Theme.label(" ", 13, true, Theme.GOLD);
    private final JTextArea haltText = TheoryUi.info("");
    private final TheoryUi.TimelineBar haltTimeline;
    private final TheoryUi.TaskPanel tasks;

    private static final String[] HALT_STEPS = {
            "1. Die Frage: Gibt es ein Programm HÄLT(p, x), das für jedes Programm p und jede Eingabe x immer richtig antwortet, ob p bei x irgendwann anhält? Das wäre praktisch: Endlosschleifen würde man vorher erkennen.",
            "2. Warum ist das schwer? Einfach ausprobieren hilft nicht: Läuft p nach einer Stunde noch, weißt du nicht, ob es gleich endet oder nie. Probiere die Collatz-Folge rechts: Niemand weiß, ob sie für jede Startzahl endet.",
            "3. Angenommen, HÄLT existiert. Wir bauen daraus das Programm GEGENTEIL(p): Es fragt HÄLT(p, p). Antwortet HÄLT »ja, hält«, dann geht GEGENTEIL in eine Endlosschleife. Antwortet HÄLT »nein«, dann hält GEGENTEIL sofort an.",
            "4. Jetzt füttern wir GEGENTEIL mit sich selbst: GEGENTEIL(GEGENTEIL). Hält es? Wenn ja, sagt HÄLT »ja«, also läuft es endlos. Wenn nein, sagt HÄLT »nein«, also hält es an. Beides ist ein Widerspruch.",
            "5. Der Widerspruch zeigt: HÄLT kann nicht existieren. Das Halteproblem ist unentscheidbar (Alan Turing, 1936). Die Beweismethode heißt Diagonalisierung.",
            "6. Folgen: Kein Programm kann für beliebigen Code alle Fehler oder Endlosschleifen finden. Das gilt auch für viele andere Fragen über Programme (Satz von Rice). Für einzelne Programme oder Einschränkungen (z. B. nur Automaten) ist vieles dennoch entscheidbar."};

    ComplexityPanel(Progress progress, Runnable progressChanged) {
        super(new BorderLayout(0, 8));
        setBackground(Theme.BG);
        setBorder(Theme.padding(10, 12, 10));
        tasks = new TheoryUi.TaskPanel(Modul.KOMPLEXITAET, () -> "", progress, progressChanged);
        haltTimeline = new TheoryUi.TimelineBar(i -> haltText.setText(HALT_STEPS[i]), 5000);
        haltTimeline.reset(HALT_STEPS.length - 1);

        var checks = new JPanel(new GridLayout(0, 2, 8, 0));
        checks.setOpaque(false);
        int i = 0;
        for (Algo algo : Algo.values()) {
            int colorIndex = i++;
            var box = new JCheckBox(algo.label + "  " + algo.landau, algo == Algo.LINEAR || algo == Algo.MERGE || algo == Algo.BUBBLE || algo == Algo.SUBSETS) {
                @Override
                public Color getForeground() {
                    return curveColor(colorIndex);
                }
            };
            box.setOpaque(false);
            box.setFont(Theme.sans(Font.BOLD, 12));
            box.addActionListener(e -> chart.repaint());
            boxes.put(algo, box);
            checks.add(box);
        }
        range.setOpaque(false);
        range.addChangeListener(e -> {
            rangeLabel.setText("n bis " + range.getValue());
            chart.repaint();
        });
        rangeLabel.setText("n bis " + range.getValue());
        log.setOpaque(false);
        log.setForeground(Theme.TEXT);
        log.addActionListener(e -> chart.repaint());
        var controls = new JPanel(new BorderLayout(8, 0));
        controls.setOpaque(false);
        controls.add(TheoryUi.flow(Theme.label("Größe n:", 13, true, Theme.TEXT), rangeLabel), BorderLayout.WEST);
        controls.add(range, BorderLayout.CENTER);
        controls.add(log, BorderLayout.EAST);
        var top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(checks, BorderLayout.CENTER);
        top.add(controls, BorderLayout.SOUTH);
        var left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);
        left.add(top, BorderLayout.NORTH);
        left.add(TheoryUi.titled("Gezählte Operationen in Abhängigkeit von n", chart), BorderLayout.CENTER);

        var side = new JTabbedPane();
        side.addTab("Lernen", Theme.scroll(learn()));
        side.addTab("Messen", measure());
        side.addTab("Halteproblem", halting());
        side.addTab("Aufgaben", tasks);
        add(TheoryUi.withSidebar(left, side), BorderLayout.CENTER);
        measure(100);
    }

    private JComponent learn() {
        var p = TheoryUi.vertical();
        p.add(Theme.label("Komplexität", 16, true, Theme.TEXT));
        p.add(TheoryUi.info("""
                Wie viel Arbeit braucht ein Algorithmus, wenn die Eingabe n wächst? Hier wird sie nicht geschätzt, sondern gezählt: Die Algorithmen laufen wirklich, ein Zähler erfasst Vergleiche bzw. Schleifendurchläufe.

                Experiment:
                1. Schalte im Diagramm nur »Lineare Suche« und »Bubblesort« ein und ziehe n hoch. Wie verhalten sich die Kurven?
                2. Schalte »Alle Teilmengen« zu und stelle die Achse auf linear: Die Kurve schießt senkrecht nach oben, alle anderen kleben am Boden. Das ist exponentielles Wachstum.
                3. Reiter »Messen«: Der Verdopplungsfaktor verrät die Klasse: ≈2 linear, ≈4 quadratisch, ≈8 kubisch, riesig exponentiell.
                4. Reiter »Halteproblem«: Es gibt Fragen, die gar kein Algorithmus beantworten kann.
                5. Reiter »Aufgaben«: Zähle selbst nach."""));
        return p;
    }

    private JComponent measure() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        var run = Theme.button("Messen", true);
        run.addActionListener(e -> {
            try {
                measure(Integer.parseInt(nField.getText().strip().replace(".", "")));
            } catch (NumberFormatException ex) {
                measurement.setText("Bitte n als ganze Zahl eingeben.");
            }
        });
        nField.addActionListener(e -> run.doClick());
        var north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(TheoryUi.flow(algoChoice, Theme.label("n =", 13, true, Theme.TEXT), nField, run), BorderLayout.NORTH);
        algoChoice.setSelectedItem(Algo.BUBBLE);
        nField.setText("100");
        north.add(TheoryUi.info("Der Zähler läuft wirklich mit. Die Zeitangabe nimmt eine Milliarde Operationen pro Sekunde an."), BorderLayout.SOUTH);
        p.add(north, BorderLayout.NORTH);
        p.add(Theme.scroll(measurement), BorderLayout.CENTER);
        return p;
    }

    private JComponent halting() {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.padding(8, 10, 8));
        p.add(Theme.label("Das Halteproblem in sechs Schritten", 15, true, Theme.TEXT), BorderLayout.NORTH);
        var center = new JPanel(new BorderLayout(0, 6));
        center.setOpaque(false);
        center.add(haltTimeline, BorderLayout.NORTH);
        center.add(Theme.scroll(haltText), BorderLayout.CENTER);
        var collatz = new JPanel(new BorderLayout());
        collatz.setOpaque(false);
        var go = Theme.button("Folge laufen lassen", false);
        go.addActionListener(e -> collatz());
        collatzField.addActionListener(e -> collatz());
        collatz.add(TheoryUi.info("Experiment Collatz: Ist n gerade, teile durch 2, sonst rechne 3n+1. Hält das Programm (erreicht 1) für jede Startzahl? Ungelöst!"), BorderLayout.NORTH);
        collatz.add(TheoryUi.flow(Theme.label("Start:", 13, true, Theme.TEXT), collatzField, go), BorderLayout.CENTER);
        collatz.add(collatzResult, BorderLayout.SOUTH);
        center.add(collatz, BorderLayout.SOUTH);
        p.add(center, BorderLayout.CENTER);
        return p;
    }

    void collatz() {
        try {
            long n = Long.parseLong(collatzField.getText().strip());
            if (n < 1) throw new NumberFormatException();
            long steps = Complexity.collatzSteps(n, 1_000_000);
            collatzResult.setText(steps < 0 ? "Nach 1 000 000 Schritten noch nicht bei 1 – hält es je? Man weiß es nicht von außen."
                    : "Startzahl " + n + " erreicht 1 nach " + steps + " Schritten.");
        } catch (NumberFormatException e) {
            collatzResult.setText("Bitte eine positive ganze Zahl eingeben.");
        }
    }

    void measure(int n) {
        Algo algo = (Algo) algoChoice.getSelectedItem();
        if (algo == null) return;
        var sb = new StringBuilder();
        if (n < 1 || n > algo.maxN) {
            sb.append("Für ").append(algo.label).append(" sind Größen von 1 bis ").append(algo.maxN).append(" möglich (größere würden zu lange dauern).\n");
        } else {
            long ops = Complexity.count(algo, n);
            sb.append(algo.label).append("  ").append(algo.landau).append("\n\nn = ").append(n).append("  →  ").append(ops).append(" Operationen\n");
            sb.append("Geschätzte Zeit: ").append(Complexity.humanTime(ops)).append("\n");
            if (2 * n <= algo.maxN) {
                double factor = Complexity.doublingFactor(algo, n);
                sb.append(String.format("%nVerdopple n auf %d: %d Operationen, Faktor %.2f%n→ %s%n", 2 * n,
                        Complexity.count(algo, 2 * n), factor, Complexity.describeFactor(factor)));
            }
            sb.append("\nMessreihe:\n   n          Operationen   Zeit @ 1 Mrd/s\n");
            for (long[] row : Complexity.series(algo, Math.max(1, Math.min(n, 8)), 9)) {
                sb.append(String.format("%5d  %16d   %s%n", row[0], row[1], Complexity.humanTime(row[1])));
            }
            if (algo == Algo.SUBSETS || algo == Algo.FIB) {
                sb.append("\nAchtung: Jede 2 weitere Eingaben vervielfachen die Arbeit. Bei n = 100 wären es 2^100 ≈ ")
                        .append(Complexity.humanTime(Math.pow(2, 100))).append('.');
            }
        }
        measurement.setText(sb.toString());
        measurement.setCaretPosition(0);
    }

    private long value(Algo algo, int n) {
        return cache.computeIfAbsent(algo, a -> new HashMap<>()).computeIfAbsent(n, k -> Complexity.count(algo, k));
    }

    // ---------- Zugriff für Tests ----------
    JTextArea measurement() { return measurement; }
    JComboBox<Algo> algoChoice() { return algoChoice; }
    JLabel collatzResult() { return collatzResult; }
    JTextField collatzField() { return collatzField; }
    JTextArea haltText() { return haltText; }
    TheoryUi.TimelineBar haltTimeline() { return haltTimeline; }
    TheoryUi.TaskPanel tasks() { return tasks; }
    JTextField nField() { return nField; }
    Chart chart() { return chart; }
    void refreshProgress() { tasks.refresh(); }

    final class Chart extends JComponent {
        int drawnCurves;

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            int left = 62;
            int bottom = getHeight() - 30;
            int top = 16;
            int right = getWidth() - 16;
            int maxN = range.getValue();
            var series = new ArrayList<Object[]>();
            double maxValue = 1;
            int index = 0;
            for (Algo algo : Algo.values()) {
                Color color = curveColor(index++);
                if (!boxes.get(algo).isSelected()) continue;
                var points = new ArrayList<long[]>();
                int limit = Math.min(maxN, algo.maxN);
                int steps = Math.min(limit, 60);
                int last = 0;
                for (int s = 1; s <= steps; s++) {
                    int n = Math.max(1, (int) Math.round((double) limit * s / steps));
                    if (n == last) continue;
                    last = n;
                    points.add(new long[]{n, value(algo, n)});
                    maxValue = Math.max(maxValue, value(algo, n));
                }
                series.add(new Object[]{algo, color, points});
            }
            drawnCurves = series.size();
            boolean logScale = log.isSelected();
            double top10 = Math.max(10, maxValue);
            double yMax = logScale ? Math.ceil(Math.log10(top10)) : top10;
            g.setStroke(new BasicStroke(1f));
            g.setFont(Theme.sans(Font.PLAIN, 11));
            for (int k = 0; k <= 4; k++) {
                int y = bottom - (bottom - top) * k / 4;
                g.setColor(Theme.EDGE);
                g.drawLine(left, y, right, y);
                g.setColor(Theme.MUTED);
                String label = logScale ? "10^" + (int) Math.round(yMax * k / 4) : compact(yMax * k / 4);
                g.drawString(label, 6, y + 4);
            }
            g.setColor(Theme.MUTED);
            for (int k = 0; k <= 4; k++) {
                int x = left + (right - left) * k / 4;
                g.drawString(String.valueOf(maxN * k / 4), x - 8, bottom + 16);
            }
            g.drawString("n", right - 6, bottom + 28);
            for (Object[] entry : series) {
                @SuppressWarnings("unchecked")
                var points = (List<long[]>) entry[2];
                g.setColor((Color) entry[1]);
                g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int px = -1;
                int py = -1;
                for (long[] pt : points) {
                    int x = left + (int) ((right - left) * (double) pt[0] / maxN);
                    double v = logScale ? Math.log10(Math.max(1, pt[1])) : pt[1];
                    int y = bottom - (int) ((bottom - top) * v / yMax);
                    if (px >= 0) g.drawLine(px, py, x, y);
                    px = x;
                    py = y;
                }
                if (px >= 0 && !points.isEmpty() && points.get(points.size() - 1)[0] < maxN) {
                    g.setFont(Theme.sans(Font.BOLD, 11));
                    g.drawString("Grenze", Math.min(px + 4, right - 40), py - 5);
                }
            }
            g.dispose();
        }

        private String compact(double v) {
            if (v >= 1e9) return String.format("%.1fG", v / 1e9);
            if (v >= 1e6) return String.format("%.1fM", v / 1e6);
            if (v >= 1e3) return String.format("%.0fk", v / 1e3);
            return String.format("%.0f", v);
        }
    }
}
