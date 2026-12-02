package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import codeatlas.model.TreeSpec;
import codeatlas.trace.TraceRunner;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

final class Workbench extends JPanel {
    private final JLabel file = Theme.label("Main.java", 13, false, Theme.MUTED);
    private final JLabel viewInfo = Theme.label("", 13, false, Theme.MUTED);
    private final JLabel graphRead = Theme.label("Noch keine Kante gelesen", 14, true, Theme.GOLD);
    private final JLabel playbackInfo = Theme.label("Bereit zum Ausführen", 12, false, Theme.MUTED);
    private final JLabel stepInfo = Theme.label("Kein Lauf geladen", 15, true, Theme.TEXT);
    private final JLabel variableInfo = Theme.label("Werte vor der markierten Zeile", 12, false, Theme.MUTED);
    private final JButton examples = Theme.button("Beispiele ▾", false);
    private final JButton open = Theme.button("Öffnen", false);
    private final JButton save = Theme.button("Speichern", false);
    private final JButton editGraph = Theme.button("Testgraph", false);
    private final JButton editTree = Theme.button("Felder zuordnen", false);
    private final JButton run = Theme.button("Code ausführen", true);
    private final JButton back = Theme.button("Zurück", false);
    private final JButton play = Theme.button("Abspielen", false);
    private final JButton next = Theme.button("Weiter", true);
    private final JButton stepOver = Theme.button("Aufruf überspringen", false);
    private final JButton stepOut = Theme.button("Aufruf verlassen", false);
    private final JSlider slider = new JSlider(0, 0, 0);
    private final GraphCanvas graphCanvas = new GraphCanvas();
    private final TreePane treePane = new TreePane(editTree);
    private final StructuresPane structures = new StructuresPane();
    private final JTabbedPane views = new JTabbedPane();
    private final JTabbedPane inspector = new JTabbedPane();
    private final JTextArea console = textArea();
    private final JTextArea calls = textArea();
    private final VariablesTable table = new VariablesTable();
    private final CodeEditor editor = new CodeEditor(this::sourceChanged);
    private final Timer player = new Timer(430, event -> stepForward());

    private GraphSpec graph = GraphSpec.sample();
    private TreeSpec tree = TreeSpec.defaults();
    private Trace.Result result = new Trace.Result(List.of(), "", "");
    private TraceRunner runner;
    private String fileName = "Main.java";
    private String saved = "";
    private boolean changingSlider;
    private boolean warmed;
    private int index;

    Workbench() {
        super(new BorderLayout(0, 12));
        setBackground(Theme.BG);
        setBorder(Theme.padding(16, 18, 14));
        add(toolbar(), BorderLayout.NORTH);
        add(panes(), BorderLayout.CENTER);
        add(timeline(), BorderLayout.SOUTH);
        wireActions();
        loadExample(Examples.BFS);
        warmed = true;
        invalidateRun("Bereit zum Ausführen");
    }

    private JPanel toolbar() {
        var band = new JPanel(new BorderLayout(12, 8));
        band.setOpaque(false);
        var name = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        name.setOpaque(false);
        JLabel mark = Theme.label("◈", 28, true, Theme.MINT);
        name.add(mark);
        name.add(Theme.label("CodeAtlas", 25, true, Theme.TEXT));
        name.add(Theme.label("Java-Labor", 13, false, Theme.MUTED));
        band.add(name, BorderLayout.WEST);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        actions.setOpaque(false);
        for (JButton button : List.of(examples, open, save, editGraph, run)) actions.add(button);
        band.add(actions, BorderLayout.EAST);
        return band;
    }

