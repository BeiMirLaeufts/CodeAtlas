package codeatlas.ui;

import codeatlas.model.Trace.Frame;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class StructuresPane extends JPanel {
    private final HeapView heapView = new HeapView();
    private final CallTreeView callTreeView = new CallTreeView();
    private CallTree callTree = new CallTree();

    HeapView heapView() {
        return heapView;
    }

    CallTree callTree() {
        return callTree;
    }

    StructuresPane() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.PANEL);
        setBorder(Theme.padding(12, 12, 12));
        show(null);
    }

    void show(Step step) {
        show(step, null, List.of(), 0);
    }

    /** previous und steps dienen dem Hervorheben von Änderungen und dem Aufrufbaum der Rekursion. */
    void show(Step step, Step previous, List<Step> steps, int index) {
        removeAll();
        List<Variable> collections = step == null ? List.of() : step.variables().stream()
                .filter(variable -> variable.collection() && !variable.name().equals("args")).toList();
        List<Variable> texts = step == null ? List.of() : step.variables().stream()
                .filter(variable -> variable.type().equals("java.lang.String") && variable.value().length() > 3
                        && !variable.value().equals("null")).toList();
        boolean objects = step != null && !step.heap().isEmpty();
        callTree = step == null || steps.isEmpty() ? new CallTree() : CallTree.build(steps, index);
        boolean recursion = callTree.size() > 1;
        if (collections.isEmpty() && texts.isEmpty() && !objects && !recursion) {
            JLabel message = Theme.label("Hier erscheinen Arrays, Sammlungen, Objekte und Rekursion.", 13, false, Theme.MUTED);
            message.setAlignmentX(LEFT_ALIGNMENT);
            add(message);
        }
        for (Variable variable : collections) {
            add(card(variable));
            add(Box.createVerticalStrut(10));
        }
        for (Variable variable : texts) {
            add(textCard(variable));
            add(Box.createVerticalStrut(10));
        }
        if (objects) {
            heapView.show(step, previous);
            add(section("Objekte und Verweise", heapView,
                    "Neu = grün, geändert = gelb, Pfeile folgen den Verweisen"));
            add(Box.createVerticalStrut(10));
        }
        if (recursion) {
            callTreeView.show(callTree);
            var body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setOpaque(false);
            var event = Theme.label(callTree.event.isEmpty() ? " " : callTree.event, 13, true,
                    callTree.event.startsWith("Rücksprung") ? Theme.GREEN : Theme.AMBER);
            event.setBorder(Theme.padding(0, 12, 6));
            event.setAlignmentX(LEFT_ALIGNMENT);
            body.add(event);
            callTreeView.setAlignmentX(LEFT_ALIGNMENT);
            body.add(callTreeView);
            body.add(stackView(step));
            add(section("Rekursion · Aufrufbaum (" + callTree.size() + " Aufrufe)", body,
                    "Gold = läuft gerade, grün = wartet, grau ✓ = zurückgekehrt"));
        }
        revalidate();
        repaint();
    }

    private JPanel section(String title, java.awt.Component content, String hint) {
        var card = Theme.card();
        card.setBackground(Theme.SURFACE);
        card.setAlignmentX(LEFT_ALIGNMENT);
        var head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel label = Theme.label(title, 15, true, Theme.TEXT);
        label.setBorder(Theme.padding(10, 12, 2));
        JLabel note = Theme.label(hint, 11, false, Theme.MUTED);
        note.setBorder(Theme.padding(0, 12, 6));
        head.add(label, BorderLayout.NORTH);
        head.add(note, BorderLayout.SOUTH);
        card.add(head, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** Aufrufstapel mit dem innersten Aufruf oben. */
    private JPanel stackView(Step step) {
        var panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        panel.setBorder(Theme.padding(8, 12, 10));
        panel.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = Theme.label("Aufrufstapel (oben = aktuell)", 12, true, Theme.MUTED);
        title.setAlignmentX(LEFT_ALIGNMENT);
        panel.add(title);
        panel.add(Box.createVerticalStrut(4));
        boolean top = true;
        for (Frame frame : step.frames()) {
            String locals = frame.locals().stream().filter(variable -> !variable.name().equals("this")
                            && !variable.name().equals("args"))
                    .map(variable -> variable.name() + " = " + variable.value()).collect(java.util.stream.Collectors.joining("  ·  "));
            JLabel row = new JLabel(frame.method() + "  ·  Z. " + frame.line() + (locals.isEmpty() ? "" : "  ·  " + locals));
            row.setFont(Theme.MONO.deriveFont(12f));
            row.setForeground(top ? Theme.GOLD : Theme.TEXT);
            row.setOpaque(true);
            row.setBackground(top ? Theme.GOLD_SURFACE : Theme.PANEL);
            row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(top ? Theme.GOLD : Theme.EDGE),
                    BorderFactory.createEmptyBorder(3, 8, 3, 8)));
            row.setAlignmentX(LEFT_ALIGNMENT);
            panel.add(row);
            panel.add(Box.createVerticalStrut(3));
            top = false;
        }
        return panel;
    }

    private JPanel textCard(Variable variable) {
        String inner = variable.value().substring(1, variable.value().length() - 1);
        var chars = new ArrayList<String>();
        inner.chars().limit(40).forEach(c -> chars.add(String.valueOf((char) c)));
        return card(new Variable(variable.name(), variable.type(), Kind.TEXT, variable.value(), chars));
    }

    /** So markiert die Schrittaufzeichnung das aktuelle Element einer Abitur-List. */
    static final String CURRENT_MARK = "▸ ";

    private JPanel card(Variable variable) {
        var card = Theme.card();
        card.setBackground(Theme.SURFACE);
        card.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = Theme.label(variable.name() + "  ·  " + variable.kind().label(), 15, true, Theme.TEXT);
        title.setBorder(Theme.padding(10, 12, 5));
        card.add(title, BorderLayout.NORTH);
        if (variable.items().isEmpty()) {
            JLabel empty = Theme.label("Leer", 13, false, Theme.MUTED);
            empty.setBorder(Theme.padding(0, 12, 10));
            card.add(empty);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 82));
        } else if (variable.kind() == Kind.GRID) {
            card.add(grid(variable));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        } else if (variable.kind() == Kind.MAP) {
            card.add(map(variable));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        } else {
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 123));
            var cells = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 3));
            cells.setBackground(Theme.SURFACE);
            List<String> values = new ArrayList<>(variable.items());
            if (variable.kind() == Kind.STACK) {
                Collections.reverse(values);
                if (values.getFirst().equals("…")) {
                    cells.add(tile("…", "Weitere oben", false));
                    values.removeFirst();
                }
            }
            for (int i = 0; i < values.size(); i++) {
                String hint = switch (variable.kind()) {
                    case STACK -> i == 0 && values.size() == variable.items().size() ? "Oben" : " ";
                    case QUEUE -> i == 0 ? (values.size() == 1 ? "Vorne / hinten" : "Vorne")
                            : i == values.size() - 1 && !values.get(i).equals("…") ? "Hinten" : " ";
                    case PRIORITY -> values.get(i).equals("…") ? " " : i == 0 ? "Kleinstes · 0" : Integer.toString(i);
                    case ARRAY, LIST, TEXT -> values.get(i).equals("…") ? " " : Integer.toString(i);
                    default -> " ";
                };
                boolean highlight = i == 0 && (hint.startsWith("Vorne") || hint.equals("Oben") || hint.startsWith("Kleinstes"));
                String value = values.get(i);
                if (value.startsWith(CURRENT_MARK)) {
                    // Aktuelles Element einer NRW-Abitur-List.
                    value = value.substring(CURRENT_MARK.length());
                    hint = hint.isBlank() ? "aktuell" : hint + " · aktuell";
                    highlight = true;
                }
                cells.add(tile(value, hint, highlight));
            }
            var scroll = Theme.scroll(cells);
            scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
            card.add(scroll);
        }
        return card;
    }

    /** Zweidimensionales Gitter mit Zeilen- und Spaltennummern. */
    private JPanel grid(Variable variable) {
        int columns = variable.rows().stream().mapToInt(List::size).max().orElse(0);
        var panel = new JPanel(new java.awt.GridLayout(0, columns + 1, 3, 3));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(Theme.padding(0, 12, 10));
        panel.add(new JLabel(" "));
        for (int c = 0; c < columns; c++) {
            panel.add(indexLabel(Integer.toString(c)));
        }
        for (int r = 0; r < variable.rows().size(); r++) {
            panel.add(indexLabel(Integer.toString(r)));
            for (int c = 0; c < columns; c++) {
                var row = variable.rows().get(r);
                panel.add(cell(c < row.size() ? row.get(c) : " ", false));
            }
        }
        var wrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        wrapper.setBackground(Theme.SURFACE);
        wrapper.add(panel);
        return wrapper;
    }

    /** Eine Map als Tabelle Schlüssel → Wert. */
    private JPanel map(Variable variable) {
        var panel = new JPanel(new java.awt.GridLayout(0, 3, 6, 3));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(Theme.padding(0, 12, 10));
        panel.add(indexLabel("Schlüssel"));
        panel.add(indexLabel(" "));
        panel.add(indexLabel("Wert"));
        for (var row : variable.rows()) {
            panel.add(cell(row.get(0), false));
            JLabel arrow = Theme.label("→", 14, true, Theme.BLUE);
            arrow.setHorizontalAlignment(JLabel.CENTER);
            panel.add(arrow);
            panel.add(cell(row.get(1), true));
        }
        if (variable.items().contains("…")) {
            panel.add(cell("…", false));
        }
        var wrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        wrapper.setBackground(Theme.SURFACE);
        wrapper.add(panel);
        return wrapper;
    }

    private JLabel indexLabel(String text) {
        JLabel label = Theme.label(text, 11, false, Theme.MUTED);
        label.setHorizontalAlignment(JLabel.CENTER);
        return label;
    }

    private JLabel cell(String value, boolean accent) {
        var cell = new JLabel(value, JLabel.CENTER);
        cell.setFont(Theme.MONO);
        cell.setForeground(accent ? Theme.MINT : Theme.TEXT);
        cell.setOpaque(true);
        cell.setBackground(accent ? Theme.GREEN_SURFACE : Theme.PANEL);
        cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        return cell;
    }

    private JPanel tile(String value, String hint, boolean front) {
        var tile = new JPanel(new BorderLayout());
        tile.setOpaque(false);
        var cell = new JLabel(value, JLabel.CENTER);
        cell.setFont(Theme.MONO);
        cell.setForeground(front ? Theme.MINT : Theme.TEXT);
        cell.setOpaque(true);
        cell.setBackground(front ? Theme.GREEN_SURFACE : Theme.PANEL);
        cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        var caption = Theme.label(hint, 11, false, Theme.MUTED);
        caption.setHorizontalAlignment(JLabel.CENTER);
        caption.setBorder(Theme.padding(3, 1, 0));
        tile.add(cell, BorderLayout.CENTER);
        tile.add(caption, BorderLayout.SOUTH);
        return tile;
    }
}
