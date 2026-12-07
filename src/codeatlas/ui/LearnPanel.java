package codeatlas.ui;

import codeatlas.theory.Glossary;
import codeatlas.theory.Modul;
import codeatlas.theory.Progress;

import javax.swing.*;
import java.awt.*;
import java.util.function.IntConsumer;

/** Lernpfad-Übersicht mit Fortschritt und durchsuchbares Glossar. */
final class LearnPanel extends JPanel {
    private final Progress progress;
    private final JPanel cards = new JPanel();
    private final JLabel overall = Theme.label("", 14, true, Theme.GOLD);
    private final IntConsumer open;

    LearnPanel(Progress progress, IntConsumer open) {
        super(new BorderLayout(0, 10));
        this.progress = progress;
        this.open = open;
        setBackground(Theme.BG);
        setBorder(Theme.padding(14, 18, 14));
        var head = new JPanel();
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setOpaque(false);
        var title = Theme.label("Theoretische Informatik – dein Lernpfad", 22, true, Theme.TEXT);
        title.setAlignmentX(LEFT_ALIGNMENT);
        head.add(title);
        var intro = TheoryUi.info("Jedes Modul folgt demselben Rhythmus: kurze Erklärung lesen, sofort im Experiment ausprobieren, dann mit Aufgaben selbst testen. "
                + "Der Fortschritt wird lokal auf diesem Rechner gespeichert. Modelle (Automaten, Grammatiken, Maschinen) lassen sich als Textdatei speichern und laden – so können Lehrkräfte Aufgaben vorbereiten und Lösungen einsammeln.");
        intro.setAlignmentX(LEFT_ALIGNMENT);
        intro.setPreferredSize(new Dimension(100, 62));
        intro.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));
        head.add(intro);
        overall.setAlignmentX(LEFT_ALIGNMENT);
        head.add(overall);
        add(head, BorderLayout.NORTH);
        cards.setLayout(new BoxLayout(cards, BoxLayout.Y_AXIS));
        cards.setOpaque(false);
        add(Theme.scroll(cards), BorderLayout.CENTER);
        var reset = Theme.button("Fortschritt zurücksetzen", false);
        reset.addActionListener(e -> {
            if (JOptionPane.showConfirmDialog(this, "Alle gelösten Aufgaben zurücksetzen?", "Fortschritt", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                progress.reset();
                refresh();
            }
        });
        add(TheoryUi.flow(reset), BorderLayout.SOUTH);
        refresh();
    }

    void refresh() {
        cards.removeAll();
        int done = 0;
        int total = 0;
        int index = 1;
        for (Modul module : Modul.values()) {
            done += progress.doneCount(module);
            total += progress.totalCount(module);
            cards.add(card(module, index++));
            cards.add(Box.createVerticalStrut(8));
        }
        overall.setText("Gesamtfortschritt: " + done + " von " + total + " Aufgaben gelöst");
        cards.revalidate();
        cards.repaint();
    }

    private JComponent card(Modul module, int number) {
        var card = Theme.card();
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));
        var text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        text.setBorder(Theme.padding(10, 14, 10));
        var name = Theme.label(number + ". " + module.title, 16, true, Theme.TEXT);
        name.setAlignmentX(LEFT_ALIGNMENT);
        text.add(name);
        var summary = Theme.label(module.summary, 12, false, Theme.MUTED);
        summary.setAlignmentX(LEFT_ALIGNMENT);
        text.add(summary);
        text.add(Box.createVerticalStrut(6));
        int done = progress.doneCount(module);
        int total = progress.totalCount(module);
        var bar = new JProgressBar(0, Math.max(1, total));
        bar.setValue(done);
        bar.setStringPainted(true);
        bar.setString(done + " / " + total + " Aufgaben");
        bar.setForeground(done == total ? Theme.MINT : Theme.GOLD);
        bar.setBackground(Theme.SURFACE);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        bar.setMaximumSize(new Dimension(420, 18));
        text.add(bar);
        card.add(text, BorderLayout.CENTER);
        var go = Theme.button(done == 0 ? "Starten" : done == total ? "Wiederholen" : "Weiter lernen", true);
        go.addActionListener(e -> open.accept(number));
        var east = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 30));
        east.setOpaque(false);
        east.add(go);
        card.add(east, BorderLayout.EAST);
        return card;
    }

    /** Glossar mit Suchfeld. */
    static JComponent glossary() {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Theme.BG);
        panel.setBorder(Theme.padding(14, 18, 14));
        var search = TheoryUi.field("", 24);
        var text = TheoryUi.info("");
        text.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        text.setForeground(Theme.TEXT);
        Runnable fill = () -> {
            String q = search.getText().strip().toLowerCase();
            var sb = new StringBuilder();
            Modul current = null;
            for (var term : Glossary.all()) {
                if (!q.isEmpty() && !term.term().toLowerCase().contains(q) && !term.definition().toLowerCase().contains(q)) continue;
                if (term.module() != current) {
                    current = term.module();
                    sb.append("\n== ").append(current.title).append(" ==\n");
                }
                sb.append(term.term()).append(": ").append(term.definition()).append("\n\n");
            }
            text.setText(sb.length() == 0 ? "Kein Begriff gefunden." : sb.toString().strip());
            text.setCaretPosition(0);
        };
        search.getDocument().addDocumentListener((AutomatonPanel.SimpleDocumentListener) fill::run);
        panel.add(TheoryUi.flow(Theme.label("Glossar – Suche:", 15, true, Theme.TEXT), search), BorderLayout.NORTH);
        panel.add(Theme.scroll(text), BorderLayout.CENTER);
        fill.run();
        return panel;
    }

    JLabel overallLabel() { return overall; }
}
