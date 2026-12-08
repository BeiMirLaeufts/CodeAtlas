package codeatlas.ui;

import codeatlas.model.GraphDraft;
import codeatlas.model.GraphSpec;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.JButton;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.BiFunction;

/**
 * Grafischer Editor für den Testgraphen.
 * Klick auf freie Fläche: neuer Knoten. Ziehen: Knoten verschieben. Umschalt+Ziehen (oder Modus
 * „Kante ziehen“): Kante von Knoten zu Knoten. Doppelklick: Knoten umbenennen, Kante gewichten.
 * Entf löscht die Auswahl, Rechtsklick öffnet ein Menü.
 */
final class GraphEditor extends JPanel {
    /** Abfrage eines Textes (Name, Gewicht). Tests ersetzen sie, damit kein Dialog erscheint. */
    interface Prompter extends BiFunction<String, String, String> {}

    private static final int MARGIN = 26;

    private GraphDraft draft;
    private final Canvas canvas = new Canvas();
    private final JTextArea text = new JTextArea(14, 22);
    private final JLabel status = Theme.label(" ", 12, false, Theme.MUTED);
    private final JCheckBox directed = new JCheckBox("Kanten gerichtet");
    private final JToggleButton edgeMode = new JToggleButton("Kante ziehen");
    private Prompter prompter = (title, initial) -> {
        Object answer = JOptionPane.showInputDialog(this, title, "Graph bearbeiten", JOptionPane.PLAIN_MESSAGE,
                null, null, initial);
        return answer == null ? null : answer.toString();
    };

    private final ArrayDeque<GraphSpec> undo = new ArrayDeque<>();
    private GraphSpec beforeDrag;
    private String selectedNode;
    private GraphSpec.Edge selectedEdge;
    private String dragNode;
    private String edgeFrom;
    private Point2D cursor;
    private boolean moved;
    private double grabX;
    private double grabY;