    private JPanel panes() {
        JPanel code = Theme.card();
        code.add(heading("Quellcode", file), BorderLayout.NORTH);
        code.add(editor.component());

        JPanel visual = Theme.card();
        visual.add(heading("Visualisierung", viewInfo), BorderLayout.NORTH);
        var graphView = new JPanel(new BorderLayout());
        graphView.setBackground(Theme.PANEL);
        graphView.add(graphCanvas);
        var legend = new JPanel();
        legend.setLayout(new BoxLayout(legend, BoxLayout.Y_AXIS));
        legend.setBackground(Theme.PANEL);
        legend.setBorder(Theme.padding(8, 13, 12));
        legend.add(graphRead);
        var keys = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        keys.setOpaque(false);
        keys.setAlignmentX(LEFT_ALIGNMENT);
        keys.add(Theme.label("● markierter Knoten / gelesene Kante", 12, false, Theme.MINT));
        keys.add(Theme.label("● aktueller Knoten / letzte Kante", 12, false, Theme.GOLD));
        legend.add(keys);
        graphView.add(legend, BorderLayout.SOUTH);
        views.addTab("Graph", graphView);
        views.addTab("Baum", treePane);
        views.addTab("Strukturen", Theme.scroll(structures));
        views.addTab("Aufrufe", Theme.scroll(calls));
        visual.add(views);

        JPanel state = Theme.card();
        state.add(heading("Zustand", variableInfo), BorderLayout.NORTH);
        inspector.addTab("Variablen", Theme.scroll(table));
        inspector.addTab("Ausgabe", Theme.scroll(console));
        state.add(inspector);

        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        addPane(row, code, 0, 0.43);
        addPane(row, visual, 1, 0.34);
        addPane(row, state, 2, 0.23);
        return row;
    }

    private void addPane(JPanel row, JPanel panel, int column, double weight) {
        panel.setPreferredSize(new Dimension(0, 0));
        panel.setMinimumSize(new Dimension(0, 0));
        var layout = new GridBagConstraints();
        layout.gridx = column;
        layout.weightx = weight;
        layout.weighty = 1;
        layout.fill = GridBagConstraints.BOTH;
        layout.insets = new Insets(0, column == 0 ? 0 : 7, 0, 0);
        row.add(panel, layout);
    }

    private JPanel heading(String title, JLabel subtitle) {
        var heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.setBackground(Theme.PANEL);
        heading.setBorder(Theme.padding(13, 15, 11));
        heading.add(Theme.label(title, 18, true, Theme.TEXT));
        heading.add(Box.createVerticalStrut(4));
        heading.add(subtitle);
        return heading;
    }

    private JPanel timeline() {
        var container = Theme.card();
        var summary = new JPanel(new BorderLayout(10, 0));
        summary.setOpaque(false);
        summary.setBorder(Theme.padding(9, 12, 0));
        summary.add(stepInfo, BorderLayout.WEST);
        summary.add(playbackInfo, BorderLayout.EAST);
        container.add(summary, BorderLayout.NORTH);

        var actions = new JPanel(new BorderLayout(10, 0));
        actions.setOpaque(false);
        actions.setBorder(Theme.padding(7, 12, 9));
        var controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.setOpaque(false);
        stepOver.setToolTipText("Zur nächsten aufgezeichneten Zeile auf gleicher oder niedrigerer Aufruftiefe");
        stepOut.setToolTipText("Zur nächsten aufgezeichneten Zeile im übergeordneten Aufruf");
        for (JButton button : List.of(back, play, next, stepOver, stepOut)) controls.add(button);
        actions.add(controls, BorderLayout.WEST);
        slider.setOpaque(false);
        slider.setFocusable(true);
        slider.getAccessibleContext().setAccessibleName("Zeitleiste");
        actions.add(slider);
        container.add(actions);
        return container;
    }

