package codeatlas.ui;

import codeatlas.sql.Database;
import codeatlas.sql.Database.Outcome;
import codeatlas.sql.Database.Stage;
import codeatlas.sql.Database.StageRow;
import codeatlas.sql.Samples;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** SQL-Bereich: Editor, Tabellenübersicht und schrittweise Abarbeitung einer Abfrage. */
final class SqlPanel extends JPanel {

    private final JTextArea editor = new JTextArea();
    private final JTextArea messages = new JTextArea();
    private final JTextArea explanation = new JTextArea();
    private final JLabel stageInfo = Theme.label("Noch keine Abfrage ausgeführt", 15, true, Theme.TEXT);
    private final JLabel rowInfo = Theme.label(" ", 12, false, Theme.MUTED);
    private final JLabel dbInfo = Theme.label("", 13, false, Theme.MUTED);
    private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
    private final JPanel brand = new JPanel();
    private final JLabel brandSubtitle = Theme.label("SQL-Labor", 13, false, Theme.MUTED);
    private final JButton examples = Theme.button("Beispiele ▾", false);
    private final JButton open = Theme.button("Öffnen", false);
    private final JButton save = Theme.button("Speichern", false);
    private final JButton export = Theme.button("Datenbank exportieren", false);
    private final JButton reset = Theme.button("Zurücksetzen", false);
    private final JButton run = Theme.button("SQL ausführen", true);
    private final JButton back = Theme.button("Zurück", false);
    private final JButton next = Theme.button("Weiter", true);
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("Datenbank");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private final JTree tree = new JTree(treeModel);
    private final StageModel model = new StageModel();
    private final JTable table = new JTable(model);
    private JPanel stageCard;

    private Database database = new Database();
    private Samples sample = Samples.SCHULE;
    private String loadedText = "";
    private List<Stage> stages = List.of();
    private int index;

    private record TableNode(String name, int rows) {
        @Override
        public String toString() { return name + "  (" + rows + (rows == 1 ? " Zeile)" : " Zeilen)"); }
    }

