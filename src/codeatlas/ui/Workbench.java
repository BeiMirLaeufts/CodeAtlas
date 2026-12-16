package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.FileSettings;
import codeatlas.model.GraphRoles;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Frame;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

final class Workbench extends JPanel {
    private final JLabel file = Theme.label("Main.java", 13, false, Theme.MUTED);
    private final JTextArea graphInfo = ProblemsPane.text("", 13, false, Theme.MUTED);
    private final JTextArea graphRead = ProblemsPane.text("Noch keine Kante gelesen", 14, true, Theme.GOLD);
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
    private final JButton help = Theme.button("Hilfe ▾", false);
    private final JButton roleButton = Theme.button("Graphrollen …", false);
    private final JButton run = Theme.button("Code ausführen", true);
    private final JButton back = Theme.button("Zurück", false);
    private final JButton play = Theme.button("Abspielen", false);
    private final JButton next = Theme.button("Weiter", true);
    private final JButton breakpoint = Theme.button("Haltepunkt ▸", false);
    private final JButton exportButton = Theme.button("Exportieren ▾", false);
    private final JButton predictButton = Theme.button("Vorhersagen ▸", false);
    private final Predictor predictor = new Predictor();
    private JPanel toolbarBand;
    private JPanel codePane;
    private JPanel visualPane;
    private JPanel statePane;
    private final Presentation presentation = new Presentation(new Presentation.Host() {
        @Override public Container root() { return themeRoot(); }
        @Override public List<JComponent> hidden() { return List.of(toolbarBand, statePane); }
        @Override public void step(int delta) {
            if (delta > 0) advance(); else goTo(index + delta);
        }
        @Override public void first() { goTo(0); }
        @Override public void last() { goTo(result.steps().size() - 1); }
        @Override public ProjectPane project() { return project; }
        @Override public void changed() {
            revalidate();
            repaint();
        }
    });
    private final JSlider slider = new JSlider(0, 0, 0);
    private final GraphCanvas graphCanvas = new GraphCanvas();
    private final StructuresPane structures = new StructuresPane();
    private final JTabbedPane views = new JTabbedPane();
    private final JTabbedPane inspector = new JTabbedPane();
    private final JTextArea console = textArea();
    private final JCheckBox fullOutput = new JCheckBox("Gesamtausgabe zeigen");
    private final JTextArea graphHint = ProblemsPane.text("", 14, false, Theme.TEXT);
    private final JButton hintRoles = Theme.button("Graphrollen zuordnen …", false);
    private final JButton hintExample = Theme.button("Graph-Beispiel laden ▾", false);
    private final CardLayout graphCards = new CardLayout();
    private final JPanel graphHolder = new JPanel(graphCards);
    private final JTextArea calls = textArea();
    private final VariablesTable table = new VariablesTable();
    private final JTextArea input = inputArea();
    private final ProjectPane project = new ProjectPane(this::sourceChanged, this::projectChanged, this::breakpointsChanged);
    private final ProblemsPane problems = new ProblemsPane((file, line) -> project.goTo(file, line));
    private final EditorMenus menus = new EditorMenus(this, this::themeRoot, project, this::confirmReplace, this::projectEdited);
    private boolean ran;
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
        menus.restyled = this::restyle;
        menus.present = presentation::toggle;
        loadExample(Examples.BFS);
        warmed = true;
        invalidateRun("Bereit zum Ausführen");
    }

    @Override
    protected void paintComponent(java.awt.Graphics graphics) {
        super.paintComponent(graphics);
        Theme.paintHeaderFor(graphics, this);
    }

    private JPanel toolbar() {
        var name = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        name.setOpaque(false);
        JLabel mark = Theme.brandMark();
        name.add(mark);
        name.add(Theme.label("CodeAtlas", 25, true, Theme.TEXT));
        name.add(Theme.label("Java-Labor", 13, false, Theme.MUTED));
        var barLayout = new ToolbarLayout(name, List.of(examples, open, save, projectMenu, viewMenu, editGraph, school, help, run));
        var band = new JPanel(barLayout) {
            @Override
            public Dimension getPreferredSize() {
                return barLayout.preferredLayoutSize(this);
            }
        };
        band.setOpaque(false);
        toolbarBand = band;
        Theme.relayoutOnWidth(band);
        band.add(name);
        for (JButton button : List.of(examples, open, save, projectMenu, viewMenu, editGraph, school, help, run)) band.add(button);
        return band;
    }

    /**
     * Titel links, Schaltflächen rechts. Reicht die Breite nicht (Beamer-Skalierung, kleines Fenster),
     * steht der Titel allein in der ersten Zeile und die Schaltflächen brechen darunter um.
     */
    private static final class ToolbarLayout implements LayoutManager {
        private static final int GAP = 7;
        private final Component title;
        private final List<? extends Component> actions;

        ToolbarLayout(Component title, List<? extends Component> actions) {
            this.title = title;
            this.actions = actions;
        }

        @Override public void addLayoutComponent(String name, Component component) { }
        @Override public void removeLayoutComponent(Component component) { }
        @Override public Dimension minimumLayoutSize(Container parent) { return preferredLayoutSize(parent); }

        private int width(Container parent) {
            Container up = parent.getParent();
            int width = up == null ? parent.getWidth() : up.getWidth() - up.getInsets().left - up.getInsets().right;
            if (width <= 0) width = parent.getWidth();
            return width > 0 ? width : Integer.MAX_VALUE / 2;
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return arrange(parent, false, width(parent));
        }

        @Override
        public void layoutContainer(Container parent) {
            Dimension size = arrange(parent, true, parent.getWidth() > 0 ? parent.getWidth() : width(parent));
            if (size.height != parent.getHeight() && size.height != requested) {
                requested = size.height;
                parent.invalidate();
                SwingUtilities.invokeLater(() -> {
                    if (parent instanceof JComponent component) component.revalidate();
                });
            } else if (size.height == parent.getHeight()) {
                requested = -1;
            }
        }

        private int requested = -1;

        private Dimension arrange(Container parent, boolean place, int available) {
            Dimension titleSize = title.getPreferredSize();
            int total = titleSize.width;
            int tallest = titleSize.height;
            for (Component action : actions) {
                total += GAP + action.getPreferredSize().width;
                tallest = Math.max(tallest, action.getPreferredSize().height);
            }
            if (total <= available) {
                if (place) {
                    title.setBounds(0, (tallest - titleSize.height) / 2, titleSize.width, titleSize.height);
                    int x = available;
                    for (int i = actions.size() - 1; i >= 0; i--) {
                        Dimension size = actions.get(i).getPreferredSize();
                        x -= size.width;
                        actions.get(i).setBounds(x, (tallest - size.height) / 2, size.width, size.height);
                        x -= GAP;
                    }
                }
                return new Dimension(total, tallest);
            }
            int y = titleSize.height + 6;
            if (place) title.setBounds(0, 0, titleSize.width, titleSize.height);
            var rows = new ArrayList<List<Component>>();
            var row = new ArrayList<Component>();
            int rowWidth = 0;
            for (Component action : actions) {
                int w = action.getPreferredSize().width;
                if (!row.isEmpty() && rowWidth + GAP + w > available) {
                    rows.add(row);
                    row = new ArrayList<>();
                    rowWidth = 0;
                }
                rowWidth += (row.isEmpty() ? 0 : GAP) + w;
                row.add(action);
            }
            rows.add(row);
            int rowHeight = 0;
            for (Component action : actions) rowHeight = Math.max(rowHeight, action.getPreferredSize().height);
            for (List<Component> line : rows) {
                int lineWidth = -GAP;
                for (Component action : line) lineWidth += GAP + action.getPreferredSize().width;
                int x = Math.max(0, available - lineWidth);
                for (Component action : line) {
                    Dimension size = action.getPreferredSize();
                    if (place) action.setBounds(x, y, size.width, rowHeight);
                    x += size.width + GAP;
                }
                y += rowHeight + 6;
            }
            return new Dimension(available, y - 6);
        }
    }

    private JPanel panes() {
        JPanel code = Theme.card();
        codePane = code;
        code.add(heading("Quellcode", file), BorderLayout.NORTH);
        code.add(project.component());

        JPanel visual = Theme.card();
        visualPane = visual;
        visual.add(heading("Visualisierung", graphInfo), BorderLayout.NORTH);
        var graphView = new JPanel(new BorderLayout());
        graphView.setBackground(Theme.PANEL);
        graphView.add(graphCanvas);
        var legend = new JPanel(new BorderLayout());
        legend.setBackground(Theme.PANEL);
        legend.setBorder(Theme.padding(8, 13, 12));
        var readRow = new JPanel(new BorderLayout(8, 0));
        readRow.setOpaque(false);
        readRow.add(graphRead, BorderLayout.CENTER);
        readRow.add(roleButton, BorderLayout.EAST);
        legend.add(readRow, BorderLayout.NORTH);
        var keys = WrapLayout.panel(FlowLayout.LEFT, 10, 3);
        keys.setOpaque(false);
        Theme.relayoutOnWidth(keys);

        keys.add(Theme.label("● besucht / gelesen", 12, false, Theme.MINT));
        keys.add(Theme.label("● aktuell", 12, false, Theme.GOLD));
        keys.add(Theme.label("◌ Warteschlange (Nr. = Reihenfolge)", 12, false, Theme.BLUE));
        legend.add(keys, BorderLayout.CENTER);
        graphView.add(legend, BorderLayout.SOUTH);
        var none = new JPanel();
        none.setLayout(new BoxLayout(none, BoxLayout.Y_AXIS));
        none.setBackground(Theme.PANEL);
        none.setBorder(Theme.padding(18, 16, 14));
        graphHint.setText("Dieses Programm benutzt keinen Graphen.\n\nHinweis: Die Graph-Ansicht zeigt nur etwas, "
                + "wenn das Programm die Graph-API (Lesson.graph) nutzt oder du eigene Variablen über "
                + "\"Graphrollen\" als Knoten und Kanten zuordnest. Datenstrukturen wie Arrays, Listen "
                + "und Objekte findest du im Tab \"Strukturen\".");
        graphHint.setAlignmentX(LEFT_ALIGNMENT);
        none.add(graphHint);
        none.add(Box.createVerticalStrut(12));
        var hintButtons = WrapLayout.panel(FlowLayout.LEFT, 8, 4);
        hintButtons.setOpaque(false);
        Theme.relayoutOnWidth(hintButtons);
        hintButtons.setAlignmentX(LEFT_ALIGNMENT);
        hintButtons.add(hintRoles);
        hintButtons.add(hintExample);
        none.add(hintButtons);
        graphHolder.setBackground(Theme.PANEL);
        graphHolder.add(graphView, "graph");
        graphHolder.add(none, "none");
        views.addTab("Graph", graphHolder);
        views.addTab("Strukturen", Theme.scroll(structures));
        views.addTab("Aufrufe", Theme.scroll(calls));
        visual.add(views);

        JPanel state = Theme.card();
        statePane = state;
        state.add(heading("Zustand", variableInfo), BorderLayout.NORTH);
        inspector.addTab("Variablen", Theme.scroll(table));
        var outputView = new JPanel(new BorderLayout());
        outputView.setBackground(Theme.PANEL);
        fullOutput.setOpaque(false);
        fullOutput.setFocusPainted(false);
        fullOutput.setBorder(Theme.padding(5, 12, 3));
        fullOutput.setForeground(Theme.TEXT);
        outputView.add(fullOutput, BorderLayout.NORTH);
        outputView.add(Theme.scroll(console));
        inspector.addTab("Ausgabe", outputView);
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

    private JPanel heading(String title, JComponent subtitle) {
        var heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.setBackground(Theme.PANEL);
        heading.setBorder(Theme.padding(13, 15, 11));
        heading.add(Theme.label(title, 18, true, Theme.TEXT));
        heading.add(Box.createVerticalStrut(4));
        subtitle.setAlignmentX(LEFT_ALIGNMENT);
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
        for (JButton button : List.of(back, play, next, breakpoint, predictButton, exportButton)) controls.add(button);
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
            for (String group : Examples.GROUPS) {
                var submenu = new javax.swing.JMenu(group);
                for (Examples example : Examples.values()) {
                    if (!example.group().equals(group)) continue;
                    var item = new JMenuItem(example.toString());
                    item.addActionListener(choice -> {
                        if (confirmReplace()) loadExample(example);
                    });
                    submenu.add(item);
                }
                if (submenu.getItemCount() > 0) menu.add(submenu);
            }
            menu.show(examples, 0, examples.getHeight());
        });
        menus.pathListener = this::pathChanged;
        open.addActionListener(event -> menus.open());
        school.addActionListener(event -> {
            SchoolPanel.toggle(this, schoolHost());
            embedSchool();
        });
        save.addActionListener(event -> menus.save());
        help.addActionListener(event -> HelpMenu.show(help));
        projectMenu.addActionListener(event -> menus.showProject(projectMenu));
        viewMenu.addActionListener(event -> menus.showView(viewMenu));
        breakpoint.addActionListener(event -> jumpToBreakpoint(true));
        editGraph.addActionListener(event -> editGraph());
        roleButton.addActionListener(event -> editRoles());
        hintRoles.addActionListener(event -> editRoles());
        hintExample.addActionListener(event -> {
            var menu = new JPopupMenu();
            for (Examples example : Examples.values()) {
                if (example.graph() == null && example != Examples.BFS && example != Examples.DFS) continue;
                var item = new JMenuItem(example.toString());
                item.addActionListener(choice -> {
                    if (confirmReplace()) loadExample(example);
                });
                menu.add(item);
            }
            menu.show(hintExample, 0, hintExample.getHeight());
        });
        fullOutput.addActionListener(event -> showStep(index));
        addHierarchyListener(event -> applyMinimum());
        run.addActionListener(event -> {
            if (runner == null) execute();
            else runner.stop();
        });
        back.addActionListener(event -> {
            pause();
            showStep(index - 1);
        });
        next.addActionListener(event -> advance());
        exportButton.addActionListener(event -> ExportMenu.show(this, exportButton));
        predictButton.addActionListener(event -> showPredictMenu());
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
        EditorMenus.put(this, "present", KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0), presentation::toggle);
        EditorMenus.put(this, "present2", KeyStroke.getKeyStroke(KeyEvent.VK_P, shortcut | InputEvent.SHIFT_DOWN_MASK),
                presentation::toggle);
        exportButton.setToolTipText("Ansicht oder Ablauf als PNG/PDF speichern – immer im hellen Design");
        predictButton.setToolTipText("Vor ausgewählten Schritten raten, was als Nächstes passiert");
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
        if (target == index + 1) {
            advance();
            return;
        }
        pause();
        showStep(target);
    }

    /** Ein Schritt weiter; im Vorhersage-Modus vorher eventuell eine Frage. */
    private void advance() {
        pause();
        if (result.steps().isEmpty()) return;
        var question = predictor.next(result.steps(), index);
        if (question != null && !java.awt.GraphicsEnvironment.isHeadless()) {
            Object given = JOptionPane.showInputDialog(this, question.prompt(), "Vorhersage",
                    JOptionPane.QUESTION_MESSAGE, null, null, "");
            showStep(index + 1);
            if (given != null) {
                String feedback = answerPrediction(question, given.toString());
                JOptionPane.showMessageDialog(this, feedback, "Vorhersage", JOptionPane.INFORMATION_MESSAGE);
            }
            return;
        }
        showStep(index + 1);
    }

    /** Bewertet eine Vorhersage und liefert die Rückmeldung samt Trefferquote. */
    String answerPrediction(Predictor.Question question, String given) {
        boolean right = predictor.grade(question, given);
        String feedback = (right ? "Richtig! " : "Nicht ganz. ")
                + (question.kind() == Predictor.Kind.NODE ? "Als Nächstes: " + question.answer()
                : question.subject() + " ist jetzt " + question.answer()) + "  ·  " + predictor.score();
        playbackInfo.setText(feedback);
        return feedback;
    }

    private void showPredictMenu() {
        var menu = new JPopupMenu();
        var on = new JCheckBoxMenuItem("Vorhersage-Modus an", predictor.enabled());
        on.addActionListener(event -> {
            predictor.enabled(on.isSelected());
            predictButton.setText(on.isSelected() ? "Vorhersagen ✓" : "Vorhersagen ▸");
            playbackInfo.setText(on.isSelected() ? "Vorhersage-Modus: Vor interessanten Schritten fragt CodeAtlas nach "
                    + "(mit „Weiter“)." : "Vorhersage-Modus aus");
        });
        menu.add(on);
        var spacing = new javax.swing.JMenu("Höchstens alle … Schritte");
        var group = new ButtonGroup();
        for (int gap : new int[]{1, 3, 5, 10}) {
            var entry = new JRadioButtonMenuItem(gap + (gap == 1 ? " Schritt" : " Schritte"), predictor.gap() == gap);
            entry.addActionListener(event -> predictor.gap(gap));
            group.add(entry);
            spacing.add(entry);
        }
        menu.add(spacing);
        var score = new JMenuItem("Trefferquote: " + predictor.score());
        score.setEnabled(false);
        menu.add(score);
        menu.show(predictButton, 0, predictButton.getHeight());
    }

    // ---- Einhängepunkte für Export und Präsentation ----

    Predictor predictor() { return predictor; }
    Presentation presentation() { return presentation; }
    Trace.Result result() { return result; }
    int stepIndex() { return index; }
    void showStepForExport(int step) { showStep(step); }
    JPanel codePane() { return codePane; }
    JPanel visualPane() { return visualPane; }
    JPanel statePane() { return statePane; }
    JTabbedPane inspector() { return inspector; }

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
        selectDefaultView();
        inspector.setSelectedIndex(0);
        invalidateRun("Beispiel geladen");
    }

    /** Das Programm braucht die Graph-Ansicht, wenn es die Graph-API nutzt oder Graphrollen zugeordnet sind. */
    boolean usesGraph() {
        if (roles.derivesStructure() || !roles.equals(GraphRoles.AUTO)) return true;
        for (String source : project.files().values()) {
            if (source.contains("codeatlas.lesson") || source.contains("Lesson.graph")) return true;
        }
        return false;
    }

    /** Graph-Programme starten im Tab Graph, alles andere im Tab Strukturen. */
    private void selectDefaultView() {
        views.setSelectedIndex(usesGraph() ? 0 : 1);
    }

    private void updateGraphCard() {
        graphCards.show(graphHolder, usesGraph() ? "graph" : "none");
    }

    /** Nur die Darstellung neu zeichnen (Design, Skalierung): Aufzeichnung, Zeitleiste und Ausgabe bleiben. */
    private void restyle() {
        graphHint.setFont(Theme.label("", 14, false, Theme.TEXT).getFont());
        graphRead.setFont(Theme.label("", 14, true, Theme.GOLD).getFont());
        file.setText(project.describe());
        showStep(index);
        applyMinimum();
        revalidate();
        repaint();
    }

    /** Oberstes Element des Fensters (alle Tabs), damit Hell/Dunkel und Skalierung überall gelten. */
    private Container themeRoot() {
        Container top = this;
        while (top.getParent() != null) top = top.getParent();
        return top;
    }

    /** Mindestgröße des Fensters wächst mit der Skalierung und mit geöffnetem Schulmodus-Panel. */
    private void applyMinimum() {
        var window = SwingUtilities.getWindowAncestor(this);
        if (window == null) return;
        var screen = java.awt.GraphicsEnvironment.isHeadless() ? new Dimension(1920, 1080)
                : Toolkit.getDefaultToolkit().getScreenSize();
        int extra = schoolPanel() == null ? 0 : schoolPanel().getPreferredSize().width;
        int width = Math.min(screen.width, (int) Math.round(960 * Theme.scale()) + extra);
        int height = Math.min(screen.height - 40, (int) Math.round(600 * Theme.scale()));
        window.setMinimumSize(new Dimension(width, height));
        if (window.getWidth() < width || window.getHeight() < height) {
            window.setSize(Math.max(window.getWidth(), width), Math.max(window.getHeight(), height));
        }
    }

    private JComponent schoolPanel() {
        return getClientProperty("codeatlas.school.panel") instanceof JComponent panel ? panel : null;
    }

    /** Schmale Seitenspalte: Die Hauptfläche behält ihre Breite, das Fenster wächst bei Bedarf. */
    private void embedSchool() {
        JComponent panel = schoolPanel();
        if (panel != null) {
            panel.setPreferredSize(new Dimension((int) Math.round(360 * Theme.scale()), 0));
            Theme.adopt(panel);
        }
        applyMinimum();
        revalidate();
        repaint();
    }

    /** Für Abnahmetests. */
    void showExample(Examples example) {
        loadExample(example);
    }

    JTabbedPane views() {
        return views;
    }

    JTextArea console() {
        return console;
    }

    JTextArea calls() {
        return calls;
    }

    EditorMenus menus() {
        return menus;
    }

    private void sourceChanged() {
        updateGraphCard();
        if (warmed && runner == null && !result.steps().isEmpty()) {
            invalidateRun("Code geändert · erneut ausführen");
        }
    }

    private void invalidateRun(String message) {
        pause();
        result = new Trace.Result(List.of(), "", message);
        ran = false;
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
                ran = true;
                predictor.reset();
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
        updateGraphCard();
        var shown = graphCanvas.view();
        graphInfo.setText(!usesGraph() ? "Kein Graph in diesem Programm"
                : shown.nodes().size() + " Knoten · " + shown.edges().size() + " Kanten"
                + (shown.derived() ? " · aus dem Programm" : " · Start " + graph.start())
                + (shown.directed() ? " · gerichtet" : "") + (shown.weighted() ? " · gewichtet" : ""));
        String read = current == null || current.graph().readCount() == 0 ? "Noch keine Kante gelesen"
                : "Zuletzt " + current.graph().from() + " → " + current.graph().to()
                + "  ·  " + current.graph().readCount() + " Zugriffe";
        graphRead.setText(shown.derived() && !shown.notes().isEmpty() ? shown.notes().getFirst() : read);
        structures.show(current, previous, result.steps(), index);
        table.show(current, previous);
        calls.setText(current == null ? "Methodenaufrufe der geöffneten Java-Datei."
                : String.join("\n", callLines(current)));
        showOutput();
        stepInfo.setText(current == null ? "Kein Lauf geladen"
                : "Schritt " + (index + 1) + " / " + count + "  ·  " + current.method() + "()");
        variableInfo.setText(current == null ? "Werte vor der markierten Zeile" : "Zustand vor Zeile " + current.line());
        playbackInfo.setText(describe(result));
    }

    /** Aufrufstapel mit Argumenten ("fak(n=3) · Z. 4"), soweit die Aufzeichnung die Frames kennt. */
    static List<String> callLines(Step step) {
        var lines = new ArrayList<String>();
        for (int i = 0; i < step.callStack().size(); i++) {
            String entry = step.callStack().get(i);
            if (step.frames().size() == step.callStack().size()) {
                Frame frame = step.frames().get(i);
                var args = new ArrayList<String>();
                for (Variable argument : frame.args()) {
                    boolean launcher = frame.method().equals("main") && argument.name().equals("args");
                    if (!launcher) args.add(argument.name() + "=" + argument.value());
                }
                entry = entry.replaceFirst("\\(\\)", java.util.regex.Matcher.quoteReplacement("(" + String.join(", ", args) + ")"));
            }
            lines.add(entry);
        }
        return lines;
    }

    /** Statusmeldung des Laufs; ein Zeitlimit bei sehr tiefem Aufrufstapel ist eine endlose Rekursion. */
    static String describe(Trace.Result result) {
        String message = result.message();
        if (!message.startsWith("Zeitlimit") && !message.startsWith("Schrittlimit")) return message;
        if (result.steps().isEmpty()) return message;
        Step last = result.steps().getLast();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Frame frame : last.frames()) counts.merge(frame.method(), 1, Integer::sum);
        int repeats = counts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (last.callStack().size() >= 40 || repeats >= 20) {
            return "Abbruch: Der Aufrufstapel ist auf " + last.callStack().size() + " Ebenen angewachsen – vermutlich "
                    + "endlose Rekursion (StackOverflowError: der Aufrufstapel läuft über). "
                    + (message.startsWith("Zeitlimit") ? "Das Zeitlimit hat die Aufzeichnung beendet." : message);
        }
        return message + " Vermutlich läuft eine Endlosschleife.";
    }

    /** Ausgabe bis zum aktuellen Schritt, sobald die Aufzeichnung sie liefert (Trace.Result.outputUpTo). */
    private static final java.lang.reflect.Method OUTPUT_UP_TO = outputMethod();

    private static java.lang.reflect.Method outputMethod() {
        try {
            return Trace.Result.class.getMethod("outputUpTo", int.class);
        } catch (NoSuchMethodException exception) {
            return null;
        }
    }

    static boolean outputPerStep() {
        return OUTPUT_UP_TO != null;
    }

    static String outputUpTo(Trace.Result result, int step) {
        if (OUTPUT_UP_TO == null) return result.output();
        try {
            return (String) OUTPUT_UP_TO.invoke(result, step);
        } catch (ReflectiveOperationException exception) {
            return result.output();
        }
    }

    private void showOutput() {
        fullOutput.setEnabled(outputPerStep());
        fullOutput.setToolTipText(outputPerStep() ? "Aus: nur die Ausgabe bis zum aktuellen Schritt"
                : "Die Aufzeichnung liefert die Ausgabe noch nicht pro Schritt");
        boolean all = fullOutput.isSelected() || result.steps().isEmpty();
        String text = all ? result.output() : outputUpTo(result, index);
        if (text.isEmpty() && ran) {
            text = all ? "Keine Konsolenausgabe." : "Bis zu diesem Schritt noch keine Ausgabe.";
        }
        if (!text.equals(console.getText())) {
            console.setText(text);
            console.setCaretPosition(all ? 0 : console.getDocument().getLength());
        }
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
                selectDefaultView();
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
        if (opened) {
            applyFileSettings(path);
            selectDefaultView();
        }
        else persistSettings();
    }

    private void editGraph() {
        GraphSpec edited = GraphDialogs.editGraph(this, graph, this::takeTreeCode);
        if (edited == null) return;
        graph = edited;
        views.setSelectedIndex(0);
        persistSettings();
        invalidateRun("Testgraph geändert · erneut ausführen");
    }

    /** „Als Java-Code übernehmen“ aus dem Suchbaum-Editor; fragt bei ungespeicherten Änderungen nach. */
    boolean takeTreeCode(String code) {
        if (!confirmReplace()) return false;
        project.loadSingle("Main.java", code);
        file.setText(project.describe());
        filePath = null;
        roles = GraphRoles.AUTO;
        graphCanvas.roles(roles);
        selectDefaultView();
        invalidateRun("Suchbaum als Java-Code übernommen");
        return true;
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

    /**
     * Zeilen der Variablentabelle: this und seine Felder, lokale Variablen, dann statische Felder.
     * Datenquelle ist der oberste Frame des Schritts.
     */
    static List<Variable> tableRows(Step step) {
        var rows = new ArrayList<Variable>();
        if (step == null) return rows;
        Variable self = null;
        if (!step.frames().isEmpty()) {
            for (Variable local : step.frames().getFirst().locals()) {
                if (local.name().equals("this")) self = local;
            }
        }
        if (self != null) {
            rows.add(self);
            var object = self.ref() == 0 ? null : step.object(self.ref());
            if (object != null) {
                for (var field : object.fields()) {
                    rows.add(new Variable("this." + field.name(), field.type(),
                            Trace.Kind.OBJECT, field.value() == null ? "" : field.value(),
                            List.of(), field.ref(), List.of()));
                }
            }
        }
        for (Variable variable : step.variables()) {
            if (rows.stream().noneMatch(row -> row.name().equals(variable.name()))) rows.add(variable);
        }
        for (Variable fixed : step.statics()) {
            rows.add(new Variable("static " + fixed.name(), fixed.type(), fixed.kind(), fixed.value(),
                    fixed.items(), fixed.ref(), fixed.rows()));
        }
        return rows;
    }

    /** Wertspalte: Bei Strings mit bekannter Objektnummer steht die Identität (#Nr) dabei. */
    static String shownValue(Variable variable) {
        boolean text = variable.type().equals("String") || variable.type().equals("java.lang.String");
        return text && variable.ref() != 0 ? variable.value() + "  #" + variable.ref() : variable.value();
    }

    private static final class VariablesTable extends JTable {
        private List<Variable> rows = List.of();
        private Map<String, Variable> prior = Map.of();
        private boolean hasPrevious;
        private final AbstractTableModel data = new AbstractTableModel() {
            @Override public int getRowCount() { return rows.size(); }
            @Override public int getColumnCount() { return 2; }
            @Override public String getColumnName(int column) { return column == 0 ? "Variable" : "Wert"; }
            @Override public Object getValueAt(int row, int column) {
                return column == 0 ? rows.get(row).name() : shownValue(rows.get(row));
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
                    Variable before = prior.get(current.name());
                    boolean changed = hasPrevious && !Objects.equals(before, current);
                    setBackground(changed ? Theme.GREEN_SURFACE : Theme.PANEL);
                    setForeground(changed ? Theme.MINT : Theme.TEXT);
                    setFont(Theme.MONO.deriveFont((float) Theme.scaled(13)));
                    setBorder(new EmptyBorder(0, 8, 0, 5));
                    setToolTipText(current.type() + " " + current.name() + " = " + shownValue(current));
                    return this;
                }
            };
            setDefaultRenderer(Object.class, renderer);
        }

        void show(Step step, Step previous) {
            rows = tableRows(step);
            var map = new LinkedHashMap<String, Variable>();
            for (Variable variable : tableRows(previous)) map.put(variable.name(), variable);
            prior = map;
            hasPrevious = previous != null;
            data.fireTableDataChanged();
        }
    }
}
