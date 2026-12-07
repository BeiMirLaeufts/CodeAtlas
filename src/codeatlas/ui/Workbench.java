package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.FileSettings;
import codeatlas.model.GraphRoles;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import codeatlas.school.SchoolHost;
import codeatlas.school.SchoolPanel;
import codeatlas.trace.RunRequest;
import codeatlas.trace.TraceRunner;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

final class Workbench extends JPanel {
    private final JLabel file = Theme.label("Main.java", 13, false, Theme.MUTED);
    private final JLabel graphInfo = Theme.label("", 13, false, Theme.MUTED);
    private final JLabel graphRead = Theme.label("Noch keine Kante gelesen", 14, true, Theme.GOLD);
    private final JLabel playbackInfo = Theme.label("Bereit zum Ausführen", 12, false, Theme.MUTED);
    private final JLabel stepInfo = Theme.label("Kein Lauf geladen", 15, true, Theme.TEXT);
    private final JLabel variableInfo = Theme.label("Werte vor der markierten Zeile", 12, false, Theme.MUTED);
    private final JButton examples = Theme.button("Beispiele ▾", false);
    private final JButton open = Theme.button("Öffnen", false);
    private final JButton save = Theme.button("Speichern", false);
    private final JButton projectMenu = Theme.button("Projekt ▾", false);
    private final JButton viewMenu = Theme.button("Ansicht ▾", false);
    private final JButton editGraph = Theme.button("Testgraph", false);
    private final JButton school = Theme.button("Schule", false);
    private final JButton roleButton = Theme.button("Graphrollen …", false);
    private final JButton run = Theme.button("Code ausführen", true);
    private final JButton back = Theme.button("Zurück", false);
    private final JButton play = Theme.button("Abspielen", false);
    private final JButton next = Theme.button("Weiter", true);
    private final JButton breakpoint = Theme.button("Haltepunkt ▸", false);
    private final JSlider slider = new JSlider(0, 0, 0);
    private final GraphCanvas graphCanvas = new GraphCanvas();
    private final StructuresPane structures = new StructuresPane();
    private final JTabbedPane views = new JTabbedPane();
    private final JTabbedPane inspector = new JTabbedPane();
    private final JTextArea console = textArea();
    private final JTextArea calls = textArea();
    private final VariablesTable table = new VariablesTable();
    private final JTextArea input = inputArea();
    private final ProjectPane project = new ProjectPane(this::sourceChanged, this::projectChanged, this::breakpointsChanged);
    private final ProblemsPane problems = new ProblemsPane((file, line) -> project.goTo(file, line));
    private final EditorMenus menus = new EditorMenus(this, this, project, this::confirmReplace, this::projectEdited);
    private final Timer player = new Timer(430, event -> stepForward());