    GraphEditor(GraphSpec initial) {
        super(new BorderLayout(10, 8));
        setBackground(Theme.BG);
        draft = GraphDraft.of(initial);

        var tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        edgeMode.setFocusable(false);
        edgeMode.setFont(edgeMode.getFont().deriveFont(java.awt.Font.BOLD, 13f));
        edgeMode.setBorder(Theme.padding(8, 13, 8));
        edgeMode.addChangeListener(event -> {
            edgeMode.setBackground(edgeMode.isSelected() ? Theme.MINT : Theme.SURFACE);
            edgeMode.setForeground(edgeMode.isSelected() ? Theme.BG : Theme.TEXT);
        });
        edgeMode.setBackground(Theme.SURFACE);
        edgeMode.setForeground(Theme.TEXT);
        edgeMode.setToolTipText("Im Modus „Kante ziehen“ zieht schon ein einfaches Ziehen eine Kante.");
        directed.setOpaque(false);
        directed.setForeground(Theme.TEXT);
        directed.setSelected(draft().directed());
        directed.setFocusable(false);
        directed.addActionListener(event -> setDirected(directed.isSelected()));
        tools.add(edgeMode);
        tools.add(directed);
        tools.add(toolButton("Umbenennen", this::renameSelected));
        tools.add(toolButton("Startknoten", this::startSelected));
        tools.add(toolButton("Gewicht", this::weightSelected));
        tools.add(toolButton("Umkehren", this::reverseSelected));
        tools.add(toolButton("Löschen", this::deleteSelected));
        tools.add(toolButton("Rückgängig", this::undo));
        add(tools, BorderLayout.NORTH);

        canvas.setPreferredSize(new Dimension(520, 380));
        var border = Theme.card();
        border.add(canvas);
        add(border, BorderLayout.CENTER);

        text.setFont(Theme.MONO.deriveFont(13f));
        text.setBackground(Theme.PANEL);
        text.setForeground(Theme.TEXT);
        text.setCaretColor(Theme.TEXT);
        text.setBorder(Theme.padding(8, 8, 8));
        var side = new JPanel(new BorderLayout(0, 6));
        side.setOpaque(false);
        side.add(Theme.label("Text (Import und Export)", 13, true, Theme.TEXT), BorderLayout.NORTH);
        var textCard = Theme.card();
        textCard.add(Theme.scroll(text));
        textCard.setPreferredSize(new Dimension(250, 300));
        side.add(textCard);
        var textButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        textButtons.setOpaque(false);
        textButtons.add(toolButton("Text übernehmen", this::applyText));
        textButtons.add(toolButton("Datei laden …", this::importFile));
        textButtons.add(toolButton("Datei speichern …", this::exportFile));
        var south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.setOpaque(false);
        south.add(textButtons);
        side.add(south, BorderLayout.SOUTH);
        add(side, BorderLayout.EAST);

        var help = new JPanel();
        help.setLayout(new BoxLayout(help, BoxLayout.Y_AXIS));
        help.setOpaque(false);
        help.add(Theme.label("Klick auf freie Fläche: Knoten · Ziehen: verschieben · Umschalt+Ziehen: Kante · "
                + "Doppelklick: umbenennen / Gewicht · Entf: löschen · Rechtsklick: Menü", 12, false, Theme.MUTED));
        help.add(Box.createVerticalStrut(3));
        help.add(status);
        add(help, BorderLayout.SOUTH);

        canvas.setFocusable(true);
        canvas.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "delete");
        canvas.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "delete");
        canvas.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_Z,
                java.awt.event.InputEvent.CTRL_DOWN_MASK), "undo");
        canvas.getActionMap().put("undo", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                undo();
            }
        });
        canvas.getActionMap().put("delete", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                deleteSelected();
            }
        });
        var mouse = new Mouse();
        canvas.addMouseListener(mouse);
        canvas.addMouseMotionListener(mouse);
        changed();
        say("Klicke in die Fläche, um einen Knoten anzulegen.");
    }

    // ---- Zugriff für Dialog und Tests ---------------------------------------------------

    GraphDraft draft() {
        return draft;
    }

    JComponent canvas() {
        return canvas;
    }

    JTextArea textArea() {
        return text;
    }

    void prompter(Prompter prompter) {
        this.prompter = prompter;
    }

    String message() {
        return status.getText();
    }

    String selectedNode() {
        return selectedNode;
    }

    GraphSpec.Edge selectedEdge() {
        return selectedEdge;
    }

    /** Aktueller Graph; wirft IllegalArgumentException, wenn er ungültig ist. */
    GraphSpec result() {
        return draft().toSpec();
    }

    /** Pixelposition eines Knotens (für Tests und Treffererkennung). */
    Point2D pixel(String node) {
        var pos = draft().position(node);
        return new Point2D.Double(MARGIN + (canvas.getWidth() - 2 * MARGIN) * pos.x(),
                MARGIN + (canvas.getHeight() - 2 * MARGIN) * pos.y());
    }

    private double radius() {
        return Math.max(12, Math.min(22, Math.min(canvas.getWidth(), canvas.getHeight()) / 16.0));
    }

    private JButton toolButton(String title, Runnable action) {
        JButton button = Theme.compactButton(title, false);
        button.setFocusable(false);
        button.addActionListener(event -> action.run());
        return button;
    }

    // ---- Aktionen -----------------------------------------------------------------------

    private void say(String message) {
        status.setForeground(Theme.MUTED);
        status.setText(message.isEmpty() ? " " : message);
    }

    private void warn(String message) {
        status.setForeground(Theme.GOLD);
        status.setText(message);
    }

    private void changed() {
        text.setText(draft().nodes().isEmpty() ? "" : draft().toSpec().toText());
        text.setCaretPosition(0);
        directed.setSelected(draft().directed());
        canvas.repaint();
    }

    /** Zustand vor einer Änderung; null bei leerem Graphen. */
    private GraphSpec snapshot() {
        return draft().nodes().isEmpty() ? null : draft().toSpec();
    }

    private void remember(GraphSpec before) {
        undo.push(before == null ? EMPTY : before);
        while (undo.size() > 100) undo.removeLast();
    }

    private static final GraphSpec EMPTY = GraphSpec.parse("A", "", "A", false);

    /** Nimmt die letzte Änderung zurück. */
    void undo() {
        if (undo.isEmpty()) {
            warn("Nichts zum Rückgängigmachen.");
            return;
        }
        GraphSpec before = undo.pop();
        draft = before == EMPTY ? new GraphDraft() : GraphDraft.of(before);
        selectedNode = null;
        selectedEdge = null;
        changed();
        say("Letzte Änderung zurückgenommen.");
    }

    private void setDirected(boolean value) {
        remember(snapshot());
        draft().setDirected(value);
        selectedEdge = null;
        changed();
        say(value ? "Kanten sind jetzt gerichtet." : "Kanten sind jetzt ungerichtet.");
    }

    void renameSelected() {
        if (selectedNode == null) {
            warn("Zuerst einen Knoten auswählen.");
            return;
        }
        String answer = prompter.apply("Neuer Name für Knoten " + selectedNode + ":", selectedNode);
        if (answer == null) return;
        try {
            var before = snapshot();
            draft().rename(selectedNode, answer);
            remember(before);
            selectedNode = answer.strip();
            changed();
            say("Knoten umbenannt.");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void startSelected() {
        if (selectedNode == null) {
            warn("Zuerst einen Knoten auswählen.");
            return;
        }
        remember(snapshot());
        draft().setStart(selectedNode);
        changed();
        say("Startknoten: " + selectedNode);
    }

    void weightSelected() {
        if (selectedEdge == null) {
            warn("Zuerst eine Kante auswählen.");
            return;
        }
        String answer = prompter.apply("Gewicht der Kante " + selectedEdge.from() + "–" + selectedEdge.to()
                + " (ganze Zahl):", Integer.toString(selectedEdge.weight()));
        if (answer == null) return;
        try {
            int weight = Integer.parseInt(answer.strip());
            var before = snapshot();
            draft().setWeight(selectedEdge.from(), selectedEdge.to(), weight);
            remember(before);
            selectedEdge = new GraphSpec.Edge(selectedEdge.from(), selectedEdge.to(), weight);
            changed();
            say("Gewicht gesetzt.");
        } catch (NumberFormatException exception) {
            warn("Bitte eine ganze Zahl eingeben.");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void reverseSelected() {
        if (selectedEdge == null) {
            warn("Zuerst eine Kante auswählen.");
            return;
        }
        try {
            var before = snapshot();
            draft().reverseEdge(selectedEdge.from(), selectedEdge.to());
            remember(before);
            selectedEdge = new GraphSpec.Edge(selectedEdge.to(), selectedEdge.from(), selectedEdge.weight());
            changed();
            say(draft().directed() ? "Richtung umgekehrt." : "Die Kante ist ungerichtet; die Richtung zeigt sich erst bei gerichteten Graphen.");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void deleteSelected() {
        if (selectedNode != null || selectedEdge != null) remember(snapshot());
        if (selectedNode != null) {
            draft().removeNode(selectedNode);
            say("Knoten " + selectedNode + " mit seinen Kanten gelöscht.");
            selectedNode = null;
        } else if (selectedEdge != null) {
            draft().removeEdge(selectedEdge.from(), selectedEdge.to());
            say("Kante " + selectedEdge.from() + "–" + selectedEdge.to() + " gelöscht.");
            selectedEdge = null;
        } else {
            warn("Nichts ausgewählt.");
            return;
        }
        changed();
    }

    void applyText() {
        try {
            var before = snapshot();
            draft = GraphDraft.of(GraphSpec.fromText(text.getText()));
            remember(before);
            selectedNode = null;
            selectedEdge = null;
            changed();
            say("Text übernommen.");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    private void importFile() {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Graph-Text (*.txt, *.graph)", "txt", "graph"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            text.setText(Files.readString(chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8));
            applyText();
        } catch (IOException exception) {
            warn("Datei nicht lesbar: " + exception.getMessage());
        }
    }

    private void exportFile() {
        try {
            String content = result().toText();
            var chooser = new JFileChooser();
            chooser.setSelectedFile(new java.io.File("graph.txt"));
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            Files.writeString(chooser.getSelectedFile().toPath(), content, StandardCharsets.UTF_8);
            say("Graph gespeichert.");
        } catch (IOException | IllegalArgumentException exception) {
            warn("Speichern nicht möglich: " + exception.getMessage());
        }
    }

    // ---- Treffer ------------------------------------------------------------------------

    private String nodeAt(Point2D point) {
        String best = null;
        double nearest = Double.MAX_VALUE;
        for (String node : draft().nodes()) {
            double distance = pixel(node).distance(point);
            if (distance <= radius() + 3 && distance < nearest) {
                best = node;
                nearest = distance;
            }
        }
        return best;
    }

    private GraphSpec.Edge edgeAt(Point2D point) {
        GraphSpec.Edge best = null;
        double nearest = 7;
        for (var edge : draft().edges()) {
            double distance = Line2D.ptSegDist(pixel(edge.from()).getX(), pixel(edge.from()).getY(),
                    pixel(edge.to()).getX(), pixel(edge.to()).getY(), point.getX(), point.getY());
            if (distance < nearest) {
                best = edge;
                nearest = distance;
            }
        }
        return best;
    }

    private void showMenu(MouseEvent event, String node, GraphSpec.Edge edge) {
        var menu = new JPopupMenu();
        if (node != null) {
            selectedNode = node;
            selectedEdge = null;
            menu.add(item("Umbenennen …", this::renameSelected));
            menu.add(item("Als Startknoten", this::startSelected));
            menu.add(item("Knoten löschen", this::deleteSelected));
        } else if (edge != null) {
            selectedEdge = edge;
            selectedNode = null;
            menu.add(item("Gewicht …", this::weightSelected));
            menu.add(item("Richtung umkehren", this::reverseSelected));
            menu.add(item("Kante löschen", this::deleteSelected));
        } else {
            return;
        }
        canvas.repaint();
        menu.show(canvas, event.getX(), event.getY());
    }

    private JMenuItem item(String title, Runnable action) {
        var item = new JMenuItem(title);
        item.addActionListener(event -> action.run());
        return item;
    }

    // ---- Maus ---------------------------------------------------------------------------

    private final class Mouse extends MouseAdapter {
        @Override
        public void mousePressed(MouseEvent event) {
            canvas.requestFocusInWindow();
            Point2D point = event.getPoint();
            String node = nodeAt(point);
            moved = false;
            dragNode = null;
            edgeFrom = null;
            if (event.isPopupTrigger() || SwingUtilities.isRightMouseButton(event)) {
                showMenu(event, node, node == null ? edgeAt(point) : null);
                return;
            }
            if (node == null) return;
            selectedNode = node;
            selectedEdge = null;
            if (edgeMode.isSelected() || event.isShiftDown()) {
                edgeFrom = node;
                cursor = point;
            } else {
                dragNode = node;
                beforeDrag = snapshot();
                grabX = pixel(node).getX() - point.getX();
                grabY = pixel(node).getY() - point.getY();
            }
            canvas.repaint();
        }

        @Override
        public void mouseDragged(MouseEvent event) {
            if (dragNode != null) {
                moved = true;
                double width = Math.max(1, canvas.getWidth() - 2 * MARGIN);
                double height = Math.max(1, canvas.getHeight() - 2 * MARGIN);
                draft().move(dragNode, (event.getX() + grabX - MARGIN) / width, (event.getY() + grabY - MARGIN) / height);
                canvas.repaint();
            } else if (edgeFrom != null) {
                moved = true;
                cursor = event.getPoint();
                canvas.repaint();
            }
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            if (edgeFrom != null && moved) {
                String target = nodeAt(event.getPoint());
                if (target != null && !target.equals(edgeFrom)) {
                    try {
                        var before = snapshot();
                        draft().addEdge(edgeFrom, target, 1);
                        remember(before);
                        selectedNode = null;
                        selectedEdge = draft().edges().getLast();
                        say("Kante " + edgeFrom + (draft().directed() ? " → " : "–") + target
                                + " angelegt. Doppelklick setzt das Gewicht.");
                        changed();
                    } catch (IllegalArgumentException exception) {
                        warn(exception.getMessage());
                    }
                } else if (target == null) {
                    say("Kante abgebrochen: Zielknoten fehlt.");
                }
            } else if (dragNode != null && moved) {
                remember(beforeDrag);
                changed();
            }
            edgeFrom = null;
            dragNode = null;
            canvas.repaint();
        }

        @Override
        public void mouseClicked(MouseEvent event) {
            if (moved || event.isPopupTrigger() || SwingUtilities.isRightMouseButton(event)) return;
            Point2D point = event.getPoint();
            String node = nodeAt(point);
            if (node != null) {
                selectedNode = node;
                selectedEdge = null;
                if (event.getClickCount() >= 2) renameSelected();
                else say("Knoten " + node + " ausgewählt.");
                canvas.repaint();
                return;
            }
            GraphSpec.Edge edge = edgeAt(point);
            if (edge != null) {
                selectedEdge = edge;
                selectedNode = null;
                if (event.getClickCount() >= 2) weightSelected();
                else say("Kante " + edge.from() + "–" + edge.to() + " ausgewählt.");
                canvas.repaint();
                return;
            }
            try {
                double width = Math.max(1, canvas.getWidth() - 2 * MARGIN);
                double height = Math.max(1, canvas.getHeight() - 2 * MARGIN);
                var before = snapshot();
                String name = draft().addNode((event.getX() - MARGIN) / width, (event.getY() - MARGIN) / height);
                remember(before);
                selectedNode = name;
                selectedEdge = null;
                changed();
                say("Knoten " + name + " angelegt.");
            } catch (IllegalArgumentException exception) {
                warn(exception.getMessage());
            }
        }
    }

    // ---- Zeichnen -----------------------------------------------------------------------

    private final class Canvas extends JComponent {
        Canvas() {
            setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            double radius = radius();
            boolean directedGraph = draft().directed();
            for (var edge : draft().edges()) {
                boolean selected = edge.equals(selectedEdge);
                double offset = directedGraph && draft().hasEdge(edge.to(), edge.from()) ? 5 : 0;
                GraphPainter.edge(g, pixel(edge.from()), pixel(edge.to()), radius, offset,
                        selected ? Theme.GOLD : Theme.edgeLine(), selected ? 3.2f : 2f, directedGraph,
                        edge.weight() == 1 ? null : Integer.toString(edge.weight()));
            }
            if (edgeFrom != null && cursor != null && draft().position(edgeFrom) != null) {
                Point2D from = pixel(edgeFrom);
                g.setColor(Theme.GOLD);
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f,
                        new float[] {6f, 5f}, 0f));
                g.draw(new Line2D.Double(from, cursor));
            }
            for (String node : draft().nodes()) {
                Point2D point = pixel(node);
                boolean selected = node.equals(selectedNode);
                boolean start = node.equals(draft().start());
                if (selected) {
                    g.setColor(Theme.GOLD_SURFACE.brighter());
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(GraphPainter.circle(point, radius + 5));
                }
                GraphPainter.node(g, point, radius, node, selected ? Theme.GOLD_SURFACE : Theme.SURFACE,
                        selected ? Theme.GOLD : start ? Theme.BLUE : Theme.DIM, start ? 2.4f : 1.4f);
                if (start) GraphPainter.caption(g, point, radius, "Start", Theme.BLUE);
            }
            if (draft().nodes().isEmpty()) {
                g.setFont(Theme.label("", 14, false, Theme.MUTED).getFont());
                g.setColor(Theme.MUTED);
                g.drawString("Klicke hier, um den ersten Knoten anzulegen.", 24, 36);
            }
            g.dispose();
        }
    }
}
