package codeatlas.ui;

import codeatlas.model.GraphRoles;
import codeatlas.model.GraphRoles.Direction;
import codeatlas.model.GraphRoles.EdgeFormat;
import codeatlas.model.GraphRoles.Role;
import codeatlas.model.GraphSpec;
import codeatlas.model.RoleGraph;
import codeatlas.model.Trace.Step;

import javax.swing.JComboBox;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dialoge für den Graph-Editor und die Rollenzuordnung. */
final class GraphDialogs {
    static final String AUTOMATIC = "(automatisch)";
    static final String NO_BINDING = "(keine)";

    private GraphDialogs() {}

    /** Öffnet den Editor; null bei Abbruch. Ungültige Graphen lassen den Dialog offen. */
    static GraphSpec editGraph(Component parent, GraphSpec current) {
        return editGraph(parent, current, null);
    }

    /** Wie oben; codeSink nimmt den Java-Code aus „Als Java-Code übernehmen“ (false: nicht ersetzt). */
    static GraphSpec editGraph(Component parent, GraphSpec current, java.util.function.Predicate<String> codeSink) {
        var editor = new GraphEditor(current);
        editor.codeSink(codeSink);
        editor.setBorder(Theme.padding(12, 12, 12));
        while (JOptionPane.showConfirmDialog(parent, editor, "Testgraph bearbeiten",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                return editor.result();
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(parent, invalid.getMessage(), "Graph ungültig", JOptionPane.WARNING_MESSAGE);
            }
        }
        return null;
    }

    /** Namen aller Variablen und Felder, die in einem Lauf vorkommen, in der Reihenfolge des ersten Auftretens. */
    static List<String> variableNames(List<Step> steps) {
        Set<String> names = new LinkedHashSet<>();
        for (Step step : steps) {
            names.addAll(RoleGraph.variableNames(step));
        }
        names.remove("args");
        names.remove("this");
        return new ArrayList<>(names);
    }

    /** Panel zur Rollenzuordnung; getrennt vom Dialog, damit es sich ohne Fenster prüfen lässt. */
    static final class RolesPanel extends JPanel {
        private final Map<Role, JComboBox<String>> boxes = new EnumMap<>(Role.class);
        private final JComboBox<EdgeFormat> format = new JComboBox<>(EdgeFormat.values());
        private final JComboBox<Direction> direction = new JComboBox<>(Direction.values());

        RolesPanel(GraphRoles roles, List<String> variables) {
            super(new GridBagLayout());
            setOpaque(false);
            var layout = new GridBagConstraints();
            layout.insets = new Insets(3, 4, 3, 4);
            layout.anchor = GridBagConstraints.WEST;
            layout.fill = GridBagConstraints.HORIZONTAL;
            int row = 0;
            var intro = Theme.label("<html>Ordne Variablen und Felder deines Programms den Rollen der Graphansicht zu. "
                    + "„automatisch“ erkennt übliche Namen (node, visited, queue, dist …). Für eigene Graphklassen "
                    + "ordne Knoten und Kanten zu; dann zeichnet die Ansicht den Graphen aus deinem Programm.</html>",
                    12, false, Theme.MUTED);
            layout.gridx = 0;
            layout.gridy = row++;
            layout.gridwidth = 2;
            add(intro, layout);
            layout.gridwidth = 1;
            for (Role role : Role.values()) {
                var box = new JComboBox<String>();
                box.setEditable(true);
                box.addItem(AUTOMATIC);
                box.addItem(NO_BINDING);
                for (String name : variables) box.addItem(name);
                String bound = roles.binding(role);
                box.setSelectedItem(bound == null ? AUTOMATIC : GraphRoles.NONE.equals(bound) ? NO_BINDING : bound);
                box.setToolTipText(role.help());
                boxes.put(role, box);
                if (role == Role.NODES || role == Role.EDGES) {
                    // Struktur wird nie geraten: ohne Zuordnung bleibt der Testgraph maßgeblich.
                    box.removeItem(AUTOMATIC);
                    box.insertItemAt("(Testgraph)", 0);
                    if (bound == null) box.setSelectedItem("(Testgraph)");
                }
                layout.gridx = 0;
                layout.gridy = row;
                layout.weightx = 0;
                var label = Theme.label(role.label(), 13, true, Theme.TEXT);
                label.setToolTipText(role.help());
                add(label, layout);
                layout.gridx = 1;
                layout.weightx = 1;
                add(box, layout);
                row++;
            }
            format.setSelectedItem(roles.format());
            direction.setSelectedItem(roles.direction());
            layout.gridx = 0;
            layout.gridy = row;
            layout.weightx = 0;
            add(Theme.label("Format der Kanten", 13, true, Theme.TEXT), layout);
            layout.gridx = 1;
            layout.weightx = 1;
            add(format, layout);
            row++;
            layout.gridx = 0;
            layout.gridy = row;
            layout.weightx = 0;
            add(Theme.label("Richtung", 13, true, Theme.TEXT), layout);
            layout.gridx = 1;
            layout.weightx = 1;
            add(direction, layout);
        }

        /** Nutzerdefinierte Zuordnung aus den aktuellen Auswahlfeldern. */
        GraphRoles roles() {
            var variables = new LinkedHashMap<Role, String>();
            for (var entry : boxes.entrySet()) {
                Object selected = entry.getValue().getSelectedItem();
                String text = selected == null ? "" : selected.toString().strip();
                if (text.isEmpty() || text.equals(AUTOMATIC) || text.equals("(Testgraph)")) continue;
                variables.put(entry.getKey(), text.equals(NO_BINDING) ? GraphRoles.NONE : text);
            }
            return new GraphRoles(variables, (EdgeFormat) format.getSelectedItem(),
                    (Direction) direction.getSelectedItem());
        }

        JComboBox<String> box(Role role) {
            return boxes.get(role);
        }

        JComboBox<EdgeFormat> formatBox() {
            return format;
        }
    }

    /** Öffnet die Rollenzuordnung; null bei Abbruch. */
    static GraphRoles editRoles(Component parent, GraphRoles roles, List<Step> steps) {
        var panel = new RolesPanel(roles, variableNames(steps));
        panel.setBorder(Theme.padding(10, 10, 10));
        var wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(panel);
        if (steps.isEmpty()) {
            wrapper.add(Theme.label("Tipp: Erst ausführen, dann stehen alle Variablennamen zur Auswahl. "
                    + "Namen lassen sich auch eintippen.", 12, false, Theme.GOLD), BorderLayout.SOUTH);
        }
        int answer = JOptionPane.showConfirmDialog(parent, wrapper, "Graphrollen zuordnen",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return answer == JOptionPane.OK_OPTION ? panel.roles() : null;
    }
}