    private GraphSpec graph = GraphSpec.sample();
    private GraphRoles roles = GraphRoles.AUTO;
    private java.nio.file.Path filePath;
    private Trace.Result result = new Trace.Result(List.of(), "", "");
    private TraceRunner runner;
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
        for (JButton button : List.of(examples, open, save, projectMenu, viewMenu, editGraph, school, run)) actions.add(button);
        band.add(actions, BorderLayout.EAST);
        return band;
    }

    private JPanel panes() {
        JPanel code = Theme.card();
        code.add(heading("Quellcode", file), BorderLayout.NORTH);
        code.add(project.component());

        JPanel visual = Theme.card();
        visual.add(heading("Visualisierung", graphInfo), BorderLayout.NORTH);
        var graphView = new JPanel(new BorderLayout());
        graphView.setBackground(Theme.PANEL);
        graphView.add(graphCanvas);
        var legend = new JPanel();
        legend.setLayout(new BoxLayout(legend, BoxLayout.Y_AXIS));
        legend.setBackground(Theme.PANEL);
        legend.setBorder(Theme.padding(8, 13, 12));
        var readRow = new JPanel(new BorderLayout(8, 0));
        readRow.setOpaque(false);
        readRow.setAlignmentX(LEFT_ALIGNMENT);
        readRow.add(graphRead, BorderLayout.CENTER);
        readRow.add(roleButton, BorderLayout.EAST);
        legend.add(readRow);
        var keys = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        keys.setOpaque(false);
        keys.setAlignmentX(LEFT_ALIGNMENT);
        keys.add(Theme.label("● besucht / gelesen", 12, false, Theme.MINT));
        keys.add(Theme.label("● aktuell", 12, false, Theme.GOLD));
        keys.add(Theme.label("◌ Warteschlange (Nr. = Reihenfolge)", 12, false, Theme.BLUE));
        legend.add(keys);
        graphView.add(legend, BorderLayout.SOUTH);
        views.addTab("Graph", graphView);
        views.addTab("Strukturen", Theme.scroll(structures));
        views.addTab("Aufrufe", Theme.scroll(calls));
        visual.add(views);

        JPanel state = Theme.card();
        state.add(heading("Zustand", variableInfo), BorderLayout.NORTH);
        inspector.addTab("Variablen", Theme.scroll(table));
        inspector.addTab("Ausgabe", Theme.scroll(console));
        inspector.addTab("Eingabe", Theme.scroll(input));
        inspector.addTab("Probleme", Theme.scroll(problems));
        state.add(inspector);

        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        addPane(row, code, 0, 0.41);
        addPane(row, visual, 1, 0.33);
        addPane(row, state, 2, 0.26);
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
        for (JButton button : List.of(back, play, next, breakpoint)) controls.add(button);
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
        menus.pathListener = this::pathChanged;
        open.addActionListener(event -> menus.open());
        school.addActionListener(event -> SchoolPanel.toggle(this, schoolHost()));
        save.addActionListener(event -> menus.save());
        projectMenu.addActionListener(event -> menus.showProject(projectMenu));
        viewMenu.addActionListener(event -> menus.showView(viewMenu));
        breakpoint.addActionListener(event -> jumpToBreakpoint(true));
        editGraph.addActionListener(event -> editGraph());
        roleButton.addActionListener(event -> editRoles());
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
        int shortcut = EditorMenus.shortcut();
        EditorMenus.put(this, "run", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, shortcut), run::doClick);
        EditorMenus.put(this, "run5", KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), run::doClick);
        menus.install(this);
        installPlaybackKeys();
        back.setToolTipText("Ein Schritt zurück (Alt+←, Umschalt+F11)");
        next.setToolTipText("Ein Schritt weiter (Alt+→, F11)");
        breakpoint.setToolTipText("Zum nächsten Haltepunkt springen (F8). Haltepunkte setzt du mit Klick auf die Zeilennummer.");
        slider.setToolTipText("Zeitleiste: Pfeiltasten, Pos1/Ende, Bild auf/ab");
    }

    /** Debugger-Tasten: F10 über Aufrufe, F11 in Methoden hinein, F8 Haltepunkte, Alt+Pfeile einzelne Schritte. */
    private void installPlaybackKeys() {
        int shift = InputEvent.SHIFT_DOWN_MASK;
        int alt = InputEvent.ALT_DOWN_MASK;
        EditorMenus.put(this, "over", KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0),
                () -> goTo(StepNavigator.over(result.steps(), index)));
        EditorMenus.put(this, "into", KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0),
                () -> goTo(StepNavigator.into(result.steps(), index)));
        EditorMenus.put(this, "backOver", KeyStroke.getKeyStroke(KeyEvent.VK_F10, shift),
                () -> goTo(StepNavigator.backOver(result.steps(), index)));
        EditorMenus.put(this, "backInto", KeyStroke.getKeyStroke(KeyEvent.VK_F11, shift), () -> goTo(index - 1));
        EditorMenus.put(this, "stepNext", KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, alt), () -> goTo(index + 1));
        EditorMenus.put(this, "stepPrev", KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, alt), () -> goTo(index - 1));
        EditorMenus.put(this, "stepFirst", KeyStroke.getKeyStroke(KeyEvent.VK_HOME, alt), () -> goTo(0));
        EditorMenus.put(this, "stepLast", KeyStroke.getKeyStroke(KeyEvent.VK_END, alt),
                () -> goTo(result.steps().size() - 1));
        EditorMenus.put(this, "bpNext", KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0), () -> jumpToBreakpoint(true));
        EditorMenus.put(this, "bpPrev", KeyStroke.getKeyStroke(KeyEvent.VK_F8, shift), () -> jumpToBreakpoint(false));
    }

    /** Für Abnahmetests: das geöffnete Projekt. */
    ProjectPane project() {
        return project;
    }

    private void goTo(int target) {
        if (result.steps().isEmpty()) return;
        pause();
        showStep(target);
    }

    private void jumpToBreakpoint(boolean forward) {
        int target = StepNavigator.breakpoint(result.steps(), index, project.breakpoints(), forward);
        if (target >= 0) {
            goTo(target);
        } else {
            playbackInfo.setText(project.breakpoints().isEmpty() ? "Kein Haltepunkt gesetzt (Klick auf eine Zeilennummer)"
                    : "Kein weiterer Haltepunkt im aufgezeichneten Lauf");
        }
    }

    private void breakpointsChanged() {
        breakpoint.setEnabled(!project.breakpoints().isEmpty() && result.steps().size() > 1);
    }

    private void projectChanged() {
        file.setText(project.describe());
    }

    private void projectEdited(String message) {
        file.setText(project.describe());
        invalidateRun(message);
    }

    private void loadExample(Examples example) {
        project.loadSingle("Main.java", example.source());
        file.setText(project.describe());
        filePath = null;
        roles = GraphRoles.AUTO;
        graphCanvas.roles(roles);
        if (example.graph() != null) graph = example.graph();
        boolean graphLesson = example.graph() != null || example == Examples.BFS || example == Examples.DFS;
        if (!graphLesson) views.setSelectedIndex(1);
        else views.setSelectedIndex(0);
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
        problems.show(List.of());
        project.problems(List.of());
        showStep(0);
    }

    private void execute() {
        invalidateRun("Java wird kompiliert und aufgezeichnet …");
        inspector.setSelectedIndex(0);
        var request = new RunRequest(project.files(), project.mainFile(), input.getText(), graph);
        TraceRunner running = new TraceRunner();
        runner = running;
        setRecording(true);
        new SwingWorker<Trace.Result, Void>() {
            @Override
            protected Trace.Result doInBackground() {
                return running.run(request);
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
                problems.show(result.problems());
                project.problems(result.problems());
                if (!result.problems().isEmpty()) {
                    var first = result.problems().getFirst();
                    if (first.line() > 0) project.goTo(first.file(), first.line());
                    inspector.setSelectedIndex(inspector.indexOfTab("Probleme"));
                }
                console.setText(result.output().isEmpty() ? "Keine Konsolenausgabe." : result.output());
                console.setCaretPosition(0);
                if (result.steps().isEmpty() && !result.output().isBlank() && result.problems().isEmpty()) {
                    inspector.setSelectedIndex(1);
                }
                showStep(0);
            }
        }.execute();
    }

    private void setRecording(boolean active) {
        project.editable(!active);
        input.setEditable(!active);
        for (JButton button : List.of(examples, open, save, projectMenu, editGraph)) button.setEnabled(!active);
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
        play.setEnabled(count > 1);

        project.highlight(current == null ? "" : current.file(), current == null ? 0 : current.line());
        breakpointsChanged();
        graphCanvas.show(graph, current);
        var shown = graphCanvas.view();
        graphInfo.setText(shown.nodes().size() + " Knoten · " + shown.edges().size() + " Kanten"
                + (shown.derived() ? " · aus dem Programm" : " · Start " + graph.start())
                + (shown.directed() ? " · gerichtet" : "") + (shown.weighted() ? " · gewichtet" : ""));
        String read = current == null || current.graph().readCount() == 0 ? "Noch keine Kante gelesen"
                : "Zuletzt " + current.graph().from() + " → " + current.graph().to()
                + "  ·  " + current.graph().readCount() + " Zugriffe";
        graphRead.setText(shown.derived() && !shown.notes().isEmpty() ? shown.notes().getFirst() : read);
        structures.show(current, previous, result.steps(), index);
        table.show(current, previous);
        calls.setText(current == null ? "Methodenaufrufe der geöffneten Java-Datei."
                : String.join("\n", current.callStack()));
        stepInfo.setText(current == null ? "Kein Lauf geladen"
                : "Schritt " + (index + 1) + " / " + count + "  ·  " + current.method() + "()");
        variableInfo.setText(current == null ? "Werte vor der markierten Zeile" : "Zustand vor Zeile " + current.line());
        playbackInfo.setText(result.message());
    }

    private void stepForward() {
        if (index + 1 < result.steps().size()) showStep(index + 1);
        if (index + 1 >= result.steps().size()) pause();
    }

    private void pause() {
        player.stop();
        play.setText("Abspielen");
    }

    void shutdown() {
        pause();
        if (runner != null) runner.stop();
    }

    /** Einhängepunkt des Schulmodus (siehe codeatlas.school): Zugriff auf den Editor. */
    private SchoolHost schoolHost() {
        return new SchoolHost() {
            @Override
            public String source() {
                return project.source();
            }

            @Override
            public String fileName() {
                return project.mainFile();
            }

            @Override
            public void loadSource(String source, String name) {
                project.loadSingle(name, source);
                file.setText(project.describe());
                invalidateRun("Aufgabe geladen");
            }

            @Override
            public boolean confirmReplace() {
                return Workbench.this.confirmReplace();
            }
        };
    }

    private boolean confirmReplace() {
        return !project.dirty() || JOptionPane.showConfirmDialog(this,
                "Der aktuelle Code hat ungespeicherte Änderungen. Trotzdem ersetzen?",
                "Code ersetzen", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    private void pathChanged(java.nio.file.Path path) {
        boolean opened = path != null && !path.equals(filePath);
        filePath = path;
        if (path == null) return;
        if (opened) applyFileSettings(path);
        else persistSettings();
    }

    private void editGraph() {
        GraphSpec edited = GraphDialogs.editGraph(this, graph);
        if (edited == null) return;
        graph = edited;
        views.setSelectedIndex(0);
        persistSettings();
        invalidateRun("Testgraph geändert · erneut ausführen");
    }

    private void editRoles() {
        GraphRoles edited = GraphDialogs.editRoles(this, roles, result.steps());
        if (edited == null) return;
        roles = edited;
        graphCanvas.roles(roles);
        persistSettings();
        showStep(index);
    }

    /** Übernimmt Testgraph und Rollen aus der Datei Name.java.atlas neben der geöffneten Datei. */
    private void applyFileSettings(java.nio.file.Path path) {
        var settings = FileSettings.load(path);
        roles = settings.map(FileSettings::roles).orElse(GraphRoles.AUTO);
        graphCanvas.roles(roles);
        settings.map(FileSettings::graph).ifPresent(loaded -> graph = loaded);
    }

    private void persistSettings() {
        if (filePath == null) return;
        try {
            new FileSettings(graph, roles).save(filePath);
        } catch (IOException exception) {
            playbackInfo.setText("Graph-Einstellungen nicht gespeichert: " + exception.getMessage());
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

    private static JTextArea inputArea() {
        var area = textArea();
        area.setEditable(true);
        area.setCaretColor(Theme.MINT);
        area.setToolTipText("Eingaben für Scanner und System.in, eine Zeile pro Eingabe");
        area.getAccessibleContext().setAccessibleName("Eingabe für das Programm");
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
                    setFont(Theme.MONO.deriveFont((float) Theme.scaled(13)));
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
