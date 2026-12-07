package codeatlas.ui;

import codeatlas.model.GraphRoles;
import codeatlas.model.GraphRoles.EdgeFormat;
import codeatlas.model.GraphRoles.Role;
import codeatlas.model.GraphSpec;
import codeatlas.trace.TraceRunner;

import javax.swing.JComponent;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Abnahmetest Graph-Editor (Mausbedienung, Text), Rollenzuordnung und Zeichnen des Programmgraphen. */
public class GraphUiCheck {
    private static JComponent canvas;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                Theme.apply();
                editor();
                rolesPanel();
                painting();
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        System.out.println("OK — Graph-Editor (Klick, Ziehen, Kante, Gewicht, Umbenennen, Löschen, Text), "
                + "Rollenzuordnung im Dialog, Zeichnen des Programmgraphen.");
    }

    private static void editor() {
        var editor = new GraphEditor(GraphSpec.parse("A", "", "A", false));
        editor.setSize(900, 520);
        layout(editor);
        canvas = editor.canvas();
        check(canvas.getWidth() > 300 && canvas.getHeight() > 200, "Zeichenfläche hat keine Größe");
        var answers = new java.util.ArrayDeque<String>();
        editor.prompter((title, initial) -> answers.isEmpty() ? null : answers.remove());

        click(120, 300, 1);
        click(380, 300, 1);
        check(editor.draft().nodes().equals(List.of("A", "B", "C")), "Klick legt Knoten an: " + editor.draft().nodes());
        check("C".equals(editor.selectedNode()), "Neuer Knoten ist ausgewählt");

        Point2D b = editor.pixel("B");
        Point2D c = editor.pixel("C");
        check(Math.abs(b.getX() - 120) < 1 && Math.abs(c.getY() - 300) < 1, "Knoten liegt unter dem Mauszeiger");

        mouse(MouseEvent.MOUSE_PRESSED, b, InputEvent.SHIFT_DOWN_MASK, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(250, 305), InputEvent.SHIFT_DOWN_MASK, 0);
        mouse(MouseEvent.MOUSE_DRAGGED, c, InputEvent.SHIFT_DOWN_MASK, 0);
        mouse(MouseEvent.MOUSE_RELEASED, c, InputEvent.SHIFT_DOWN_MASK, 1);
        check(editor.draft().hasEdge("B", "C") && editor.draft().edges().size() == 1,
                "Umschalt+Ziehen legt Kante an: " + editor.draft().edges());
        check(editor.selectedEdge() != null && editor.selectedEdge().weight() == 1, "Neue Kante ausgewählt");

        Point2D middle = new Point2D.Double((b.getX() + c.getX()) / 2, (b.getY() + c.getY()) / 2);
        answers.add("abc");
        click(middle, 2);
        check(editor.message().contains("ganze Zahl") && editor.draft().edges().getFirst().weight() == 1,
                "Ungültiges Gewicht wird abgelehnt: " + editor.message());
        answers.add("7");
        click(middle, 2);
        check(editor.draft().edges().getFirst().weight() == 7, "Doppelklick auf Kante setzt Gewicht");
        check(editor.textArea().getText().contains("kante B C 7"), "Textansicht folgt: " + editor.textArea().getText());

        // Knoten verschieben
        Point2D before = editor.pixel("C");
        mouse(MouseEvent.MOUSE_PRESSED, before, 0, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(before.getX() + 20, before.getY() - 60), 0, 0);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(before.getX() + 40, before.getY() - 90), 0, 0);
        mouse(MouseEvent.MOUSE_RELEASED, new Point2D.Double(before.getX() + 40, before.getY() - 90), 0, 1);
        Point2D after = editor.pixel("C");
        check(Math.abs(after.getX() - before.getX() - 40) < 1 && Math.abs(after.getY() - before.getY() + 90) < 1,
                "Ziehen verschiebt den Knoten: " + before + " -> " + after);
        check(editor.draft().nodes().size() == 3, "Ziehen legt keinen neuen Knoten an");

        // Umbenennen per Doppelklick
        answers.add("Start 1");
        click(editor.pixel("A"), 2);
        check(editor.message().contains("ungültig") && editor.draft().nodes().contains("A"), "Ungültiger Name: " + editor.message());
        answers.add("Anfang");
        click(editor.pixel("A"), 2);
        check(editor.draft().nodes().equals(List.of("Anfang", "B", "C")) && editor.draft().start().equals("Anfang"),
                "Umbenennen: " + editor.draft().nodes() + editor.draft().start());
        answers.add("B");
        click(editor.pixel("C"), 2);
        check(editor.message().contains("vergeben"), "Doppelter Name: " + editor.message());

        // Modus „Kante ziehen“ ohne Umschalttaste, Gegenkante bei gerichtetem Graphen
        JToggleButton mode = find(editor, JToggleButton.class, button -> button.getText().equals("Kante ziehen"));
        mode.setSelected(true);
        Point2D a = editor.pixel("Anfang");
        c = editor.pixel("C");
        mouse(MouseEvent.MOUSE_PRESSED, a, 0, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(a.getX() + 30, a.getY() + 30), 0, 0);
        mouse(MouseEvent.MOUSE_RELEASED, c, 0, 1);
        check(editor.draft().hasEdge("Anfang", "C"), "Kantenmodus legt Kante an");
        mouse(MouseEvent.MOUSE_PRESSED, c, 0, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(c.getX() - 5, c.getY() - 5), 0, 0);
        mouse(MouseEvent.MOUSE_RELEASED, a, 0, 1);
        check(editor.message().contains("gibt es schon"), "Doppelte Kante abgelehnt: " + editor.message());
        mode.setSelected(false);

        // Ziehen ins Leere legt keine Kante an
        mouse(MouseEvent.MOUSE_PRESSED, editor.pixel("B"), InputEvent.SHIFT_DOWN_MASK, 1);
        mouse(MouseEvent.MOUSE_DRAGGED, new Point2D.Double(700, 450), InputEvent.SHIFT_DOWN_MASK, 0);
        mouse(MouseEvent.MOUSE_RELEASED, new Point2D.Double(700, 450), InputEvent.SHIFT_DOWN_MASK, 1);
        check(editor.draft().edges().size() == 2, "Kante ins Leere: " + editor.draft().edges());

        // Text: ungültig ändert nichts, gültig ersetzt den Graphen
        editor.textArea().setText("knoten P\nknoten Q\nkante P Z\n");
        editor.applyText();
        check(editor.draft().nodes().size() == 3 && editor.message().contains("Kante"), "Ungültiger Text: " + editor.message());
        editor.textArea().setText("gerichtet ja\nstart Q\nknoten P 0.2 0.5\nknoten Q 0.8 0.5\nkante P Q 3\nkante Q P 4\n");
        editor.applyText();
        check(editor.draft().directed() && editor.draft().edges().size() == 2 && editor.draft().start().equals("Q"),
                "Text übernommen: " + editor.draft().edges());
        check(editor.result().weighted(), "Ergebnis des Editors");

        // Löschen mit der Entf-Taste und Kante löschen
        click(editor.pixel("P"), 1);
        canvas.getActionMap().get("delete").actionPerformed(null);
        check(editor.draft().nodes().equals(List.of("Q")) && editor.draft().edges().isEmpty(),
                "Knoten löschen entfernt Kanten: " + editor.draft().nodes() + editor.draft().edges());

        var image = new BufferedImage(900, 520, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        editor.printAll(g);
        g.dispose();
        check(image.getRGB(450, 260) != 0, "Editor lässt sich zeichnen");
    }

    private static void rolesPanel() {
        var roles = GraphRoles.AUTO.with(Role.EDGES, "adj").withFormat(EdgeFormat.ADJACENCY_LIST)
                .with(Role.VISITED, GraphRoles.NONE);
        var panel = new GraphDialogs.RolesPanel(roles, List.of("adj", "queue", "dist"));
        check(panel.roles().equals(roles), "Dialog gibt die Zuordnung unverändert zurück: " + panel.roles().toProperties());
        panel.box(Role.NODES).setSelectedItem("queue");
        panel.box(Role.VISITED).setSelectedItem(GraphDialogs.AUTOMATIC);
        panel.box(Role.DISTANCE).setSelectedItem("dist");
        panel.formatBox().setSelectedItem(EdgeFormat.MATRIX);
        var edited = panel.roles();
        check("queue".equals(edited.binding(Role.NODES)) && edited.binding(Role.VISITED) == null
                && "dist".equals(edited.binding(Role.DISTANCE)) && edited.format() == EdgeFormat.MATRIX
                && "adj".equals(edited.binding(Role.EDGES)), "Dialog übernimmt Änderungen: " + edited.toProperties());
        check(GraphDialogs.variableNames(List.of()).isEmpty(), "Variablenliste ohne Lauf");
    }

    private static void painting() {
        var result = new TraceRunner().run("""
                import java.util.*;
                public class Main {
                    public static void main(String[] args) {
                        Map<String, List<String>> adj = new LinkedHashMap<>();
                        adj.put("S", new ArrayList<>(List.of("T", "U")));
                        adj.put("T", new ArrayList<>(List.of("V")));
                        adj.put("U", new ArrayList<>(List.of("V")));
                        adj.put("V", new ArrayList<>());
                        Set<String> besucht = new LinkedHashSet<>(List.of("S", "T"));
                        Queue<String> queue = new ArrayDeque<>(List.of("U"));
                        Map<String, Integer> dist = new LinkedHashMap<>();
                        dist.put("S", 0);
                        dist.put("T", 3);
                        String node = "T";
                        System.out.println(adj.size());
                    }
                }
                """, "Main.java", GraphSpec.sample());
        check(result.message().endsWith("Schritte aufgezeichnet."), result.message());
        var step = result.steps().getLast();
        check(GraphDialogs.variableNames(result.steps()).containsAll(List.of("adj", "besucht", "queue", "dist", "node")),
                "Variablenliste: " + GraphDialogs.variableNames(result.steps()));

        var graph = new GraphCanvas();
        graph.setSize(520, 420);
        var plain = paint(graph, GraphSpec.sample(), step);
        check(graph.view().values().get("T").equals("3") && graph.view().visited().contains("T")
                && graph.view().frontier().equals(List.of("U")), "Automatische Rollen im Testgraphen: " + graph.view());
        check(!graph.view().derived() && graph.view().current().equals("T"), "Testgraph bleibt Grundlage");

        graph.roles(GraphRoles.AUTO.with(Role.EDGES, "adj").withFormat(EdgeFormat.ADJACENCY_LIST));
        var derived = paint(graph, GraphSpec.sample(), step);
        check(graph.view().derived() && graph.view().nodes().equals(List.of("S", "T", "U", "V"))
                && graph.view().frontier().equals(List.of("U")) && graph.view().values().get("T").equals("3"),
                "Programmgraph: " + graph.view());
        check(!sameImage(plain, derived), "Programmgraph sieht anders aus als der Testgraph");
        check(Set.copyOf(graph.view().visited()).equals(Set.of("S", "T")), "Besucht: " + graph.view().visited());

        graph.roles(GraphRoles.AUTO.with(Role.EDGES, "gibtEsNicht"));
        paint(graph, GraphSpec.sample(), step);
        check(graph.view().derived() && graph.view().nodes().isEmpty(), "Leerer Programmgraph wird ohne Fehler gezeichnet");
    }

    private static BufferedImage paint(GraphCanvas canvas, GraphSpec spec, codeatlas.model.Trace.Step step) {
        canvas.show(spec, step);
        var image = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        canvas.paint(g);
        g.dispose();
        return image;
    }

    private static boolean sameImage(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
            }
        }
        return true;
    }

    private static void click(double x, double y, int count) {
        click(new Point2D.Double(x, y), count);
    }

    private static void click(Point2D point, int count) {
        for (int i = 1; i <= count; i++) {
            mouse(MouseEvent.MOUSE_PRESSED, point, 0, i);
            mouse(MouseEvent.MOUSE_RELEASED, point, 0, i);
            mouse(MouseEvent.MOUSE_CLICKED, point, 0, i);
        }
    }

    private static void mouse(int id, Point2D point, int modifiers, int clicks) {
        int button = id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1;
        int mods = modifiers | (id == MouseEvent.MOUSE_DRAGGED || id == MouseEvent.MOUSE_PRESSED
                ? InputEvent.BUTTON1_DOWN_MASK : 0);
        canvas.dispatchEvent(new MouseEvent(canvas, id, System.currentTimeMillis(), mods,
                (int) Math.round(point.getX()), (int) Math.round(point.getY()), clicks, false, button));
    }

    private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> match) {
        for (Component component : parent.getComponents()) {
            if (type.isInstance(component) && match.test(type.cast(component))) return type.cast(component);
            if (component instanceof Container group) {
                T child = find(group, type, match);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layout(container);
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
