package codeatlas.ui;

import codeatlas.model.Trace.Step;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Menü „Exportieren ▾“ im Java-Tab: einzelne Ansichten und den Ablauf als Bildserie (PDF/PNG). */
final class ExportMenu {
    private ExportMenu() {}

    static void show(Workbench bench, JComponent anchor) {
        var menu = new JPopupMenu();
        menu.add(item("Graph …", () -> saveView(bench, "Graph", "graph")));
        menu.add(item("Strukturen …", () -> saveView(bench, "Strukturen", "strukturen")));
        menu.add(item("Aufrufbaum …", () -> saveView(bench, "Aufrufe", "aufrufe")));
        menu.add(item("Quellcode mit markierter Zeile …",
                () -> ExportImages.saveInteractive(bench, bench.codePane(), "quellcode")));
        menu.add(item("Variablentabelle …", () -> {
            bench.inspector().setSelectedIndex(0);
            ExportImages.saveInteractive(bench, bench.statePane(), "variablen");
        }));
        menu.addSeparator();
        menu.add(item("Ablauf als PDF (Bildserie) …", () -> sequenceDialog(bench)));
        menu.show(anchor, 0, anchor.getHeight());
    }

    private static JMenuItem item(String text, Runnable action) {
        var item = new JMenuItem(text);
        item.addActionListener(event -> action.run());
        return item;
    }

    static void selectView(Workbench bench, String tab) {
        int at = bench.views().indexOfTab(tab);
        if (at >= 0) bench.views().setSelectedIndex(at);
    }

    private static void saveView(Workbench bench, String tab, String name) {
        selectView(bench, tab);
        ExportImages.saveInteractive(bench, bench.visualPane(), name);
    }

    private static void sequenceDialog(Workbench bench) {
        int count = bench.result().steps().size();
        if (count == 0) {
            JOptionPane.showMessageDialog(bench, "Erst „Code ausführen“, dann den Ablauf exportieren.",
                    "Ablauf exportieren", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        var from = new JSpinner(new SpinnerNumberModel(1, 1, count, 1));
        var to = new JSpinner(new SpinnerNumberModel(Math.min(count, 12), 1, count, 1));
        var every = new JSpinner(new SpinnerNumberModel(1, 1, Math.max(1, count), 1));
        var panel = new JPanel(new GridLayout(0, 2, 8, 6));
        panel.add(new JLabel("Von Schritt"));
        panel.add(from);
        panel.add(new JLabel("Bis Schritt"));
        panel.add(to);
        panel.add(new JLabel("Jeder n-te Schritt"));
        panel.add(every);
        if (JOptionPane.showConfirmDialog(bench, panel, "Ablauf als PDF (eine Seite pro Schritt)",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Path target = ExportImages.choose(bench, "ablauf", "pdf");
        if (target == null) return;
        try {
            ExportImages.writePdf(pages(bench, (int) from.getValue() - 1, (int) to.getValue() - 1,
                    (int) every.getValue()), target);
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(bench, "Speichern fehlgeschlagen: " + exception.getMessage(),
                    "Ablauf exportieren", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Je gewähltem Schritt eine Seite: Schrittnummer, Code-Ausschnitt und die aktuelle Ansicht, hell. */
    static List<BufferedImage> pages(Workbench bench, int from, int to, int every) {
        var steps = bench.result().steps();
        int original = bench.stepIndex();
        int first = Math.max(0, Math.min(from, to));
        int last = Math.min(steps.size() - 1, Math.max(from, to));
        return ExportImages.light(bench, () -> {
            var pages = new ArrayList<BufferedImage>();
            try {
                for (int i = first; i <= last; i += Math.max(1, every)) {
                    bench.showStepForExport(i);
                    pages.add(page(bench, steps.get(i), i, steps.size()));
                }
            } finally {
                bench.showStepForExport(original);
            }
            return pages;
        });
    }

    private static BufferedImage page(Workbench bench, Step step, int i, int count) {
        BufferedImage view = ExportImages.paint(bench.visualPane());
        int f = ExportImages.FACTOR;
        List<String> excerpt = excerpt(bench, step);
        int lineHeight = 19 * f;
        int header = 40 * f + excerpt.size() * lineHeight + 16 * f;
        int width = Math.max(view.getWidth(), 700 * f);
        var image = new BufferedImage(width, header + view.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setColor(new Color(0x222222));
        g.setFont(Fonts.sans(Font.BOLD, 20f * f));
        g.drawString("Schritt " + (i + 1) + " von " + count + "  ·  Zeile " + step.line() + "  ·  " + step.method() + "()",
                12 * f, 28 * f);
        g.setFont(Fonts.mono(Font.PLAIN, 14f * f));
        int y = 40 * f + lineHeight - 4 * f;
        for (String line : excerpt) {
            if (line.startsWith("▶")) {
                g.setColor(new Color(0xFFE7B0));
                g.fillRect(8 * f, y - lineHeight + 5 * f, width - 16 * f, lineHeight);
                g.setColor(new Color(0x111111));
            } else {
                g.setColor(new Color(0x555555));
            }
            g.drawString(line, 12 * f, y);
            y += lineHeight;
        }
        g.drawImage(view, 0, header, null);
        g.dispose();
        return image;
    }

    /** Fünf Zeilen um die markierte Zeile, die aktuelle mit ▶ gekennzeichnet. */
    static List<String> excerpt(Workbench bench, Step step) {
        var files = bench.project().files();
        String source = files.getOrDefault(step.file(), files.get(bench.project().mainFile()));
        var lines = new ArrayList<String>();
        if (source == null || step.line() <= 0) return lines;
        String[] all = source.split("\n", -1);
        for (int n = Math.max(1, step.line() - 2); n <= Math.min(all.length, step.line() + 2); n++) {
            lines.add((n == step.line() ? "▶ " : "  ") + String.format("%3d  ", n) + all[n - 1].replace("\t", "    "));
        }
        return lines;
    }
}
