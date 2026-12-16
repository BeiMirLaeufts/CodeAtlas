package codeatlas.ui;

import codeatlas.model.GraphDraft;
import codeatlas.model.GraphSpec;
import codeatlas.model.GraphSpec.Mode;
import codeatlas.model.Trees;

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
import javax.swing.ButtonGroup;
import javax.swing.JTextField;
import javax.swing.Timer;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Grafischer Editor für den Testgraphen.
 * Klick auf freie Fläche: neuer Knoten. Ziehen: Knoten verschieben. Umschalt+Ziehen (oder Modus
 * „Kante ziehen“): Kante von Knoten zu Knoten. Doppelklick: Knoten umbenennen, Kante gewichten.
 * Entf löscht die Auswahl, Rechtsklick öffnet ein Menü.
 * Oben schaltet man zwischen Graph, Baum und binärem Suchbaum um; die Baum-Modi erlauben nur
 * Änderungen, die einen Baum erhalten, und ordnen die Knoten nach jeder Strukturänderung neu an.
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

    /** Zustand für Rückgängig: Graph (null, wenn leer) und Modus. */
    private record State(GraphSpec spec, Mode mode) {}

    private final ArrayDeque<State> undo = new ArrayDeque<>();
    private State beforeDrag;
    private final JToggleButton graphMode = modeButton("Graph");
    private final JToggleButton treeMode = modeButton("Baum");
    private final JToggleButton bstMode = modeButton("Binärer Suchbaum");
    private final java.awt.CardLayout toolCards = new java.awt.CardLayout();
    private final JPanel toolHolder = new JPanel(toolCards);
    private final JLabel help = Theme.label(" ", 12, false, Theme.MUTED);
    private final JLabel info = Theme.label(" ", 13, true, Theme.TEXT);
    private final JTextField values = TheoryUi.field("", 14);
    private final Random random = new Random();
    private Predicate<String> codeSink;
    private Trees.Bst bst = new Trees.Bst();
    private final JCheckBox avl = new JCheckBox("AVL ausgleichen");
    private final JButton avlNext = Theme.compactButton("Rotation ▶", true);
    /** Noch auszuführende Einfüge- (positiv markiert) bzw. Löschvorgänge im AVL-Modus. */
    private record AvlOp(boolean insert, int value) {}
    private final ArrayDeque<AvlOp> avlQueue = new ArrayDeque<>();
    private final List<String> avlLog = new ArrayList<>();
    private List<String> highlight = List.of();
    private int highlightShown;
    private boolean highlightFound;
    private final Timer animation = new Timer(380, event -> {
        if (highlightShown < highlight.size()) highlightShown++;
        else ((Timer) event.getSource()).stop();
        repaint();
    });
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

        var tools = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 8, 4));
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

        var treeTools = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 8, 4));
        treeTools.setOpaque(false);
        treeTools.add(toolButton("Kind hinzufügen", this::addChild, "Hängt ein Kind an den gewählten Knoten (Einfg oder Doppelklick auf freie Fläche)."));
        treeTools.add(toolButton("◀ Nach links", () -> moveChild(-1), "Kind unter seinen Geschwistern nach links (Strg+←). Die Tiefensuche besucht Kinder von links nach rechts."));
        treeTools.add(toolButton("Nach rechts ▶", () -> moveChild(1), "Kind unter seinen Geschwistern nach rechts (Strg+→)."));
        treeTools.add(toolButton("Umbenennen", this::renameSelected));
        treeTools.add(toolButton("Als Wurzel", this::startSelected, "Die Wurzel ist zugleich der Startknoten."));
        treeTools.add(toolButton("Teilbaum löschen", this::deleteSelected, "Löscht den Knoten mit allen Nachfahren (Entf)."));
        treeTools.add(toolButton("Neu anordnen", this::relayout));
        treeTools.add(toolButton("Rückgängig", this::undo));

        var bstTools = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 8, 4));
        bstTools.setOpaque(false);
        values.setToolTipText("Eine oder mehrere ganze Zahlen, z. B. 50 30 70 20 40");
        values.addActionListener(event -> insertValues());
        bstTools.add(Theme.label("Zahlen:", 13, true, Theme.TEXT));
        bstTools.add(values);
        bstTools.add(toolButton("Einfügen", this::insertValues));
        bstTools.add(toolButton("Suchen", this::searchValue));
        bstTools.add(toolButton("Löschen", this::deleteValues));
        bstTools.add(toolButton("Zufällig", this::randomTree, "Zehn zufällige Zahlen in zufälliger Reihenfolge"));
        bstTools.add(toolButton("Entartet (sortiert einfügen)", this::degenerateTree,
                "Sortiert eingefügt wird der Suchbaum zur Liste."));
        bstTools.add(toolButton("Leeren", this::clearBst));
        bstTools.add(toolButton("Als Java-Code übernehmen", this::transferCode,
                "Erzeugt ein Programm mit Klasse Knoten, das die Werte in derselben Reihenfolge einfügt."));
        avl.setOpaque(false);
        avl.setForeground(Theme.TEXT);
        avl.setFocusable(false);
        avl.setToolTipText("Nach jedem Einfügen und Löschen wird der Baum mit Rotationen wieder AVL-ausgeglichen – "
                + "Schritt für Schritt mit »Rotation ▶«. Die Zahlen an den Knoten sind die Balancefaktoren (links − rechts).");
        avl.addActionListener(event -> avlToggled());
        avlNext.setFocusable(false);
        avlNext.setEnabled(false);
        avlNext.setToolTipText("Führt die nächste Rotation aus.");
        avlNext.addActionListener(event -> avlStep());
        var avlRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        avlRow.setOpaque(false);
        avlRow.add(avl);
        avlRow.add(avlNext);
        avlRow.add(toolButton("Heap …", () -> HeapPanel.open(this, codeSink),
                "Eigenes Werkzeug für Max-/Min-Heaps mit Array-Ansicht und Heapsort."));
        var bstBox = new JPanel();
        bstBox.setLayout(new BoxLayout(bstBox, BoxLayout.Y_AXIS));
        bstBox.setOpaque(false);
        bstTools.setAlignmentX(LEFT_ALIGNMENT);
        avlRow.setAlignmentX(LEFT_ALIGNMENT);
        bstBox.add(bstTools);
        bstBox.add(avlRow);
        bstTools.add(toolButton("Rückgängig", this::undo));

        toolHolder.setOpaque(false);
        toolHolder.add(tools, Mode.GRAPH.name());
        toolHolder.add(treeTools, Mode.TREE.name());
        toolHolder.add(bstBox, Mode.BST.name());
        var modes = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        modes.setOpaque(false);
        var group = new ButtonGroup();
        for (var button : List.of(graphMode, treeMode, bstMode)) {
            group.add(button);
            modes.add(button);
        }
        graphMode.addActionListener(event -> switchMode(Mode.GRAPH));
        treeMode.addActionListener(event -> switchMode(Mode.TREE));
        bstMode.addActionListener(event -> switchMode(Mode.BST));
        var north = new JPanel(new BorderLayout(0, 6));
        north.setOpaque(false);
        north.add(modes, BorderLayout.NORTH);
        north.add(toolHolder, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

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

        var footer = new JPanel();
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setOpaque(false);
        footer.add(info);
        footer.add(Box.createVerticalStrut(3));
        footer.add(help);
        footer.add(Box.createVerticalStrut(3));
        footer.add(status);
        add(footer, BorderLayout.SOUTH);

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
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_INSERT, 0), "child", this::addChild);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, java.awt.event.InputEvent.CTRL_DOWN_MASK), "left", () -> moveChild(-1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, java.awt.event.InputEvent.CTRL_DOWN_MASK), "right", () -> moveChild(1));
        canvas.getActionMap().put("delete", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                deleteSelected();
            }
        });
        var mouse = new Mouse();
        canvas.addMouseListener(mouse);
        canvas.addMouseMotionListener(mouse);
        if (mode() == Mode.BST) bst = Trees.Bst.of(draft.toSpec());
        changed();
        say(mode() == Mode.GRAPH ? "Klicke in die Fläche, um einen Knoten anzulegen."
                : "Wähle einen Knoten und füge Kinder hinzu.");
    }

    private void bind(KeyStroke key, String name, Runnable action) {
        canvas.getInputMap(WHEN_FOCUSED).put(key, name);
        canvas.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (mode() == Mode.TREE) action.run();
            }
        });
    }

    private JToggleButton modeButton(String title) {
        var button = new JToggleButton(title);
        button.setFocusable(false);
        button.setFont(button.getFont().deriveFont(java.awt.Font.BOLD, 13f));
        button.setBorder(Theme.padding(7, 14, 7));
        button.addChangeListener(event -> {
            button.setBackground(button.isSelected() ? Theme.MINT : Theme.SURFACE);
            button.setForeground(button.isSelected() ? Theme.BG : Theme.TEXT);
        });
        button.setBackground(Theme.SURFACE);
        button.setForeground(Theme.TEXT);
        return button;
    }

    // ---- Zugriff für Dialog und Tests ---------------------------------------------------

    GraphDraft draft() {
        return draft;
    }

    Mode mode() {
        return draft.mode();
    }

    String info() {
        return info.getText();
    }

    JTextField valueField() {
        return values;
    }

    Trees.Bst bst() {
        return bst;
    }

    List<String> highlight() {
        return highlight;
    }

    void select(String node) {
        selectedNode = node;
        selectedEdge = null;
        canvas.repaint();
    }

    /** Ziel für „Als Java-Code übernehmen“: liefert false, wenn der Nutzer das Ersetzen ablehnt. */
    void codeSink(Predicate<String> sink) {
        codeSink = sink;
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

    private JButton toolButton(String title, Runnable action, String tip) {
        JButton button = toolButton(title, action);
        button.setToolTipText(tip);
        return button;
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
        text.setText(draft().nodes().isEmpty() ? (mode() == Mode.GRAPH ? "" : "modus " + mode().keyword() + "\n")
                : draft().toSpec().toText());
        text.setCaretPosition(0);
        directed.setSelected(draft().directed());
        Mode mode = mode();
        (mode == Mode.GRAPH ? graphMode : mode == Mode.TREE ? treeMode : bstMode).setSelected(true);
        toolCards.show(toolHolder, mode.name());
        help.setText(switch (mode) {
            case GRAPH -> "Klick auf freie Fläche: Knoten · Ziehen: verschieben · Umschalt+Ziehen: Kante · "
                    + "Doppelklick: umbenennen / Gewicht · Entf: löschen · Rechtsklick: Menü";
            case TREE -> "Knoten wählen · Doppelklick auf freie Fläche oder Einfg: Kind anhängen · Doppelklick auf Knoten: "
                    + "umbenennen · Strg+←/→: Kinder umordnen · Entf: Teilbaum löschen";
            case BST -> "Zahlen eintippen und Enter · Klick auf Knoten übernimmt seinen Wert · "
                    + "gestrichelt: fehlendes Kind (links kleiner, rechts größer)";
        });
        info.setText(infoText());
        canvas.repaint();
    }

    private String infoText() {
        if (mode() == Mode.GRAPH) return " ";
        if (mode() == Mode.BST) {
            var shape = bst.shape();
            return shape.describe() + (bst.isEmpty() ? "" : " · " + bst.balanceText());
        }
        if (draft().nodes().isEmpty()) return "Leerer Baum · Doppelklick in die Fläche legt die Wurzel an";
        var tree = Trees.Tree.of(draft().toSpec());
        String chosen = selectedNode != null && tree.contains(selectedNode)
                ? " · " + selectedNode + ": Tiefe " + tree.depth(selectedNode) : "";
        return "Wurzel " + tree.root() + " · " + tree.shape().describe() + chosen;
    }

    /** Zustand vor einer Änderung. */
    private State snapshot() {
        return new State(draft().nodes().isEmpty() ? null : draft().toSpec(), mode());
    }

    private void remember(State before) {
        undo.push(before);
        while (undo.size() > 100) undo.removeLast();
    }

    private static GraphDraft empty(Mode mode) {
        var draft = new GraphDraft();
        draft.setMode(mode);
        return draft;
    }

    /** Übernimmt einen neuen Baumzustand (null = leer) und ersetzt dabei manuelle Positionen. */
    private void structure(GraphSpec spec, Mode mode) {
        draft = spec == null ? empty(mode) : GraphDraft.of(spec);
        changed();
    }

    /** Nimmt die letzte Änderung zurück. */
    void undo() {
        if (undo.isEmpty()) {
            warn("Nichts zum Rückgängigmachen.");
            return;
        }
        State before = undo.pop();
        avlQueue.clear();
        avlNext.setEnabled(false);
        draft = before.spec() == null ? empty(before.mode()) : GraphDraft.of(before.spec());
        bst = before.mode() == Mode.BST && before.spec() != null ? Trees.Bst.of(before.spec()) : new Trees.Bst();
        clearHighlight();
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
        if (mode() == Mode.BST) {
            warn("Im Suchbaum sind die Knotennamen die Zahlen selbst; lösche den Wert und füge einen neuen ein.");
            return;
        }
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
        if (mode() == Mode.BST) {
            warn("Im Suchbaum ergibt sich die Wurzel aus der Einfügereihenfolge.");
            return;
        }
        if (mode() == Mode.TREE) {
            var before = snapshot();
            var tree = Trees.Tree.of(draft().toSpec());
            if (selectedNode.equals(tree.root())) {
                say(selectedNode + " ist schon die Wurzel.");
                return;
            }
            tree.makeRoot(selectedNode);
            remember(before);
            structure(tree.toSpec(), Mode.TREE);
            say("Neue Wurzel (und Startknoten): " + selectedNode + ". Die Kanten auf dem Weg dorthin zeigen jetzt nach unten.");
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
        if (mode() == Mode.BST) {
            if (selectedNode == null) {
                warn("Zuerst einen Knoten auswählen oder eine Zahl eintippen.");
                return;
            }
            values.setText(selectedNode);
            deleteValues();
            return;
        }
        if (mode() == Mode.TREE) {
            if (selectedNode == null) {
                warn("Zuerst einen Knoten auswählen.");
                return;
            }
            var before = snapshot();
            var tree = Trees.Tree.of(draft().toSpec());
            int count = tree.removeSubtree(selectedNode);
            remember(before);
            say(count == 1 ? "Blatt " + selectedNode + " gelöscht." : "Teilbaum ab " + selectedNode + " gelöscht ("
                    + count + " Knoten).");
            selectedNode = null;
            structure(tree.isEmpty() ? null : tree.toSpec(), Mode.TREE);
            return;
        }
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
            var spec = GraphSpec.fromText(text.getText(), mode());
            var next = GraphDraft.of(spec);
            if (spec.mode() == Mode.BST) bst = Trees.Bst.of(spec);
            draft = next;
            remember(before);
            selectedNode = null;
            selectedEdge = null;
            clearHighlight();
            changed();
            say("Text übernommen" + (spec.mode() == Mode.GRAPH ? "." : " (" + spec.mode().label() + ")."));
        } catch (IllegalArgumentException exception) {
            warn((mode() == Mode.GRAPH ? "" : "Kein gültiger " + mode().label() + ": ") + exception.getMessage());
        }
    }

    // ---- Baum und Suchbaum ----------------------------------------------------------------

    /** Wechselt den Modus; ein Graph, der kein Baum ist, bleibt mit einer Meldung im Graph-Modus. */
    void switchMode(Mode target) {
        if (target == mode()) {
            changed();
            return;
        }
        var before = snapshot();
        clearHighlight();
        selectedEdge = null;
        if (target == Mode.GRAPH) {
            remember(before);
            for (String node : draft().nodes()) draft().removeEdge(node, GraphSpec.PLACEHOLDER);
            draft().setMode(Mode.GRAPH);
            changed();
            say("Graph-Modus: alle Kanten frei bearbeitbar. Die Baumkanten bleiben gerichtet.");
            return;
        }
        if (target == Mode.TREE) {
            try {
                var spec = before.spec() == null ? null : Trees.Tree.of(before.spec()).toSpec();
                remember(before);
                structure(spec, Mode.TREE);
                say("Baum-Modus: Kanten zeigen vom Eltern- zum Kindknoten, die Wurzel ist der Startknoten.");
            } catch (IllegalArgumentException exception) {
                changed();
                warn("Dieser Graph ist kein Baum: " + exception.getMessage());
            }
            return;
        }
        remember(before);
        try {
            bst = before.spec() == null ? new Trees.Bst() : Trees.Bst.of(before.spec().withMode(Mode.GRAPH));
            structure(bst.isEmpty() ? null : bst.toSpec(), Mode.BST);
            say("Binärer Suchbaum: Zahlen eingeben und einfügen.");
        } catch (IllegalArgumentException exception) {
            bst = new Trees.Bst();
            selectedNode = null;
            structure(null, Mode.BST);
            say("Neuer leerer Suchbaum (der bisherige Graph ist keiner; Rückgängig holt ihn zurück).");
        }
    }

    void addChild() {
        if (mode() != Mode.TREE) return;
        var tree = draft().nodes().isEmpty() ? new Trees.Tree() : Trees.Tree.of(draft().toSpec());
        String parent = selectedNode != null && tree.contains(selectedNode) ? selectedNode : tree.root();
        try {
            var before = snapshot();
            String name = tree.addChild(parent);
            remember(before);
            selectedNode = name;
            structure(tree.toSpec(), Mode.TREE);
            say(parent == null ? "Wurzel " + name + " angelegt." : "Kind " + name + " an " + parent
                    + " angehängt; das Baum-Layout ordnet die Knoten neu an.");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void moveChild(int delta) {
        if (mode() != Mode.TREE) return;
        if (selectedNode == null) {
            warn("Zuerst ein Kind auswählen.");
            return;
        }
        var before = snapshot();
        var tree = Trees.Tree.of(draft().toSpec());
        if (!tree.moveChild(selectedNode, delta)) {
            warn(tree.parent(selectedNode) == null ? "Die Wurzel hat keine Geschwister."
                    : selectedNode + " steht schon ganz " + (delta < 0 ? "links." : "rechts."));
            return;
        }
        remember(before);
        structure(tree.toSpec(), Mode.TREE);
        say("Reihenfolge der Kinder von " + tree.parent(selectedNode) + ": "
                + String.join(", ", tree.children(tree.parent(selectedNode))) + " (so besucht sie die Tiefensuche).");
    }

    void relayout() {
        if (draft().nodes().isEmpty()) return;
        var before = snapshot();
        remember(before);
        structure(mode() == Mode.BST ? bst.toSpec() : Trees.Tree.of(draft().toSpec()).toSpec(), mode());
        say("Knoten neu angeordnet.");
    }

    private List<Integer> parseValues() {
        String raw = values.getText().strip();
        if (raw.isEmpty()) throw new IllegalArgumentException("Bitte Zahlen eintippen, z. B. 50 30 70 20 40.");
        var result = new ArrayList<Integer>();
        for (String token : raw.split("[,;\\s]+")) {
            try {
                result.add(Integer.parseInt(token));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("„" + token + "“ ist keine ganze Zahl.");
            }
        }
        return result;
    }

    private void bstChanged(State before, String message) {
        remember(before);
        selectedNode = null;
        structure(bst.isEmpty() ? null : bst.toSpec(), Mode.BST);
        say(message);
    }

    void insertValues() {
        if (mode() != Mode.BST) return;
        if (avl.isSelected()) {
            try {
                startAvl(parseValues().stream().map(v -> new AvlOp(true, v)).toList());
                values.setText("");
            } catch (IllegalArgumentException exception) {
                warn(exception.getMessage());
            }
            return;
        }
        try {
            var before = snapshot();
            var added = new ArrayList<String>();
            var problems = new ArrayList<String>();
            List<Integer> path = List.of();
            for (int value : parseValues()) {
                try {
                    path = bst.insert(value);
                    added.add(Integer.toString(value));
                } catch (IllegalArgumentException exception) {
                    problems.add(exception.getMessage());
                }
            }
            if (!added.isEmpty()) {
                bstChanged(before, "Eingefügt: " + String.join(" ", added) + " · Weg für " + path.getLast() + ": "
                        + String.join(" → ", path.stream().map(String::valueOf).toList())
                        + (path.size() == 1 ? " (neue Wurzel)" : ""));
                animate(path, true);
                values.setText("");
            }
            if (!problems.isEmpty()) warn(String.join(" ", problems));
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void searchValue() {
        if (mode() != Mode.BST) return;
        try {
            int value = parseValues().getFirst();
            var search = bst.search(value);
            animate(search.path(), search.found());
            String path = String.join(" → ", search.path().stream().map(String::valueOf).toList());
            if (search.found()) {
                say(value + " gefunden nach " + search.path().size() + " Vergleichen: " + path);
            } else if (search.path().isEmpty()) {
                say("Der Baum ist leer; " + value + " ist nicht enthalten.");
            } else {
                int last = search.path().getLast();
                say(value + " nicht gefunden: " + path + ". Hier müsste es als " + (value < last ? "linkes" : "rechtes")
                        + " Kind von " + last + " stehen.");
            }
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void deleteValues() {
        if (mode() != Mode.BST) return;
        try {
            var before = snapshot();
            var wanted = parseValues();
            for (int value : wanted) {
                if (!bst.contains(value)) throw new IllegalArgumentException("Der Wert " + value + " ist nicht im Baum.");
            }
            if (avl.isSelected()) {
                startAvl(wanted.stream().map(v -> new AvlOp(false, v)).toList());
                values.setText("");
                return;
            }
            var texts = new ArrayList<String>();
            for (int value : wanted) texts.add(bst.delete(value));
            bstChanged(before, String.join(" ", texts));
            clearHighlight();
            values.setText("");
        } catch (IllegalArgumentException exception) {
            warn(exception.getMessage());
        }
    }

    void randomTree() {
        if (mode() != Mode.BST) return;
        var before = snapshot();
        bst.clear();
        var pool = new ArrayList<Integer>();
        for (int i = 1; i < 100; i++) pool.add(i);
        java.util.Collections.shuffle(pool, random);
        var used = pool.subList(0, 10);
        for (int value : used) bst.insert(value);
        bstChanged(before, "Zufällige Reihenfolge: " + String.join(" ", used.stream().map(String::valueOf).toList())
                + ". Meist bleibt der Baum recht flach.");
        clearHighlight();
    }

    void degenerateTree() {
        if (mode() != Mode.BST) return;
        if (avl.isSelected()) {
            var ops = new ArrayList<AvlOp>();
            for (int value = 10; value <= 80; value += 10) ops.add(new AvlOp(true, value));
            var before = snapshot();
            bst.clear();
            startAvl(ops);
            undo.pop();
            remember(before);
            return;
        }
        var before = snapshot();
        bst.clear();
        for (int value = 10; value <= 80; value += 10) bst.insert(value);
        bstChanged(before, "Sortiert eingefügt (10 20 … 80): Jeder Wert wird rechtes Kind des vorigen – "
                + "der Baum ist zur Liste entartet, Suchen dauert so lange wie in einer Liste.");
        clearHighlight();
    }

    void clearBst() {
        if (mode() != Mode.BST) return;
        var before = snapshot();
        bst.clear();
        bstChanged(before, "Suchbaum geleert.");
        clearHighlight();
    }

    void transferCode() {
        if (mode() != Mode.BST) return;
        if (bst.isEmpty()) {
            warn("Der Suchbaum ist leer; erst Zahlen einfügen.");
            return;
        }
        if (codeSink == null) {
            warn("Hier lässt sich kein Code übernehmen.");
            return;
        }
        if (codeSink.test(bst.javaCode())) {
            say("Java-Code mit Klasse Knoten übernommen (Werte " + String.join(" ",
                    bst.insertionOrder().stream().map(String::valueOf).toList())
                    + "). Dialog schließen und ausführen: Strukturansicht und Aufrufbaum zeigen, wie der Baum entsteht.");
        } else {
            say("Code nicht ersetzt.");
        }
    }

    // ---- AVL ----------------------------------------------------------------------------

    boolean avlEnabled() {
        return avl.isSelected();
    }

    void setAvl(boolean on) {
        avl.setSelected(on);
        avlToggled();
    }

    boolean avlPending() {
        return avlNext.isEnabled();
    }

    private void avlToggled() {
        avlQueue.clear();
        avlLog.clear();
        clearHighlight();
        if (avl.isSelected() && mode() == Mode.BST && !bst.isEmpty() && bst.plannedRotation() != null) {
            remember(snapshot());
            avlContinue();
        } else {
            avlNext.setEnabled(false);
            changed();
            say(avl.isSelected() ? "AVL-Modus: Nach dem Einfügen und Löschen wird ausgeglichen. Zahlen an den Knoten: Balancefaktor (Höhe links − Höhe rechts)."
                    : "AVL-Ausgleich aus: normaler Suchbaum.");
        }
    }

    private void startAvl(List<AvlOp> ops) {
        avlQueue.clear();
        avlLog.clear();
        avlQueue.addAll(ops);
        remember(snapshot());
        clearHighlight();
        avlContinue();
    }

    /** Arbeitet die Warteschlange ab, bis eine Rotation ansteht (dann wartet sie auf »Rotation ▶«). */
    private void avlContinue() {
        while (true) {
            String planned = bst.plannedText();
            if (planned != null) {
                avlNext.setEnabled(true);
                refreshBst();
                sayWrapped(lastLog() + "AVL-Bedingung verletzt! " + planned + " Weiter mit »Rotation ▶«.");
                avlLog.clear();
                return;
            }
            if (avlQueue.isEmpty()) break;
            var op = avlQueue.poll();
            try {
                if (op.insert()) {
                    var path = bst.insert(op.value());
                    avlLog.add("Eingefügt: " + op.value() + " (Weg " + String.join(" → ", path.stream().map(String::valueOf).toList()) + ").");
                } else {
                    avlLog.add(bst.delete(op.value()));
                }
            } catch (IllegalArgumentException exception) {
                avlLog.add(exception.getMessage());
            }
        }
        avlNext.setEnabled(false);
        refreshBst();
        sayWrapped(lastLog() + "Der Baum ist AVL-ausgeglichen (alle Balancefaktoren −1, 0 oder +1).");
        avlLog.clear();
    }

    /** Führt eine Rotation aus (Knopf »Rotation ▶«). */
    void avlStep() {
        if (mode() != Mode.BST) return;
        var step = bst.rotateStep();
        if (step == null) {
            avlContinue();
            return;
        }
        avlLog.add(step.explanation());
        String planned = bst.plannedText();
        if (planned != null) {
            refreshBst();
            sayWrapped(lastLog() + "Nächster Schritt: " + planned);
            avlLog.clear();
            return;
        }
        avlContinue();
    }

    /** Längere Meldung, die in der Statuszeile umbricht. */
    private void sayWrapped(String message) {
        status.setForeground(Theme.TEXT);
        int width = Math.max(300, getWidth() - 40);
        status.setText("<html><body style='width:" + width + "px'>" + message.replace("&", "&amp;").replace("<", "&lt;") + "</body></html>");
    }

    /** Letzter Eintrag des AVL-Protokolls (kurz halten, die Statuszeile ist einzeilig). */
    private String lastLog() {
        return avlLog.isEmpty() ? "" : avlLog.getLast() + " ";
    }

    private void refreshBst() {
        selectedNode = null;
        structure(bst.isEmpty() ? null : bst.toSpec(), Mode.BST);
    }

    private void animate(List<Integer> path, boolean found) {
        highlight = path.stream().map(String::valueOf).toList();
        highlightFound = found;
        highlightShown = 1;
        animation.restart();
        canvas.repaint();
    }

    private void clearHighlight() {
        animation.stop();
        highlight = List.of();
        highlightShown = 0;
    }

    /** Animation sofort beenden (Tests, Screenshots). */
    void finishAnimation() {
        animation.stop();
        highlightShown = highlight.size();
        canvas.repaint();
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
        if (mode() != Mode.GRAPH) return null;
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
        if (node != null && mode() == Mode.TREE) {
            selectedNode = node;
            selectedEdge = null;
            menu.add(item("Kind hinzufügen", this::addChild));
            menu.add(item("Nach links", () -> moveChild(-1)));
            menu.add(item("Nach rechts", () -> moveChild(1)));
            menu.add(item("Umbenennen …", this::renameSelected));
            menu.add(item("Als Wurzel", this::startSelected));
            menu.add(item("Teilbaum löschen", this::deleteSelected));
        } else if (node != null && mode() == Mode.BST) {
            selectedNode = node;
            values.setText(node);
            menu.add(item("Suchen", this::searchValue));
            menu.add(item("Löschen", this::deleteValues));
        } else if (mode() != Mode.GRAPH) {
            return;
        } else if (node != null) {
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
            if (mode() != Mode.GRAPH && event.isShiftDown()) {
                warn("Im " + mode().label() + " entstehen Kanten über „Kind hinzufügen“ bzw. das Einfügen von Zahlen.");
            }
            if (mode() == Mode.GRAPH && (edgeMode.isSelected() || event.isShiftDown())) {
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
                if (mode() != Mode.GRAPH) say("Verschoben. Bei der nächsten Strukturänderung ordnet das Baum-Layout neu an.");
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
                if (mode() == Mode.BST) {
                    values.setText(node);
                    say("Knoten " + node + " ausgewählt (Wert steht im Eingabefeld: Suchen oder Löschen).");
                } else if (event.getClickCount() >= 2) {
                    renameSelected();
                } else {
                    say("Knoten " + node + " ausgewählt.");
                }
                if (mode() == Mode.TREE) info.setText(infoText());
                canvas.repaint();
                return;
            }
            if (mode() == Mode.TREE) {
                if (event.getClickCount() >= 2) addChild();
                else say("Doppelklick auf eine freie Stelle hängt ein Kind an "
                        + (selectedNode == null ? "die Wurzel." : selectedNode + "."));
                return;
            }
            if (mode() == Mode.BST) {
                values.requestFocusInWindow();
                say("Zahlen oben eintippen und mit Enter einfügen.");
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
            var shown = highlight.subList(0, Math.min(highlightShown, highlight.size()));
            if (mode() == Mode.BST) placeholders(g, radius);
            for (var edge : draft().edges()) {
                if (GraphSpec.PLACEHOLDER.equals(edge.to())) continue;
                int at = shown.indexOf(edge.from());
                if (at >= 0 && at + 1 < shown.size() && shown.get(at + 1).equals(edge.to())) {
                    GraphPainter.edge(g, pixel(edge.from()), pixel(edge.to()), radius, 0, Theme.GOLD, 3.4f, true, null);
                    continue;
                }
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
                int step = shown.indexOf(node);
                if (step >= 0) {
                    boolean goal = step == highlight.size() - 1 && shown.size() == highlight.size();
                    Color ring = goal ? (highlightFound ? Theme.GREEN : Theme.RED) : Theme.GOLD;
                    GraphPainter.node(g, point, radius, node, Theme.GOLD_SURFACE, ring, 3f);
                    GraphPainter.badge(g, point, radius, Integer.toString(step + 1), ring, Theme.BG);
                    if (start) GraphPainter.caption(g, point, radius, "Wurzel", Theme.BLUE);
                    continue;
                }
                if (selected) {
                    g.setColor(Theme.GOLD_SURFACE.brighter());
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(GraphPainter.circle(point, radius + 5));
                }
                Integer factor = avlFactor(node);
                boolean broken = factor != null && Math.abs(factor) > 1;
                GraphPainter.node(g, point, radius, node, selected ? Theme.GOLD_SURFACE : Theme.SURFACE,
                        broken ? Theme.RED : selected ? Theme.GOLD : start ? Theme.BLUE : Theme.DIM, broken ? 3f : start ? 2.4f : 1.4f);
                if (start) GraphPainter.caption(g, point, radius, mode() == Mode.GRAPH ? "Start" : "Wurzel", Theme.BLUE);
                if (factor != null) {
                    GraphPainter.badge(g, point, radius, (factor > 0 ? "+" : "") + factor, broken ? Theme.RED : Theme.SURFACE,
                            broken ? Theme.BG : Theme.TEXT);
                }
            }
            if (draft().nodes().isEmpty()) {
                g.setFont(Theme.label("", 14, false, Theme.MUTED).getFont());
                g.setColor(Theme.MUTED);
                g.drawString(switch (mode()) {
                    case GRAPH -> "Klicke hier, um den ersten Knoten anzulegen.";
                    case TREE -> "Doppelklick hier legt die Wurzel an.";
                    case BST -> "Oben Zahlen eintippen, z. B. 50 30 70 20 40, und Enter drücken.";
                }, 24, 36);
            }
            g.dispose();
        }

        private Integer avlFactor(String node) {
            if (mode() != Mode.BST || !avl.isSelected()) return null;
            try {
                int value = Integer.parseInt(node);
                return bst.contains(value) ? bst.balance(value) : null;
            } catch (NumberFormatException exception) {
                return null;
            }
        }

        /** Fehlendes linkes oder rechtes Kind: gestrichelter Kreis gespiegelt zum vorhandenen Kind. */
        private void placeholders(Graphics2D g, double radius) {
            var dash = new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[] {4f, 4f}, 0f);
            for (String node : draft().nodes()) {
                var kids = draft().edges().stream().filter(edge -> edge.from().equals(node)).map(GraphSpec.Edge::to).toList();
                String present = kids.size() == 1 ? kids.getFirst()
                        : kids.size() == 2 && kids.getFirst().equals(GraphSpec.PLACEHOLDER) ? kids.get(1) : null;
                if (present == null || draft().position(present) == null) continue;
                Point2D parent = pixel(node);
                Point2D child = pixel(present);
                var ghost = new Point2D.Double(2 * parent.getX() - child.getX(), child.getY());
                double small = radius * 0.72;
                double length = parent.distance(ghost);
                if (length <= radius + small) continue;
                double dx = (ghost.getX() - parent.getX()) / length;
                double dy = (ghost.getY() - parent.getY()) / length;
                g.setColor(Theme.DIM);
                g.setStroke(dash);
                g.draw(new Line2D.Double(parent.getX() + dx * (radius + 3), parent.getY() + dy * (radius + 3),
                        ghost.getX() - dx * (small + 2), ghost.getY() - dy * (small + 2)));
                g.draw(GraphPainter.circle(ghost, small));
                g.setFont(Theme.sans(java.awt.Font.BOLD, Theme.scaled(11)));
                String label = ghost.getX() < parent.getX() ? "links leer" : "rechts leer";
                var metrics = g.getFontMetrics();
                g.drawString(label, (float) (ghost.getX() - metrics.stringWidth(label) / 2.0),
                        (float) (ghost.getY() + small + metrics.getAscent() + 1));
            }
        }
    }
}
