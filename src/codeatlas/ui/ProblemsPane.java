package codeatlas.ui;

import codeatlas.model.Problem;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.BiConsumer;

/** Liste der Probleme eines Laufs mit verständlicher Erklärung; ein Klick springt zur Zeile. */
final class ProblemsPane extends JPanel {
    private final BiConsumer<String, Integer> jump;
    private List<Problem> shown = List.of();

    ProblemsPane(BiConsumer<String, Integer> jump) {
        super(new BorderLayout());
        this.jump = jump;
        setBackground(Theme.PANEL);
        show(List.of());
    }

    List<Problem> problems() { return shown; }

    void show(List<Problem> problems) {
        shown = List.copyOf(problems);
        removeAll();
        var list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBackground(Theme.PANEL);
        list.setBorder(Theme.padding(10, 12, 10));
        if (problems.isEmpty()) {
            list.add(Theme.label("Keine Probleme. Fehler erscheinen hier mit einer Erklärung.", 13, false, Theme.MUTED));
        }
        for (Problem problem : problems) list.add(card(problem));
        add(list, BorderLayout.NORTH);
        revalidate();
        repaint();
    }

    private JPanel card(Problem problem) {
        var card = new JPanel(new BorderLayout(0, 4));
        card.setBackground(Theme.SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(8, 10, 8)));
        card.setAlignmentX(LEFT_ALIGNMENT);
        String where = problem.location();
        var head = Theme.label(problem.kind().label() + (where.isEmpty() ? "" : " · " + where), 12, true,
                problem.kind() == Problem.Kind.COMPILE || problem.kind() == Problem.Kind.RUNTIME ? Theme.RED : Theme.GOLD);
        var body = new JTextArea(problem.title() + (problem.explanation().isEmpty() ? "" : "\n\n" + problem.explanation()));
        body.setEditable(false);
        body.setFocusable(false);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setOpaque(false);
        body.setForeground(Theme.TEXT);
        body.setFont(Theme.label("", 13, false, Theme.TEXT).getFont());
        card.add(head, BorderLayout.NORTH);
        card.add(body);
        if (problem.line() > 0) {
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            var click = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    jump.accept(problem.file(), problem.line());
                }
            };
            card.addMouseListener(click);
            body.addMouseListener(click);
            head.addMouseListener(click);
            card.setToolTipText("Klicken, um zur Zeile zu springen");
        }
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        var wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setAlignmentX(LEFT_ALIGNMENT);
        wrapper.add(card);
        wrapper.add(Box.createVerticalStrut(8), BorderLayout.SOUTH);
        return wrapper;
    }
}