    private void wireActions() {
        examples.addActionListener(event -> {
            var menu = new JPopupMenu();
            for (Examples example : Examples.values()) {
                var item = new JMenuItem(example.toString());
                item.addActionListener(choice -> {
                    if (confirmReplace()) loadExample(example);
                });
                menu.add(item);
            }
            menu.show(examples, 0, examples.getHeight());
        });
        open.addActionListener(event -> openFile());
        save.addActionListener(event -> saveFile());
        editGraph.addActionListener(event -> editGraph());
        editTree.addActionListener(event -> editTree());
        views.addChangeListener(event -> updateViewInfo(result.steps().isEmpty() ? null : result.steps().get(index)));
        run.addActionListener(event -> {
            if (runner == null) execute();
            else runner.stop();
        });
        back.addActionListener(event -> {
            pause();
            showStep(index - 1);
        });
        next.addActionListener(event -> {
            pause();
            showStep(index + 1);
        });
        stepOver.addActionListener(event -> jumpToDepth(result.steps().get(index).callDepth()));
        stepOut.addActionListener(event -> jumpToDepth(result.steps().get(index).callDepth() - 1));
        play.addActionListener(event -> {
            if (player.isRunning()) {
                pause();
            } else if (result.steps().size() > 1) {
                if (index >= result.steps().size() - 1) showStep(0);
                play.setText("Pause");
                player.start();
            }
        });
        slider.addChangeListener(event -> {
            if (!changingSlider && !result.steps().isEmpty()) {
                pause();
                showStep(slider.getValue());
            }
        });
        int shortcut = GraphicsEnvironment.isHeadless()
                ? InputEvent.CTRL_DOWN_MASK : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, shortcut), "run");
        getActionMap().put("run", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                run.doClick();
            }
        });
    }

    private void loadExample(Examples example) {
        fileName = "Main.java";
        editor.source(example.source());
        saved = editor.source();
        file.setText(fileName);
        if (example == Examples.TREE) tree = TreeSpec.defaults();
        views.setSelectedIndex(switch (example) {
            case TREE -> views.indexOfTab("Baum");
            case ARRAY -> views.indexOfTab("Strukturen");
            default -> views.indexOfTab("Graph");
        });
        inspector.setSelectedIndex(0);
        invalidateRun("Beispiel geladen");
    }

    private void sourceChanged() {
        if (warmed && runner == null && !result.steps().isEmpty()) {
            invalidateRun("Code geändert · erneut ausführen");
        }
    }

    private void invalidateRun(String message) {
        pause();
        result = new Trace.Result(List.of(), "", message);
        index = 0;
        console.setText("");
        showStep(0);
    }

    private void execute() {
        invalidateRun("Java wird kompiliert und aufgezeichnet …");
        inspector.setSelectedIndex(0);
        String source = editor.source();
        String name = fileName;
        GraphSpec inputGraph = graph;
        TreeSpec inputTree = tree;
        TraceRunner running = new TraceRunner();
        runner = running;
        setRecording(true);
        new SwingWorker<Trace.Result, Void>() {
            @Override
            protected Trace.Result doInBackground() {
                return running.run(source, name, inputGraph, inputTree);
            }

            @Override
            protected void done() {
                try {
                    result = get();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    result = new Trace.Result(List.of(), "", "Lauf unterbrochen.");
                } catch (ExecutionException exception) {
                    result = new Trace.Result(List.of(), exception.toString(), "Lauf fehlgeschlagen.");
                } finally {
                    runner = null;
                    setRecording(false);
                }
                console.setText(result.output().isEmpty() ? "Keine Konsolenausgabe." : result.output());
                console.setCaretPosition(0);
                if (result.steps().isEmpty() && !result.output().isBlank()) inspector.setSelectedIndex(1);
                showStep(0);
            }
        }.execute();
    }

    private void setRecording(boolean active) {
        editor.editable(!active);
        for (JButton button : List.of(examples, open, save, editGraph, editTree)) button.setEnabled(!active);
        run.setText(active ? "Anhalten" : "Code ausführen");
    }

    private void showStep(int requested) {
        int count = result.steps().size();
        index = Math.max(0, Math.min(count - 1, requested));
        Step current = count == 0 ? null : result.steps().get(index);
        Step previous = index == 0 ? null : result.steps().get(index - 1);
        changingSlider = true;
        slider.setMaximum(Math.max(count - 1, 0));
        slider.setValue(index);
        slider.setEnabled(count > 1);
        changingSlider = false;
        back.setEnabled(index > 0);
        next.setEnabled(index < count - 1);
        stepOver.setEnabled(current != null && result.nextAtDepth(index, current.callDepth()) >= 0);
        stepOut.setEnabled(current != null && result.nextAtDepth(index, current.callDepth() - 1) >= 0);
        play.setEnabled(count > 1);

        editor.highlight(current == null ? 0 : current.line());
        graphCanvas.show(graph, current);
        treePane.show(current);
        updateViewInfo(current);
        String read = current == null || current.graph().readCount() == 0 ? "Noch keine Kante gelesen"
                : "Zuletzt " + current.graph().from() + " → " + current.graph().to()
                + "  ·  " + current.graph().readCount() + " Zugriffe";
        graphRead.setText(read);
        structures.show(current);
        table.show(current, previous);
        calls.setText(current == null ? "Methodenaufrufe der geöffneten Java-Datei."
                : String.join("\n", current.callStack()));
        stepInfo.setText(current == null ? "Kein Lauf geladen"
                : "Schritt " + (index + 1) + " / " + count + "  ·  " + current.method() + "()");
        variableInfo.setText(current == null ? "Werte vor der markierten Zeile" : "Zustand vor Zeile " + current.line());
        playbackInfo.setText(result.message());
    }

    private void updateViewInfo(Step step) {
        String title = views.getTitleAt(views.getSelectedIndex());
        viewInfo.setText(switch (title) {
            case "Baum" -> "Wurzelvariable: " + tree.root();
            case "Strukturen" -> "Sammlungen der aktuellen Java-Zeile";
            case "Aufrufe" -> step == null ? "Methoden der geöffneten Java-Datei" : step.callStack().size() + " Aufrufe";
            default -> graph.nodes().size() + " Knoten · " + graph.edges().size()
                    + " Kanten · Start " + graph.start() + (graph.directed() ? " · gerichtet" : "");
        });
    }

    private void stepForward() {
        if (index + 1 < result.steps().size()) showStep(index + 1);
        if (index + 1 >= result.steps().size()) pause();
    }

    private void jumpToDepth(int depth) {
        int target = result.nextAtDepth(index, depth);
        if (target >= 0) {
            pause();
            showStep(target);
        }
    }

    private void pause() {
        player.stop();
        play.setText("Abspielen");
    }

    void shutdown() {
        pause();
        if (runner != null) runner.stop();
    }

    private boolean confirmReplace() {
        return editor.source().equals(saved) || JOptionPane.showConfirmDialog(this,
                "Der aktuelle Code hat ungespeicherte Änderungen. Trotzdem ersetzen?",
                "Code ersetzen", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    private JFileChooser chooser() {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Java-Quellcode (*.java)", "java"));
        return chooser;
    }

    private void openFile() {
        if (!confirmReplace()) return;
        var chooser = chooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            var path = chooser.getSelectedFile().toPath();
            String name = path.getFileName().toString();
            if (!name.endsWith(".java")) throw new IOException("Bitte eine .java-Datei wählen.");
            String source = Files.readString(path, StandardCharsets.UTF_8);
            fileName = name;
            file.setText(fileName);
            editor.source(source.startsWith("\uFEFF") ? source.substring(1) : source);
            saved = editor.source();
            invalidateRun("Datei geöffnet");
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(this, exception.getMessage(), "Öffnen fehlgeschlagen", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void saveFile() {
        var chooser = chooser();
        chooser.setSelectedFile(new java.io.File(fileName));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            var path = chooser.getSelectedFile().toPath();
            if (!path.getFileName().toString().endsWith(".java")) path = path.resolveSibling(path.getFileName() + ".java");
            if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Vorhandene Datei ersetzen?",
                    "Datei speichern", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            Files.writeString(path, editor.source(), StandardCharsets.UTF_8);
            saved = editor.source();
            fileName = path.getFileName().toString();
            file.setText(fileName);
            playbackInfo.setText("Datei gespeichert");
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(this, exception.getMessage(), "Speichern fehlgeschlagen", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void editGraph() {
        var fields = new JPanel(new GridLayout(0, 1, 0, 5));
        var nodes = new JTextField(String.join(" ", graph.nodes()), 24);
        var edges = new JTextField(graph.edgeText(), 24);
        var start = new JTextField(graph.start(), 24);
        var directed = new JCheckBox("Kanten sind gerichtet (A-B bedeutet A → B)", graph.directed());
        fields.add(new JLabel("Knoten (z. B. A B C)"));
        fields.add(nodes);
        fields.add(new JLabel("Kanten (z. B. A-B A-C)"));
        fields.add(edges);
        fields.add(new JLabel("Startknoten"));
        fields.add(start);
        fields.add(directed);
        var error = Theme.label(" ", 12, false, Theme.GOLD);
        fields.add(error);
        while (JOptionPane.showConfirmDialog(this, fields, "Testgraph bearbeiten",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                graph = GraphSpec.parse(nodes.getText(), edges.getText(), start.getText(), directed.isSelected());
                views.setSelectedIndex(0);
                invalidateRun("Testgraph geändert · erneut ausführen");
                return;
            } catch (IllegalArgumentException exception) {
                error.setText(exception.getMessage());
            }
        }
    }

    private void editTree() {
        var fields = new JPanel(new GridLayout(0, 2, 8, 7));
        var root = new JTextField(tree.root(), 16);
        var left = new JTextField(tree.left(), 16);
        var right = new JTextField(tree.right(), 16);
        var label = new JTextField(tree.label(), 16);
        var focus = new JTextField(tree.focus(), 16);
        fields.add(new JLabel("Wurzelvariable"));
        fields.add(root);
        fields.add(new JLabel("Feld für linkes Kind"));
        fields.add(left);
        fields.add(new JLabel("Feld für rechtes Kind"));
        fields.add(right);
        fields.add(new JLabel("Feld mit Knotenwert"));
        fields.add(label);
        fields.add(new JLabel("Aktiver Knoten (optional)"));
        fields.add(focus);
        var error = Theme.label(" ", 12, false, Theme.GOLD);
        var dialog = new JPanel(new BorderLayout(0, 7));
        dialog.add(fields, BorderLayout.CENTER);
        dialog.add(error, BorderLayout.SOUTH);
        while (JOptionPane.showConfirmDialog(this, dialog, "Baumfelder zuordnen",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                TreeSpec mapping = new TreeSpec(root.getText(), left.getText(), right.getText(),
                        label.getText(), focus.getText());
                if (!mapping.equals(tree)) {
                    tree = mapping;
                    invalidateRun("Baumfelder geändert · erneut ausführen");
                }
                return;
            } catch (IllegalArgumentException exception) {
                error.setText(exception.getMessage());
            }
        }
    }

    private static JTextArea textArea() {
        var area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(Theme.PANEL);
        area.setForeground(Theme.TEXT);
        area.setFont(Theme.MONO);
        area.setBorder(Theme.padding(10, 12, 10));
        return area;
    }

    private static final class VariablesTable extends JTable {
        private List<Variable> rows = List.of();
        private Step previous;
        private final AbstractTableModel data = new AbstractTableModel() {
            @Override public int getRowCount() { return rows.size(); }
            @Override public int getColumnCount() { return 2; }
            @Override public String getColumnName(int column) { return column == 0 ? "Variable" : "Wert"; }
            @Override public Object getValueAt(int row, int column) {
                return column == 0 ? rows.get(row).name() : rows.get(row).value();
            }
        };

        VariablesTable() {
            setModel(data);
            setFillsViewportHeight(true);
            setBackground(Theme.PANEL);
            setGridColor(Theme.EDGE);
            setRowHeight(29);
            setShowVerticalLines(false);
            setRowSelectionAllowed(false);
            setFocusable(false);
            getTableHeader().setReorderingAllowed(false);
            getTableHeader().setBackground(Theme.SURFACE);
            getTableHeader().setForeground(Theme.TEXT);
            getColumnModel().getColumn(0).setPreferredWidth(104);
            getColumnModel().getColumn(1).setPreferredWidth(161);
            var renderer = new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable table, Object value,
                        boolean selected, boolean focus, int row, int column) {
                    super.getTableCellRendererComponent(table, value, false, false, row, column);
                    Variable current = rows.get(row);
                    Variable prior = previous == null ? null : previous.variable(current.name());
                    boolean changed = previous != null && !Objects.equals(prior, current);
                    setBackground(changed ? Theme.GREEN_SURFACE : Theme.PANEL);
                    setForeground(changed ? Theme.MINT : Theme.TEXT);
                    setFont(Theme.MONO.deriveFont(13f));
                    setBorder(new EmptyBorder(0, 8, 0, 5));
                    setToolTipText(current.type() + " " + current.name() + " = " + current.value());
                    return this;
                }
            };
            setDefaultRenderer(Object.class, renderer);
        }

        void show(Step step, Step previous) {
            rows = step == null ? List.of() : step.variables();
            this.previous = previous;
            data.fireTableDataChanged();
        }
    }
}