    SqlPanel() {
        super(new BorderLayout(0, 12));
        setBackground(Theme.BG);
        setBorder(Theme.padding(16, 18, 14));
        add(toolbar(), BorderLayout.NORTH);
        add(panes(), BorderLayout.CENTER);
        add(navigation(), BorderLayout.SOUTH);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent event) { adaptToWidth(); }
        });
        wire();
        loadSample(Samples.SCHULE);
    }

    // ------------------------------------------------------------- Aufbau

    @Override
    protected void paintComponent(java.awt.Graphics graphics) {
        super.paintComponent(graphics);
        Theme.paintHeaderFor(graphics, this);
    }

    private JPanel toolbar() {
        // Eine umbrechende Leiste: Titel und Knöpfe rutschen bei Platzmangel in eine zweite Zeile.
        var band = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 8, 6));
        band.setOpaque(false);
        brand.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        brand.add(Theme.brandMark());
        brand.add(Theme.label("CodeAtlas", 25, true, Theme.TEXT));
        brand.add(brandSubtitle);
        band.add(brand);
        for (JButton button : List.of(examples, open, save, export, reset, run)) band.add(button);
        return band;
    }

    @Override
    public void doLayout() {
        adaptToWidth();
        super.doLayout();
    }

    /** Blendet den Titel bei Platzmangel aus (kleines Fenster oder große Schrift), damit die Knöpfe lesbar bleiben. */
    private void adaptToWidth() {
        int width = getWidth();
        boolean showBrand = width >= Theme.scaled(720);
        boolean showSubtitle = width >= Theme.scaled(1000);
        if (brand.isVisible() != showBrand || brandSubtitle.isVisible() != showSubtitle) {
            brand.setVisible(showBrand);
            brandSubtitle.setVisible(showSubtitle);
            revalidate();
        }
    }

    private JPanel panes() {
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setBackground(Theme.PANEL);
        tree.setRowHeight(24);
        var treeRenderer = new DefaultTreeCellRenderer() {
            @Override
            public Font getFont() {
                return Fonts.safe(super.getFont(), getText());
            }
        };
        treeRenderer.setBackgroundNonSelectionColor(Theme.PANEL);
        treeRenderer.setBackgroundSelectionColor(Theme.GREEN_SURFACE);
        treeRenderer.setTextNonSelectionColor(Theme.TEXT);
        treeRenderer.setTextSelectionColor(Theme.TEXT);
        treeRenderer.setBorderSelectionColor(Theme.GREEN_SURFACE);
        treeRenderer.setFont(Fonts.sans(Font.PLAIN, 13));
        treeRenderer.setOpenIcon(null);
        treeRenderer.setClosedIcon(null);
        treeRenderer.setLeafIcon(null);
        tree.setCellRenderer(treeRenderer);
        tree.getAccessibleContext().setAccessibleName("Tabellenübersicht");
        JPanel tables = Theme.card();
        tables.add(heading("Tabellen", dbInfo), BorderLayout.NORTH);
        tables.add(Theme.scroll(tree));

        editor.setName("sql-editor");
        styleText(editor, true);
        editor.setTabSize(2);
        editor.getAccessibleContext().setAccessibleName("SQL-Editor");
        messages.setName("sql-messages");
        styleText(messages, false);
        messages.setEditable(false);
        messages.setFont(Theme.sans(Font.PLAIN, 13));
        var scrollMessages = Theme.scroll(messages);
        scrollMessages.setPreferredSize(new Dimension(0, 90));
        scrollMessages.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.EDGE));
        JPanel query = Theme.card();
        query.add(heading("SQL-Editor", Theme.label("Ausführen: Strg/Cmd + Enter · Markierter Text wird einzeln ausgeführt", 12, false, Theme.MUTED)),
                BorderLayout.NORTH);
        var editorBox = new JPanel(new BorderLayout());
        editorBox.add(Theme.scroll(editor));
        editorBox.add(scrollMessages, BorderLayout.SOUTH);
        query.add(editorBox);

        JPanel visual = Theme.card();
        stageCard = visual;
        visual.add(heading("Abarbeitung", stageInfo), BorderLayout.NORTH);
        var body = new JPanel(new BorderLayout());
        body.setBackground(Theme.PANEL);
        var top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        chips.setOpaque(false);
        top.add(chips, BorderLayout.NORTH);
        explanation.setName("sql-explanation");
        styleText(explanation, false);
        explanation.setFont(Theme.sans(Font.PLAIN, 13));
        explanation.setEditable(false);
        explanation.setLineWrap(true);
        explanation.setWrapStyleWord(true);
        explanation.setBorder(Theme.padding(2, 13, 6));
        explanation.setRows(3);
        top.add(explanation, BorderLayout.CENTER);
        var rowBand = new JPanel(new BorderLayout());
        rowBand.setOpaque(false);
        rowBand.setBorder(Theme.padding(0, 13, 6));
        rowBand.add(rowInfo);
        top.add(rowBand, BorderLayout.SOUTH);
        body.add(top, BorderLayout.NORTH);
        styleTable();
        var tableScroll = Theme.scroll(table);
        tableScroll.getViewport().setBackground(Theme.PANEL);
        tableScroll.setColumnHeaderView(table.getTableHeader());
        body.add(tableScroll);
        visual.add(body);

        JPanel row = new JPanel(new Panes(tables, query, visual));
        row.setOpaque(false);
        row.add(tables);
        row.add(query);
        row.add(visual);
        return row;
    }

    /**
     * Ordnet Tabellenübersicht, Editor und Abarbeitung an: nebeneinander, solange jede Spalte ihre Mindestbreite
     * behält; sonst Editor und Abarbeitung nebeneinander (Tabellen darüber links); zuletzt alles untereinander.
     */
    private static final class Panes implements LayoutManager {
        private final Component tables;
        private final Component query;
        private final Component visual;

        Panes(Component tables, Component query, Component visual) {
            this.tables = tables;
            this.query = query;
            this.visual = visual;
        }

        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }
        @Override public Dimension preferredLayoutSize(Container parent) { return new Dimension(Theme.scaled(900), Theme.scaled(420)); }
        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(Theme.scaled(300), Theme.scaled(300)); }

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int x = in.left;
            int y = in.top;
            int w = parent.getWidth() - in.left - in.right;
            int h = parent.getHeight() - in.top - in.bottom;
            int gap = Theme.scaled(7);
            tables.setVisible(true);
            int minTables = Theme.scaled(150);
            int minQuery = Theme.scaled(290);
            int minVisual = Theme.scaled(330);
            if (w >= minTables + minQuery + minVisual + 2 * gap) {
                int spare = w - 2 * gap;
                int wt = Math.max(minTables, (int) Math.round(spare * 0.17));
                int wq = Math.max(minQuery, (int) Math.round(spare * 0.38));
                int wv = spare - wt - wq;
                if (wv < minVisual) {
                    wq -= minVisual - wv;
                    wv = minVisual;
                }
                tables.setBounds(x, y, wt, h);
                query.setBounds(x + wt + gap, y, wq, h);
                visual.setBounds(x + wt + wq + 2 * gap, y, wv, h);
            } else if (w >= minQuery + minVisual + gap) {
                int wl = Math.max(minQuery, (int) Math.round((w - gap) * 0.45));
                int wr = w - gap - wl;
                if (wr < minVisual) {
                    wl -= minVisual - wr;
                    wr = minVisual;
                }
                int ht = Math.max(Theme.scaled(110), (int) Math.round((h - gap) * 0.28));
                tables.setBounds(x, y, wl, ht);
                query.setBounds(x, y + ht + gap, wl, Math.max(0, h - ht - gap));
                visual.setBounds(x + wl + gap, y, wr, h);
            } else {
                // sehr schmal: Tabellenübersicht ausblenden, Editor über Abarbeitung
                tables.setVisible(false);
                int hq = (int) Math.round((h - gap) * 0.5);
                query.setBounds(x, y, w, hq);
                visual.setBounds(x, y + hq + gap, w, Math.max(0, h - hq - gap));
                return;
            }
        }
    }

    private void styleText(JTextArea area, boolean mono) {
        area.setBackground(Theme.PANEL);
        area.setForeground(Theme.TEXT);
        area.setCaretColor(Theme.TEXT);
        area.setSelectionColor(Theme.GREEN_SURFACE);
        area.setSelectedTextColor(Theme.TEXT);
        area.setBorder(Theme.padding(8, 12, 8));
        if (mono) area.setFont(Theme.MONO);
    }

    private void styleTable() {
        table.setName("sql-table");
        table.setBackground(Theme.PANEL);
        table.setForeground(Theme.TEXT);
        table.setGridColor(Theme.EDGE);
        table.setRowHeight(25);
        table.setFont(Theme.sans(Font.PLAIN, 13));
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setSelectionBackground(Theme.GREEN_SURFACE);
        table.setSelectionForeground(Theme.TEXT);
        table.getTableHeader().setBackground(Theme.SURFACE);
        table.getTableHeader().setForeground(Theme.TEXT);
        table.getTableHeader().setFont(Theme.sans(Font.BOLD, 13));
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
                boolean dropped = row < model.rows.size() && model.rows.get(row).dropped();
                String text = value == null ? "NULL" : Database.format(value);
                super.getTableCellRendererComponent(t, dropped ? "<html><s>" + escape(text) + "</s></html>" : text, selected, focus, row, col);
                setBorder(Theme.padding(0, 8, 0));
                setHorizontalAlignment(value instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT);
                if (dropped) {
                    setBackground(Theme.RED_SURFACE);
                    setForeground(Theme.RED);
                } else {
                    setBackground(selected ? Theme.GREEN_SURFACE : Theme.PANEL);
                    setForeground(value == null ? Theme.DIM : Theme.TEXT);
                }
                return this;
            }
        });
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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

    private JPanel navigation() {
        var container = Theme.card();
        var actions = new JPanel(new BorderLayout(10, 0));
        actions.setOpaque(false);
        actions.setBorder(Theme.padding(9, 12, 9));
        var controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.setOpaque(false);
        controls.add(back);
        controls.add(next);
        controls.add(ExportImages.saveButton(() -> stageCard, "sql-stufe"));
        actions.add(controls, BorderLayout.WEST);
        actions.add(Theme.label("Mit Weiter und Zurück (oder den Stufen oben) siehst du, wie die Datenbank die Abfrage Schritt für Schritt abarbeitet. "
                + "Durchgestrichene rote Zeilen fallen in dieser Stufe heraus.", 12, false, Theme.MUTED), BorderLayout.CENTER);
        container.add(actions);
        return container;
    }

    private void wire() {
        run.addActionListener(event -> execute());
        back.addActionListener(event -> show(index - 1));
        next.addActionListener(event -> show(index + 1));
        reset.addActionListener(event -> resetDatabase());
        open.addActionListener(event -> openFile());
        save.addActionListener(event -> saveText("Skript speichern", "skript.sql", editor.getText()));
        export.addActionListener(event -> saveText("Datenbank exportieren", sample.name().toLowerCase() + ".sql", database.dump()));
        examples.addActionListener(event -> {
            var menu = new JPopupMenu();
            for (Samples s : Samples.values()) {
                var item = new JMenuItem(s.toString());
                item.addActionListener(choice -> {
                    if (confirmReplace()) loadSample(s);
                });
                menu.add(item);
            }
            menu.show(examples, 0, examples.getHeight());
        });
        int menuKey = System.getProperty("os.name").startsWith("Mac") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuKey), "sql-run");
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "sql-run");
        editor.getActionMap().put("sql-run", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) { execute(); }
        });
        tree.addTreeSelectionListener(event -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node == null) return;
            if (node.getUserObject() instanceof TableNode t) previewTable(t.name());
            else if (node.getParent() instanceof DefaultMutableTreeNode p && p.getUserObject() instanceof TableNode t) previewTable(t.name());
        });
    }

    // ------------------------------------------------------------ Aktionen

    /** Lädt eine Beispieldatenbank samt Beispielabfrage in den Editor. */
    void loadSample(Samples chosen) {
        sample = chosen;
        database = chosen.load();
        loadedText = chosen.query();
        editor.setText(loadedText);
        editor.setCaretPosition(0);
        messages.setForeground(Theme.MUTED);
        messages.setText("Beispiel „" + chosen + "“ geladen. Drücke „SQL ausführen“ und gehe dann mit „Weiter“ durch die Stufen.");
        clearStages("Noch keine Abfrage ausgeführt");
        refreshTree();
    }

    private void resetDatabase() {
        database = sample.load();
        messages.setForeground(Theme.MUTED);
        messages.setText("Die Datenbank „" + sample + "“ wurde auf den Ausgangszustand zurückgesetzt. Dein Text im Editor bleibt erhalten.");
        clearStages("Datenbank zurückgesetzt");
        refreshTree();
    }

    private boolean confirmReplace() {
        String text = editor.getText();
        if (text.isBlank() || text.equals(loadedText)) return true;
        return JOptionPane.showConfirmDialog(this, "Der Editor enthält eigenen Text. Soll er ersetzt werden?", "Beispiel laden",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
    }

    /** Führt markierten Text oder das ganze Skript aus. */
    void execute() {
        String selected = editor.getSelectedText();
        String sql = selected != null && !selected.isBlank() ? selected : editor.getText();
        if (sql.isBlank()) {
            showMessages(List.of(), "Der Editor ist leer. Schreibe zum Beispiel: SELECT * FROM schueler;");
            return;
        }
        showOutcomes(safely(database, sql));
    }

    /** Führt SQL aus und fängt auch unerwartete Fehler ab, damit die Oberfläche bedienbar bleibt. */
    private static List<Outcome> safely(Database db, String sql) {
        try {
            return db.execute(sql);
        } catch (Throwable problem) {
            if (problem instanceof ThreadDeath || problem instanceof VirtualMachineError && !(problem instanceof StackOverflowError)) {
                throw (Error) problem;
            }
            String why = problem instanceof StackOverflowError
                    ? "Ausdruck zu tief verschachtelt: Die Anweisung enthält zu viele ineinander liegende Klammern oder Unterabfragen."
                    : "Die Anweisung konnte nicht ausgeführt werden (" + problem.getClass().getSimpleName() + "). Bitte vereinfache sie.";
            return List.of(new Outcome(sql.strip(), why, null, true));
        }
    }

    /** Ersetzt die Datenbank durch das Ergebnis eines Skripts (Import). */
    void importScript(String script) {
        var fresh = new Database();
        var outcomes = safely(fresh, script);
        if (outcomes.stream().anyMatch(Outcome::error)) {
            showOutcomes(outcomes);
            return;
        }
        database = fresh;
        sample = Samples.LEER;
        refreshTree();
        showOutcomes(outcomes);
    }

    private void showOutcomes(List<Outcome> outcomes) {
        var sb = new StringBuilder();
        boolean failed = false;
        Outcome withPipeline = null;
        for (Outcome o : outcomes) {
            String first = o.sql().lines().findFirst().orElse("");
            if (first.length() > 60) first = first.substring(0, 57) + "…";
            sb.append(o.error() ? "✗ " : "✓ ").append(first.isBlank() ? "" : first + "\n   ").append(o.message()).append("\n");
            if (o.error()) failed = true;
            else if (o.pipeline() != null) withPipeline = o;
        }
        refreshTree();
        showMessages(outcomes, sb.toString().strip());
        messages.setForeground(failed ? Theme.RED : Theme.TEXT);
        if (withPipeline != null && !failed) {
            setStages(withPipeline.pipeline());
        } else if (failed) {
            clearStages("Fehler in der Anweisung – siehe Meldungen links unten");
            Outcome error = outcomes.get(outcomes.size() - 1);
            explanation.setText(error.message());
            explanation.setForeground(Theme.RED);
        } else {
            clearStages("Anweisung ausgeführt");
            explanation.setText(outcomes.get(outcomes.size() - 1).message());
        }
    }

    private void showMessages(List<Outcome> outcomes, String text) {
        messages.setForeground(Theme.TEXT);
        messages.setText(text);
        messages.setCaretPosition(0);
    }

    private void setStages(Database.Pipeline pipeline) {
        var list = new ArrayList<>(pipeline.stages());
        if (!list.isEmpty() && !list.get(list.size() - 1).name().equals("UPDATE") && !list.get(list.size() - 1).name().equals("DELETE")) {
            var rows = new ArrayList<StageRow>();
            for (Object[] r : pipeline.rows()) rows.add(new StageRow(r, false));
            list.add(new Stage("ERGEBNIS", "Das ist das Ergebnis der Abfrage.", pipeline.columns(), rows));
        }
        stages = list;
        show(0);
    }

    private void previewTable(String name) {
        Database.Table t = database.table(name);
        if (t == null) return;
        var rows = new ArrayList<StageRow>();
        for (Object[] r : t.rows()) rows.add(new StageRow(r, false));
        var cols = new ArrayList<String>();
        for (Database.Column c : t.columns()) cols.add(c.name());
        stages = List.of(new Stage("TABELLE", "Inhalt der Tabelle „" + t.name() + "“. Spalten: " + String.join(", ",
                t.columns().stream().map(c -> c.name() + " " + c.type() + (c.primaryKey() ? " (Primärschlüssel)" : "")).toList()) + ".", cols, rows));
        show(0);
    }

    private void clearStages(String title) {
        stages = List.of();
        index = 0;
        model.set(List.of(), List.of());
        stageInfo.setText(title);
        rowInfo.setText(" ");
        explanation.setForeground(Theme.TEXT);
        explanation.setText("");
        chips.removeAll();
        chips.revalidate();
        chips.repaint();
        back.setEnabled(false);
        next.setEnabled(false);
    }

    private void show(int target) {
        if (stages.isEmpty()) return;
        index = Math.max(0, Math.min(stages.size() - 1, target));
        Stage stage = stages.get(index);
        model.set(stage.columns(), stage.rows());
        sizeColumns();
        var scroll = SwingUtilities.getAncestorOfClass(JScrollPane.class, table);
        if (scroll != null) scroll.revalidate();
        stageInfo.setText("Stufe " + (index + 1) + " von " + stages.size() + ": " + stage.name());
        int dropped = stage.rows().size() - stage.kept();
        rowInfo.setText(stage.rows().size() + (stage.rows().size() == 1 ? " Zeile" : " Zeilen") + " angezeigt"
                + (dropped > 0 ? " · " + dropped + " fallen in dieser Stufe heraus" : ""));
        explanation.setForeground(Theme.TEXT);
        explanation.setText(stage.explanation());
        explanation.setCaretPosition(0);
        chips.removeAll();
        for (int i = 0; i < stages.size(); i++) {
            final int target2 = i;
            JButton chip = Theme.button(stages.get(i).name(), i == index);
            chip.addActionListener(event -> show(target2));
            chips.add(chip);
        }
        chips.revalidate();
        chips.repaint();
        back.setEnabled(index > 0);
        next.setEnabled(index < stages.size() - 1);
    }

    private void sizeColumns() {
        var metrics = table.getFontMetrics(table.getFont());
        var headerMetrics = table.getTableHeader().getFontMetrics(table.getTableHeader().getFont());
        for (int c = 0; c < table.getColumnCount(); c++) {
            int width = headerMetrics.stringWidth(String.valueOf(model.getColumnName(c))) + 24;
            for (int r = 0; r < Math.min(model.getRowCount(), 200); r++) {
                Object v = model.getValueAt(r, c);
                width = Math.max(width, metrics.stringWidth(v == null ? "NULL" : Database.format(v)) + 24);
            }
            table.getColumnModel().getColumn(c).setPreferredWidth(Math.min(width, 320));
        }
    }

    private void refreshTree() {
        root.removeAllChildren();
        int rows = 0;
        for (String name : database.tableNames()) {
            Database.Table t = database.table(name);
            var node = new DefaultMutableTreeNode(new TableNode(t.name(), t.rows().size()));
            for (Database.Column c : t.columns()) {
                node.add(new DefaultMutableTreeNode(c.name() + "  " + c.type() + (c.primaryKey() ? "  🔑" : "")
                        + (c.notNull() && !c.primaryKey() ? "  NOT NULL" : "")));
            }
            root.add(node);
            rows += t.rows().size();
        }
        treeModel.reload();
        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        dbInfo.setText(database.tableNames().size() + " Tabellen · " + rows + " Zeilen");
    }

    private void openFile() {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("SQL-Skripte (*.sql)", "sql"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            String text = Files.readString(chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            Object[] options = {"Als neue Datenbank laden", "Nur in den Editor", "Abbrechen"};
            int choice = JOptionPane.showOptionDialog(this, "Das Skript „" + chooser.getSelectedFile().getName()
                            + "“ wurde gelesen.\nSoll es als neue Datenbank ausgeführt werden (ersetzt die aktuelle Datenbank)?",
                    "SQL-Skript öffnen", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            if (choice == 0) {
                importScript(text);
            } else if (choice == 1) {
                editor.setText(text);
                editor.setCaretPosition(0);
                loadedText = text;
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Die Datei konnte nicht gelesen werden: " + e.getMessage(), "SQL öffnen", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void saveText(String title, String suggestion, String text) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setSelectedFile(new java.io.File(suggestion));
        chooser.setFileFilter(new FileNameExtensionFilter("SQL-Skripte (*.sql)", "sql"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File file = chooser.getSelectedFile();
        if (!file.getName().contains(".")) file = new java.io.File(file.getParentFile(), file.getName() + ".sql");
        try {
            Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Die Datei konnte nicht gespeichert werden: " + e.getMessage(), title, JOptionPane.ERROR_MESSAGE);
        }
    }

    // --------------------------------------------------------- Tabellenmodell

    private static final class StageModel extends AbstractTableModel {
        private List<String> columns = List.of();
        private List<StageRow> rows = List.of();

        void set(List<String> columns, List<StageRow> rows) {
            this.columns = columns;
            this.rows = rows;
            fireTableStructureChanged();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return columns.size(); }
        @Override public String getColumnName(int column) { return columns.get(column); }
        @Override public Object getValueAt(int row, int column) { return rows.get(row).values()[column]; }
    }
}
