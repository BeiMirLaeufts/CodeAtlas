package codeatlas.ui;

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
    StructuresPane() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.PANEL);
        setBorder(Theme.padding(12, 12, 12));
        show(null);
    }

    void show(Step step) {
        removeAll();
        List<Variable> collections = step == null ? List.of() : step.variables().stream()
                .filter(variable -> variable.collection() && !variable.name().equals("args")).toList();
        if (collections.isEmpty()) {
            JLabel message = Theme.label("Hier erscheinen sichtbare Arrays und Sammlungen.", 13, false, Theme.MUTED);
            message.setAlignmentX(LEFT_ALIGNMENT);
            add(message);
        }
        for (Variable variable : collections) {
            add(card(variable));
            add(Box.createVerticalStrut(10));
        }
        revalidate();
        repaint();
    }

    private JPanel card(Variable variable) {
        var card = Theme.card();
        card.setBackground(Theme.SURFACE);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.scaled(variable.items().isEmpty() ? 82 : 123)));
        JLabel title = Theme.label(variable.name() + "  ·  " + variable.kind().label(), 15, true, Theme.TEXT);
        title.setBorder(Theme.padding(10, 12, 5));
        card.add(title, BorderLayout.NORTH);
        if (variable.items().isEmpty()) {
            JLabel empty = Theme.label("Leer", 13, false, Theme.MUTED);
            empty.setBorder(Theme.padding(0, 12, 10));
            card.add(empty);
        } else {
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
                    case ARRAY, LIST -> values.get(i).equals("…") ? " " : Integer.toString(i);
                    default -> " ";
                };
                cells.add(tile(values.get(i), hint, i == 0 && (hint.startsWith("Vorne") || hint.equals("Oben"))));
            }
            var scroll = Theme.scroll(cells);
            scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
            card.add(scroll);
        }
        return card;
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
