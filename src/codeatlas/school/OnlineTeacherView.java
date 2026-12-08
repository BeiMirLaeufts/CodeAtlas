package codeatlas.school;

import codeatlas.school.online.Accounts;
import codeatlas.school.online.Assignment;
import codeatlas.school.online.ClassAccess;
import codeatlas.school.online.OnlineBackend;
import codeatlas.school.online.Session;

import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/**
 * Ansicht der Lehrkraft in der Online-Klasse: Reiter "Klasse" (Konten), "Aufgaben" (bearbeiten, veröffentlichen,
 * zurückziehen) und "Abgaben" (aus dem Online-Speicher mit Prüfstatus, auswerten, Rückmeldung senden).
 * Alle Aufrufe des Online-Speichers laufen im Hintergrund.
 */
final class OnlineTeacherView extends JPanel {
    /** Eine Aufgabe mit ihrem Veröffentlichungsstatus. */
    record TaskRow(Task task, boolean published, String state, Assignment assignment) {
        @Override
        public String toString() {
            return task.title();
        }
    }

    /** Eine Zeile der Abgabenübersicht. */
    static final class Row {
        final String user;
        final String name;
        final OnlineBackend.Status status;
        final String time;
        final String note;
        final Submission submission;
        final boolean imported;
        volatile TestRunner.Outcome outcome;
        Feedback feedback;

        Row(String user, String name, OnlineBackend.Status status, String time, String note, Submission submission,
            boolean imported) {
            this.user = user;
            this.name = name;
            this.status = status;
            this.time = time;
            this.note = note;
            this.submission = submission;
            this.imported = imported;
        }

        boolean evaluable() {
            return submission != null && (imported || status == OnlineBackend.Status.OK);
        }

        String statusText() {
            if (imported) return "importiert";
            return switch (status) {
                case OK -> "OK";
                case SIGNATURE_INVALID -> "⚠ Signatur ungültig";
                case UNREADABLE -> "⚠ nicht lesbar";
            };
        }

        String testsText() {
            TestRunner.Outcome result = outcome;
            if (result == null) return feedback != null && feedback.total() > 0 ? feedback.passed() + "/" + feedback.total() : "–";
            return result.compiled() ? result.passed() + "/" + result.total() : "Fehler";
        }

        int[] points(Task task) {
            TestRunner.Outcome result = outcome;
            if (result != null) return new int[]{Grading.points(task, result), task.maxPoints()};
            if (feedback != null && feedback.maxPoints() > 0) return new int[]{feedback.points(), feedback.maxPoints()};
            return null;
        }

        String pointsText(Task task) {
            int[] values = points(task);
            return values == null ? "–" : Grading.percentText(values[0], values[1]);
        }

        int suggestion(Task task) {
            int[] values = points(task);
            return values == null ? 0 : Grading.suggest(task, Grading.percent(values[0], values[1]));
        }
    }

    /** Eine frühere Version einer Abgabe (Historie). */
    record Version(OnlineBackend.Received received, int number, int total) {
        @Override
        public String toString() {
            return "Version " + number + " von " + total + " · " + prettyTime(received.time())
                    + (received.status() == OnlineBackend.Status.OK ? "" : " · ⚠");
        }
    }

    static String prettyTime(String stamp) {
        if (stamp.matches("\\d{8}T\\d{9}.*")) {
            return stamp.substring(6, 8) + "." + stamp.substring(4, 6) + "." + stamp.substring(0, 4) + " "
                    + stamp.substring(9, 11) + ":" + stamp.substring(11, 13) + ":" + stamp.substring(13, 15);
        }
        return stamp;
    }

    private final SchoolHost host;
    private final Session session;
    private final OnlineBackend backend;
    private final Accounts accounts;
    private final EvalCache cache;
    final Async.Busy busy = new Async.Busy();
    final JTabbedPane tabs = new JTabbedPane();
    final OnlineClassPanel classPanel;

    // Aufgaben
    private final DefaultListModel<TaskRow> taskModel = new DefaultListModel<>();
    final JList<TaskRow> taskList = new JList<>(taskModel);
    private final JTextArea taskInfo = Ui.area(5, false);
    final JButton newTask = Ui.primary("Neue Aufgabe …");
    final JButton editTask = Ui.button("Bearbeiten …");
    final JButton publish = Ui.button("Veröffentlichen …");
    final JButton unpublish = Ui.button("Zurückziehen");
    final JButton importTask = Ui.button("Paket importieren …");
    final JButton deleteTask = Ui.button("Löschen …");
    final JButton tryOut = Ui.button("Probelauf mit Editor-Code");
    final JButton reloadTasks = Ui.button("Aktualisieren");

    // Abgaben
    final JComboBox<TaskRow> submissionTask = new JComboBox<>();
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, List<Row>> importedRows = new HashMap<>();
    private final SubmissionTable tableModel = new SubmissionTable();
    final JTable table = new JTable(tableModel);
    private final JTextArea detail = Ui.area(7, false);
    private final JComboBox<Version> versions = new JComboBox<>();
    final JTextField grade = Ui.field(8);
    final JTextArea comment = Ui.area(3, true);
    private final JTextArea stats = Ui.note(" ");
    private final JLabel suggestionLabel = Ui.label(" ", 12, false, Ui.MUTED);
    final JButton evaluate = Ui.primary("Alle auswerten");
    final JButton reloadRows = Ui.button("Aktualisieren");
    final JButton importSubmissions = Ui.button("Datei importieren …");
    final JButton send = Ui.primary("Rückmeldung senden");
    final JButton suggest = Ui.button("Noten vorschlagen");
    final JButton view = Ui.button("Code im Editor ansehen");
    private volatile boolean cancelRequested;
    private boolean evaluating;
    private boolean loading;
    private boolean refreshing;
    private Row shownRow;
    private Task shownTask;
    private Async.Job historyJob;
    private int generation;

    OnlineTeacherView(SchoolPanel parent, SchoolHost host, Session session, ClassAccess access) {
        super(new BorderLayout());
        this.host = host;
        this.session = session;
        this.backend = session.backend();
        this.accounts = new Accounts(session);
        this.cache = parent.cache();
        setBackground(Ui.PANEL);
        classPanel = new OnlineClassPanel(accounts, access, busy);
        tabs.addTab("Klasse", classPanel);
        tabs.addTab("Aufgaben", tasksTab());
        tabs.addTab("Abgaben", submissionsTab());
        add(tabs, BorderLayout.CENTER);
        var south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.setBorder(Ui.padding(2, 12, 6));
        south.add(busy, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        classPanel.refresh();
        refreshTasks(null);
    }

    boolean running() {
        return evaluating || busy.busy();
    }

    // ================================================================ Aufgaben

    private JPanel tasksTab() {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(8, 12, 8));
        taskList.setBackground(Ui.SURFACE);
        taskList.setForeground(Ui.TEXT);
        taskList.setSelectionBackground(Ui.EDGE);
        taskList.setSelectionForeground(Ui.TEXT);
        taskList.setCellRenderer(new TaskRowRenderer());
        taskList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !loading) showTaskInfo();
        });
        panel.add(Ui.scroll(taskList), BorderLayout.CENTER);
        var south = Ui.column();
        var info = Ui.scroll(taskInfo);
        info.setAlignmentX(LEFT_ALIGNMENT);
        south.add(info);
        south.add(Box.createVerticalStrut(8));
        var buttons = new JPanel(new GridLayout(4, 2, 6, 6));
        buttons.setOpaque(false);
        for (JButton button : List.of(newTask, editTask, publish, unpublish, importTask, tryOut, deleteTask, reloadTasks)) {
            buttons.add(button);
        }
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        south.add(buttons);
        panel.add(south, BorderLayout.SOUTH);
        newTask.addActionListener(event -> createTask());
        editTask.addActionListener(event -> editTask());
        publish.addActionListener(event -> askPublish());
        unpublish.addActionListener(event -> askUnpublish());
        importTask.addActionListener(event -> {
            Path file = Ui.choose(this, false, "Aufgabenpaket (*.catask, *.zip)", null, false, "catask", "zip");
            if (file != null) importTaskFile(file);
        });
        tryOut.addActionListener(event -> tryTests());
        deleteTask.addActionListener(event -> askDelete());
        reloadTasks.addActionListener(event -> refreshTasks(null));
        return panel;
    }

    private static final class TaskRowRenderer implements javax.swing.ListCellRenderer<TaskRow> {
        private final JPanel panel = new JPanel(new BorderLayout());
        private final JLabel name = new JLabel();
        private final JLabel meta = new JLabel();

        TaskRowRenderer() {
            panel.add(name, BorderLayout.NORTH);
            panel.add(meta, BorderLayout.SOUTH);
            panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 6, 3, 6));
        }

        @Override
        public java.awt.Component getListCellRendererComponent(JList<? extends TaskRow> list, TaskRow row, int index,
                                                               boolean selected, boolean focus) {
            var foreground = selected ? list.getSelectionForeground() : list.getForeground();
            panel.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            name.setForeground(foreground);
            meta.setForeground(foreground);
            String info = row.state() + (row.task().due().isEmpty() ? "" : " · Frist " + row.task().due());
            name.setFont(codeatlas.ui.Fonts.safe(list.getFont().deriveFont(java.awt.Font.BOLD), row.task().title()));
            meta.setFont(codeatlas.ui.Fonts.safe(list.getFont().deriveFont(list.getFont().getSize2D() - 1), info));
            name.setText(row.task().title());
            meta.setText(info);
            return panel;
        }
    }

    TaskRow selectedTask() {
        return taskList.getSelectedValue();
    }

    List<TaskRow> taskRows() {
        var list = new ArrayList<TaskRow>();
        for (int i = 0; i < taskModel.size(); i++) list.add(taskModel.get(i));
        return list;
    }

    void selectTask(String id) {
        for (int i = 0; i < taskModel.size(); i++) {
            if (taskModel.get(i).task().id().equals(id)) {
                taskList.setSelectedIndex(i);
                submissionTask.setSelectedIndex(i);
            }
        }
    }

    private void showTaskInfo() {
        TaskRow row = selectedTask();
        boolean has = row != null;
        for (JButton button : List.of(editTask, publish, unpublish, tryOut, deleteTask)) button.setEnabled(has);
        if (has) unpublish.setEnabled(row.published());
        if (!has) {
            taskInfo.setText("Wählen Sie eine Aufgabe oder erstellen Sie eine neue. Neue Aufgaben sind zuerst Entwürfe: "
                    + "Die Schüler sehen sie erst nach \"Veröffentlichen\".");
            return;
        }
        Task task = row.task();
        var text = new StringBuilder();
        text.append(task.title()).append("\n").append(row.state()).append("\nDatei: ").append(task.fileName())
                .append(task.due().isEmpty() ? "" : " · Frist: " + task.due()).append("\n\n");
        int number = 1;
        for (TestSpec test : task.tests()) {
            text.append(number++).append(". ").append(test.name()).append(" (").append(test.kind()).append(")")
                    .append(test.weight() > 1 ? ", Gewicht " + test.weight() : "")
                    .append(test.hidden() ? ", versteckt" : "").append("\n");
        }
        if (task.tests().isEmpty()) text.append("Noch keine automatischen Tests.");
        else text.append("\nPunkte: ").append(task.maxPoints());
        taskInfo.setText(text.toString());
        taskInfo.setCaretPosition(0);
    }

    /** Lädt Aufgaben samt Veröffentlichungsstatus neu. */
    void refreshTasks(String selectId) {
        refreshTasks(selectId, null);
    }

    void refreshTasks(String selectId, Runnable then) {
        String keep = selectId != null ? selectId : selectedTask() == null ? null : selectedTask().task().id();
        busy.run("Aufgaben werden geladen …", () -> {
            var result = new ArrayList<TaskRow>();
            for (Task task : backend.tasks()) {
                boolean published = backend.isPublished(task.id());
                String state = "Entwurf (für Schüler nicht sichtbar)";
                Assignment assignment = Assignment.everyone();
                if (published) {
                    assignment = backend.assignment(task.id());
                    state = assignment.all() ? "veröffentlicht für alle"
                            : "veröffentlicht für " + assignment.users().size() + " ausgewählte";
                }
                result.add(new TaskRow(task, published, state, assignment));
            }
            return result;
        }, list -> {
            loading = true;
            try {
                taskModel.clear();
                submissionTask.removeAllItems();
                for (TaskRow row : list) {
                    taskModel.addElement(row);
                    submissionTask.addItem(row);
                }
                for (int i = 0; i < taskModel.size(); i++) {
                    if (taskModel.get(i).task().id().equals(keep)) {
                        taskList.setSelectedIndex(i);
                        submissionTask.setSelectedIndex(i);
                    }
                }
                if (taskList.getSelectedIndex() < 0 && !taskModel.isEmpty()) {
                    taskList.setSelectedIndex(0);
                    submissionTask.setSelectedIndex(0);
                }
            } finally {
                loading = false;
            }
            showTaskInfo();
            loadRows(then);
        });
    }

    private void createTask() {
        Task task = TaskEditor.edit(this, null, host::source);
        if (task != null) saveTask(task, false, "Aufgabe gespeichert. Sie ist noch ein Entwurf: Die Schüler sehen sie erst nach \"Veröffentlichen\".");
    }

    private void editTask() {
        TaskRow existing = selectedTask();
        if (existing == null) return;
        Task task = TaskEditor.edit(this, existing.task(), host::source);
        if (task != null) saveTask(task, existing.published(), "Aufgabe gespeichert.");
    }

    /**
     * Speichert die Aufgabe verschlüsselt im Repository. Der Kern veröffentlicht beim Speichern immer; ein Entwurf
     * wird deshalb sofort wieder zurückgezogen (kurze Zeit ist er sichtbar).
     */
    void saveTask(Task task, boolean keepPublished, String message) {
        busy.run("Aufgabe wird gespeichert …", () -> {
            backend.saveTask(task);
            if (!keepPublished) backend.unpublish(task.id());
            return task;
        }, saved -> {
            busy.ok(message);
            refreshTasks(saved.id());
        });
    }

    // ---- Veröffentlichen ----

    private void askPublish() {
        TaskRow row = selectedTask();
        if (row == null) return;
        busy.run("Klassenliste wird geladen …", accounts::list, infos -> {
            if (java.awt.GraphicsEnvironment.isHeadless()) return;
            showPublishDialog(row, infos);
        });
    }

    private void showPublishDialog(TaskRow row, List<Accounts.Info> infos) {
        var due = Ui.field(12);
        due.setText(row.task().due());
        var all = Ui.radio("An alle Schülerinnen und Schüler");
        var some = Ui.radio("Nur an ausgewählte");
        var group = new javax.swing.ButtonGroup();
        group.add(all);
        group.add(some);
        Assignment current = row.assignment();
        all.setSelected(current.all());
        some.setSelected(!current.all());
        var checks = Ui.column();
        var boxes = new ArrayList<JCheckBox>();
        var users = new ArrayList<String>();
        for (Accounts.Info info : infos) {
            var box = Ui.check(info.displayName() + " (" + info.user() + ")");
            box.setForeground(Ui.TEXT);
            box.setSelected(current.includes(info.user()));
            box.setAlignmentX(LEFT_ALIGNMENT);
            boxes.add(box);
            users.add(info.user());
            checks.add(box);
        }
        var scroll = Ui.scroll(checks);
        scroll.setPreferredSize(new java.awt.Dimension(codeatlas.ui.Look.scaled(320), codeatlas.ui.Look.scaled(160)));
        var form = Ui.column();
        form.setBorder(Ui.padding(4, 4, 4));
        form.add(left(Ui.label(row.task().title(), 14, true, Ui.TEXT)));
        form.add(left(Ui.label("Frist (Datum als JJJJ-MM-TT, leer = keine Frist)", 12, false, Ui.MUTED)));
        form.add(left(due));
        form.add(Box.createVerticalStrut(6));
        form.add(left(all));
        form.add(left(some));
        form.add(left(scroll));
        form.add(Box.createVerticalStrut(4));
        form.add(left(Ui.note("Die Aufgabe liegt für alle in der Klasse lesbar im Klassenordner; \"ausgewählte\" bestimmt nur, wer sie in "
                + "CodeAtlas sieht. Die Frist ist ein Hinweis, Abgaben danach sind weiter möglich.")));
        codeatlas.ui.Look.adopt(form);
        int choice = JOptionPane.showOptionDialog(this, form, "Aufgabe veröffentlichen", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Veröffentlichen", "Abbrechen"}, "Veröffentlichen");
        if (choice != 0) return;
        Assignment assignment;
        if (all.isSelected()) {
            assignment = Assignment.everyone();
        } else {
            var chosen = new LinkedHashSet<String>();
            for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isSelected()) chosen.add(users.get(i));
            assignment = Assignment.only(chosen);
        }
        publish(row.task(), due.getText(), assignment);
    }

    private static javax.swing.JComponent left(javax.swing.JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    /** Veröffentlicht die Aufgabe mit Frist für alle oder ausgewählte Schüler. */
    void publish(Task task, String dueText, Assignment assignment) {
        String dueValue = dueText == null ? "" : dueText.strip();
        if (!dueValue.isEmpty()) {
            try {
                LocalDate.parse(dueValue);
            } catch (DateTimeParseException exception) {
                busy.error("Die Frist \"" + dueValue + "\" ist kein Datum. Bitte so schreiben: 2026-12-31.");
                return;
            }
        }
        Task updated = new Task(task.id(), task.title(), task.description(), task.hints(), task.starterCode(),
                task.fileName(), dueValue, task.tests(), task.gradeScheme(), task.hideExpected());
        busy.run("Aufgabe wird veröffentlicht …", () -> {
            backend.saveTask(updated);
            backend.assign(updated.id(), assignment);
            return updated;
        }, saved -> {
            busy.ok("Veröffentlicht für " + (assignment.all() ? "alle" : assignment.users().size() + " ausgewählte Personen")
                    + (dueValue.isEmpty() ? "." : " mit Frist " + dueValue + "."));
            refreshTasks(saved.id());
        });
    }

    private void askUnpublish() {
        TaskRow row = selectedTask();
        if (row == null) return;
        if (!java.awt.GraphicsEnvironment.isHeadless() && JOptionPane.showConfirmDialog(this,
                "Aufgabe \"" + row.task().title() + "\" zurückziehen? Schüler sehen sie dann nicht mehr (bereits abgegebene "
                        + "Lösungen bleiben erhalten).", "Aufgabe zurückziehen", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        unpublish(row.task().id());
    }

    void unpublish(String id) {
        busy.run("Aufgabe wird zurückgezogen …", () -> {
            backend.unpublish(id);
            return id;
        }, done -> {
            busy.ok("Die Aufgabe ist zurückgezogen (jetzt ein Entwurf).");
            refreshTasks(id);
        });
    }

    private void askDelete() {
        TaskRow row = selectedTask();
        if (row == null) return;
        if (!java.awt.GraphicsEnvironment.isHeadless() && JOptionPane.showConfirmDialog(this,
                "Aufgabe \"" + row.task().title() + "\" endgültig löschen?\nAbgaben und Rückmeldungen bleiben im Klassenordner erhalten.",
                "Aufgabe löschen", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        deleteTask(row.task().id());
    }

    void deleteTask(String id) {
        busy.run("Aufgabe wird gelöscht …", () -> {
            backend.deleteTask(id);
            return id;
        }, done -> {
            busy.ok("Aufgabe gelöscht.");
            refreshTasks(null);
        });
    }

    /** Liest ein .catask-Paket und speichert es als Entwurf (vollständige eigene Aufgaben bleiben unverändert). */
    void importTaskFile(Path file) {
        busy.run("Paket wird importiert …", () -> {
            Task task = Packages.readTask(file);
            var existing = backend.task(task.id());
            if (existing.isPresent() && existing.get().forStudents().equals(task) && !existing.get().equals(task)) {
                return new Object[]{existing.get(), Boolean.FALSE};
            }
            backend.saveTask(task);
            backend.unpublish(task.id());
            return new Object[]{task, Boolean.TRUE};
        }, result -> {
            busy.ok(result[1] == Boolean.TRUE ? "Aufgabe importiert (Entwurf)."
                    : "Dieses Paket ist die Schülerfassung einer Aufgabe, die Sie schon haben; Ihre vollständige Aufgabe bleibt unverändert.");
            refreshTasks(((Task) result[0]).id());
        });
    }

    private void tryTests() {
        TaskRow row = selectedTask();
        if (row == null) return;
        String source = host.source();
        taskInfo.setText("Tests laufen …");
        new SwingWorker<TestRunner.Outcome, Void>() {
            @Override
            protected TestRunner.Outcome doInBackground() {
                return TestRunner.run(row.task(), source);
            }

            @Override
            protected void done() {
                try {
                    TestRunner.Outcome outcome = get();
                    taskInfo.setText("Probelauf mit dem Editor-Code: " + outcome.summary() + "\n\n" + Ui.describe(outcome));
                    taskInfo.setCaretPosition(0);
                } catch (InterruptedException | ExecutionException exception) {
                    taskInfo.setText("Probelauf fehlgeschlagen: " + exception.getMessage());
                }
            }
        }.execute();
    }

    // ================================================================ Abgaben

    private final class SubmissionTable extends AbstractTableModel {
        private final String[] columns = {"Name", "Status", "Tests", "Punkte", "Note"};

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int index, int column) {
            Row row = rows.get(index);
            Task task = currentTask();
            return switch (column) {
                case 0 -> row.name;
                case 1 -> row.statusText();
                case 2 -> row.testsText();
                case 3 -> task == null ? "–" : row.pointsText(task);
                default -> row.feedback == null || row.feedback.grade().isEmpty() ? "–" : row.feedback.grade();
            };
        }
    }

    private JPanel submissionsTab() {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(8, 12, 8));
        Ui.style(submissionTask);
        submissionTask.addActionListener(event -> {
            if (!loading) {
                if (submissionTask.getSelectedIndex() >= 0) taskList.setSelectedIndex(submissionTask.getSelectedIndex());
                loadRows(null);
            }
        });
        var top = Ui.column();
        submissionTask.setAlignmentX(LEFT_ALIGNMENT);
        top.add(submissionTask);
        top.add(Box.createVerticalStrut(6));
        var bar = new JPanel(new GridLayout(1, 3, 6, 0));
        bar.setOpaque(false);
        bar.add(reloadRows);
        bar.add(importSubmissions);
        bar.add(evaluate);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        top.add(bar);
        panel.add(top, BorderLayout.NORTH);

        table.setBackground(Ui.SURFACE);
        table.setForeground(Ui.TEXT);
        table.setGridColor(Ui.EDGE);
        table.setSelectionBackground(Ui.EDGE);
        table.setSelectionForeground(Ui.TEXT);
        table.setRowHeight(codeatlas.ui.Look.scaled(24));
        table.getTableHeader().setBackground(Ui.PANEL);
        table.getTableHeader().setForeground(Ui.MUTED);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                    boolean focus, int row, int column) {
                var component = super.getTableCellRendererComponent(t, value, selected, focus, row, column);
                component.setFont(codeatlas.ui.Fonts.safe(t.getFont(), String.valueOf(value)));
                if (!selected && String.valueOf(value).startsWith("⚠")) component.setForeground(Ui.RED);
                return component;
            }
        });
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !refreshing) showRow();
        });
        var tableScroll = Ui.scroll(table);
        tableScroll.getViewport().setBackground(Ui.SURFACE);
        tableScroll.setPreferredSize(new java.awt.Dimension(codeatlas.ui.Look.scaled(300), codeatlas.ui.Look.scaled(130)));

        var center = Ui.column();
        tableScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(tableScroll);
        stats.setAlignmentX(LEFT_ALIGNMENT);
        center.add(stats);
        center.add(Box.createVerticalStrut(4));
        Ui.style(versions);
        versions.setAlignmentX(LEFT_ALIGNMENT);
        versions.setVisible(false);
        versions.addActionListener(event -> {
            if (!refreshing) showVersion();
        });
        center.add(versions);
        var detailScroll = Ui.scroll(detail);
        detailScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(detailScroll);
        center.add(Box.createVerticalStrut(4));
        var gradeRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        gradeRow.setOpaque(false);
        gradeRow.add(Ui.label("Note / Punkte", 12, false, Ui.MUTED));
        gradeRow.add(grade);
        gradeRow.add(suggestionLabel);
        gradeRow.setAlignmentX(LEFT_ALIGNMENT);
        center.add(gradeRow);
        var commentLabel = Ui.label("Kommentar", 12, false, Ui.MUTED);
        commentLabel.setAlignmentX(LEFT_ALIGNMENT);
        center.add(commentLabel);
        var commentScroll = Ui.scroll(comment);
        commentScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(commentScroll);
        var scrolled = Ui.scroll(center);
        scrolled.setBorder(null);
        panel.add(scrolled, BorderLayout.CENTER);

        var buttons = new JPanel(new GridLayout(1, 3, 6, 0));
        buttons.setOpaque(false);
        buttons.add(send);
        buttons.add(suggest);
        buttons.add(view);
        panel.add(buttons, BorderLayout.SOUTH);

        reloadRows.addActionListener(event -> loadRows(null));
        evaluate.addActionListener(event -> {
            if (evaluating) cancelRequested = true;
            else evaluateAll();
        });
        importSubmissions.addActionListener(event -> {
            Path source = Ui.choose(this, false, "Abgaben (*.casub, *.zip oder Ordner)", null, true, "casub", "zip");
            if (source != null) importSubmissionFiles(source);
        });
        send.addActionListener(event -> sendFeedback());
        suggest.addActionListener(event -> suggestGrades());
        view.addActionListener(event -> openSelected());
        return panel;
    }

    private Task currentTask() {
        TaskRow row = (TaskRow) submissionTask.getSelectedItem();
        return row == null ? null : row.task();
    }

    List<Row> rows() {
        return rows;
    }

    private record Loaded(List<Row> rows) {}

    /** Lädt Abgaben, Prüfstatus und Rückmeldungen der gewählten Aufgabe aus dem Online-Speicher. */
    void loadRows(Runnable then) {
        Task task = currentTask();
        int mine = ++generation;
        if (task == null) {
            rows.clear();
            tableModel.fireTableDataChanged();
            showRow();
            if (then != null) then.run();
            return;
        }
        var old = new HashMap<String, Row>();
        for (Row row : rows) if (!row.imported) old.put(row.user, row);
        busy.run("Abgaben werden geladen …", () -> {
            var found = new ArrayList<Row>();
            Map<String, Feedback> feedbacks = new HashMap<>();
            for (Feedback feedback : backend.feedbacks(task.id())) feedbacks.put(feedback.student(), feedback);
            for (OnlineBackend.Received item : backend.received(task.id())) {
                var row = new Row(item.user(), backend.displayName(item.user()), item.status(), item.time(), item.note(),
                        item.submission(), false);
                row.feedback = feedbacks.get(item.user());
                found.add(row);
            }
            return new Loaded(found);
        }, loaded -> {
            if (mine != generation || task != currentTask()) return;
            rows.clear();
            for (Row row : loaded.rows) {
                Row before = old.get(row.user);
                if (before != null && before.submission != null && before.submission.equals(row.submission)) row.outcome = before.outcome;
                if (row.outcome == null && row.submission != null) row.outcome = cache.get(task, row.submission);
                rows.add(row);
            }
            rows.addAll(importedRows.getOrDefault(task.id(), List.of()));
            shownRow = null;
            shownTask = task;
            tableModel.fireTableDataChanged();
            showRow();
            updateStats();
            if (then != null) then.run();
        });
    }

    void select(String user) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).user.equals(user)) table.setRowSelectionInterval(i, i);
    }

    private Row selectedRow() {
        int index = table.getSelectedRow();
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    private void showRow() {
        Row row = selectedRow();
        shownRow = row;
        shownTask = currentTask();
        if (historyJob != null) historyJob.cancel();
        refreshing = true;
        versions.removeAllItems();
        versions.setVisible(false);
        refreshing = false;
        boolean can = row != null && row.submission != null && (!row.imported || knownUser(row));
        send.setEnabled(row != null && can);
        view.setEnabled(row != null && row.submission != null);
        if (row == null) {
            detail.setText("Wählen Sie eine Abgabe in der Liste.");
            grade.setText("");
            comment.setText("");
            suggestionLabel.setText(" ");
            return;
        }
        detail.setText(detailText(row));
        detail.setCaretPosition(0);
        grade.setText(row.feedback == null ? "" : row.feedback.grade());
        comment.setText(row.feedback == null ? "" : row.feedback.comment());
        int suggestion = shownTask == null ? 0 : row.suggestion(shownTask);
        suggestionLabel.setText(suggestion == 0 ? " " : "Vorschlag: Note " + suggestion + " · " + row.pointsText(shownTask));
        if (!row.imported) loadHistory(row);
    }

    private boolean knownUser(Row row) {
        for (Accounts.Info info : classPanel.infos()) if (info.user().equals(row.user)) return true;
        return false;
    }

    String detailText(Row row) {
        var text = new StringBuilder();
        text.append(row.name).append(" (").append(row.user).append(")");
        if (!row.time.isEmpty()) text.append(" · ").append(prettyTime(row.time));
        text.append('\n');
        if (row.status == OnlineBackend.Status.SIGNATURE_INVALID && !row.imported) {
            text.append("⚠ Die Signatur dieser Abgabe ist ungültig: Sie stammt möglicherweise nicht von dieser Person oder wurde "
                    + "verändert. Sie wird nicht automatisch ausgewertet. ").append(row.note).append('\n');
        } else if (row.status == OnlineBackend.Status.UNREADABLE && !row.imported) {
            text.append("⚠ Diese Abgabe ist nicht lesbar (beschädigt oder manipuliert). ").append(row.note).append('\n');
        } else if (row.imported && !knownUser(row)) {
            text.append("Importierte Abgabe ohne passendes Konto: Auswerten ist möglich, eine Rückmeldung kann nur an Personen "
                    + "mit Konto gesendet werden.\n");
        }
        text.append('\n');
        if (row.outcome != null) text.append(row.outcome.summary()).append("\n\n").append(Ui.describe(row.outcome));
        else if (row.evaluable()) text.append("Noch nicht ausgewertet. Mit \"Alle auswerten\" werden die Tests ausgeführt.");
        return text.toString();
    }

    String detailShown() {
        return detail.getText();
    }

    /** Historie der Abgaben dieser Person (im Hintergrund, ohne die Bedienung zu sperren). */
    private void loadHistory(Row row) {
        Task task = currentTask();
        if (task == null) return;
        historyJob = Async.run(() -> backend.history(task.id(), row.user), list -> {
            if (row != shownRow) return;
            refreshing = true;
            try {
                versions.removeAllItems();
                int total = list.size();
                for (int i = 0; i < total; i++) versions.addItem(new Version(list.get(i), total - i, total));
                versions.setVisible(total > 1);
                if (total > 0) versions.setSelectedIndex(0);
            } finally {
                refreshing = false;
            }
            revalidate();
        }, error -> busy.error(Async.explain(error)));
    }

    String historyShown() {
        var text = new StringBuilder();
        for (int i = 0; i < versions.getItemCount(); i++) text.append(versions.getItemAt(i)).append('\n');
        return text.toString();
    }

    private void showVersion() {
        Row row = shownRow;
        var version = (Version) versions.getSelectedItem();
        if (row == null || version == null || version.number() == version.total()) {
            if (row != null) detail.setText(detailText(row));
            return;
        }
        var old = version.received();
        detail.setText(row.name + " · frühere " + version + "\n\n"
                + (old.submission() == null ? "Nicht lesbar. " + old.note() : old.submission().source()));
        detail.setCaretPosition(0);
    }

    // ---- Auswerten ----

    /** Wertet alle auswertbaren Abgaben (nicht die mit ungültiger Signatur) parallel aus. */
    void evaluateAll() {
        Task task = currentTask();
        var snapshot = new ArrayList<Row>();
        for (Row row : rows) if (row.evaluable()) snapshot.add(row);
        if (task == null || snapshot.isEmpty() || evaluating) {
            if (task != null && snapshot.isEmpty()) busy.info("Es gibt noch nichts auszuwerten.");
            return;
        }
        long skipped = rows.size() - snapshot.size();
        evaluating = true;
        cancelRequested = false;
        evaluate.setText("Abbrechen");
        Async.RUNNING.incrementAndGet();
        var submissions = snapshot.stream().map(row -> row.submission).toList();
        long started = System.nanoTime();
        new SwingWorker<Void, Integer>() {
            @Override
            protected Void doInBackground() {
                var done = new java.util.concurrent.atomic.AtomicInteger();
                List<TestRunner.Outcome> outcomes = Evaluator.evaluate(task, submissions, false, () -> cancelRequested,
                        index -> publish(done.incrementAndGet()));
                for (int i = 0; i < snapshot.size(); i++) {
                    if (outcomes.get(i) != null) {
                        snapshot.get(i).outcome = outcomes.get(i);
                        cache.put(task, submissions.get(i), outcomes.get(i));
                    }
                }
                return null;
            }

            @Override
            protected void process(List<Integer> chunks) {
                busy.info("Ausgewertet: " + chunks.get(chunks.size() - 1) + " von " + snapshot.size()
                        + " (" + Evaluator.threads() + " parallel)");
                refreshTable();
            }

            @Override
            protected void done() {
                evaluating = false;
                evaluate.setText("Alle auswerten");
                Async.RUNNING.decrementAndGet();
                long seconds = (System.nanoTime() - started) / 1_000_000_000L;
                try {
                    get();
                    long finished = snapshot.stream().filter(row -> row.outcome != null).count();
                    String message = cancelRequested ? "Abgebrochen nach " + seconds + " s: " + finished + " von "
                            + snapshot.size() + " ausgewertet."
                            : "Alle " + snapshot.size() + " Abgaben ausgewertet (" + seconds + " s)."
                            + (skipped > 0 ? " " + skipped + " mit Warnung (Signatur/nicht lesbar) wurden übersprungen." : "");
                    busy.ok(message);
                } catch (InterruptedException | ExecutionException exception) {
                    busy.error("Auswertung abgebrochen: " + exception.getMessage());
                }
                refreshTable();
                showRow();
                updateStats();
            }
        }.execute();
    }

    private void refreshTable() {
        int selected = table.getSelectedRow();
        refreshing = true;
        try {
            tableModel.fireTableDataChanged();
            if (selected >= 0 && selected < rows.size()) table.setRowSelectionInterval(selected, selected);
        } finally {
            refreshing = false;
        }
    }

    // ---- Rückmeldung ----

    void typeFeedback(String gradeText, String commentText) {
        grade.setText(gradeText);
        comment.setText(commentText);
    }

    /** Sendet Note und Kommentar der gewählten Abgabe verschlüsselt an die Schülerin / den Schüler. */
    void sendFeedback() {
        Row row = selectedRow();
        Task task = currentTask();
        if (row == null || task == null) return;
        Feedback feedback = buildFeedback(task, row, grade.getText(), comment.getText());
        send.setEnabled(false);
        busy.info("Rückmeldung wird gesendet …");
        Async.run(() -> {
            backend.saveFeedback(feedback);
            return feedback;
        }, saved -> {
            send.setEnabled(true);
            row.feedback = saved;
            refreshTable();
            updateStats();
            busy.ok("Rückmeldung für " + row.name + " gesendet (nur " + row.name + " und Sie können sie lesen).");
        }, error -> {
            send.setEnabled(true);
            busy.error(Async.explain(error));
        });
    }

    private static Feedback buildFeedback(Task task, Row row, String gradeText, String commentText) {
        TestRunner.Outcome result = row.outcome;
        int passed = result != null ? result.passed() : row.feedback != null ? row.feedback.passed() : 0;
        int total = result != null ? result.total() : row.feedback != null ? row.feedback.total() : 0;
        int points = result != null ? Grading.points(task, result) : row.feedback != null ? row.feedback.points() : 0;
        int maxPoints = result != null ? task.maxPoints() : row.feedback != null ? row.feedback.maxPoints() : 0;
        String details = result != null ? Grading.details(task, result) : row.feedback != null ? row.feedback.details() : "";
        return new Feedback(task.id(), row.user, gradeText, commentText, passed, total,
                java.time.Instant.now().toString(), points, maxPoints, details);
    }

    /** Trägt für alle ausgewerteten Abgaben ohne Note den Notenvorschlag ein und sendet die Rückmeldungen. */
    void suggestGrades() {
        Task task = currentTask();
        if (task == null) return;
        var todo = new ArrayList<Feedback>();
        var targets = new ArrayList<Row>();
        for (Row row : rows) {
            int suggestion = row.suggestion(task);
            if (suggestion == 0 || (row.feedback != null && !row.feedback.grade().isEmpty())) continue;
            if (row.imported && !knownUser(row)) continue;
            todo.add(buildFeedback(task, row, String.valueOf(suggestion), row.feedback == null ? "" : row.feedback.comment()));
            targets.add(row);
        }
        if (todo.isEmpty()) {
            busy.info("Keine neuen Notenvorschläge: Entweder ist noch nichts ausgewertet oder alle haben schon eine Note.");
            return;
        }
        busy.run("Notenvorschläge werden gesendet …", () -> {
            for (Feedback feedback : todo) backend.saveFeedback(feedback);
            return todo.size();
        }, count -> {
            for (int i = 0; i < targets.size(); i++) targets.get(i).feedback = todo.get(i);
            refreshTable();
            showRow();
            updateStats();
            busy.ok(count + " Notenvorschläge als Rückmeldung gesendet (nur Abgaben ohne Note).");
        });
    }

    String statsText() {
        Task task = currentTask();
        if (task == null) return " ";
        double sum = 0;
        int counted = 0;
        int[] spread = new int[7];
        for (Row row : rows) {
            int[] points = row.points(task);
            if (points == null) continue;
            sum += Grading.percent(points[0], points[1]);
            counted++;
            int value = row.suggestion(task);
            if (row.feedback != null) {
                try {
                    int entered = Integer.parseInt(row.feedback.grade().strip());
                    if (entered >= 1 && entered <= 6) value = entered;
                } catch (NumberFormatException ignored) {
                    // freie Eingabe: Vorschlag zählt
                }
            }
            if (value >= 1 && value <= 6) spread[value]++;
        }
        if (counted == 0) return rows.isEmpty() ? " " : "Noch keine Auswertung – Statistik erscheint nach \"Alle auswerten\".";
        var text = new StringBuilder(String.format(java.util.Locale.GERMAN, "%d von %d ausgewertet · Ø %.0f %% · Noten ",
                counted, rows.size(), sum / counted));
        for (int g = 1; g <= 6; g++) {
            text.append(g).append(':').append("█".repeat(spread[g])).append(spread[g] == 0 ? "–" : "").append(g < 6 ? "  " : "");
        }
        return text.toString();
    }

    private void updateStats() {
        stats.setText(statsText());
    }

    private void openSelected() {
        Row row = selectedRow();
        if (row == null || row.submission == null) return;
        Submission code = row.submission;
        var version = (Version) versions.getSelectedItem();
        if (version != null && version.received().submission() != null) code = version.received().submission();
        if (!host.confirmReplace()) return;
        host.loadSource(code.source(), code.fileName());
    }

    // ---- Offline-Import (.casub, Klassen-ZIP, Ordner) ----

    /** Liest Abgabedateien (ohne Netzwerk) und zeigt sie zusätzlich zu den Online-Abgaben als "importiert". */
    int importSubmissionFiles(Path source) {
        Task task = currentTask();
        if (task == null) {
            busy.error("Bitte zuerst eine Aufgabe wählen.");
            return 0;
        }
        List<Submission> read;
        try {
            read = Packages.readSubmissions(source);
        } catch (IOException | RuntimeException exception) {
            busy.error("Import fehlgeschlagen: " + exception.getMessage());
            return 0;
        }
        var newest = new HashMap<String, Submission>();
        int other = 0;
        for (Submission submission : read) {
            if (!submission.taskId().equals(task.id())) {
                other++;
                continue;
            }
            Submission before = newest.get(submission.student().toLowerCase(java.util.Locale.ROOT));
            if (before == null || before.submittedAt().compareTo(submission.submittedAt()) < 0) {
                newest.put(submission.student().toLowerCase(java.util.Locale.ROOT), submission);
            }
        }
        var imported = new ArrayList<Row>();
        newest.values().stream().sorted(Comparator.comparing(Submission::student)).forEach(submission -> {
            String user = submission.student();
            String name = user;
            for (Accounts.Info info : classPanel.infos()) {
                if (info.user().equalsIgnoreCase(user) || info.displayName().equalsIgnoreCase(user)) {
                    user = info.user();
                    name = info.displayName();
                }
            }
            var row = new Row(user, name, OnlineBackend.Status.OK, "", "", submission, true);
            row.outcome = cache.get(task, submission);
            imported.add(row);
        });
        importedRows.put(task.id(), imported);
        rows.removeIf(row -> row.imported);
        rows.addAll(imported);
        tableModel.fireTableDataChanged();
        updateStats();
        busy.ok(imported.size() + " Abgaben importiert" + (other > 0 ? " (" + other + " gehören zu anderen Aufgaben)" : "")
                + ". Sie liegen nur auf diesem Rechner.");
        return imported.size();
    }

    Set<String> userNames() {
        var users = new LinkedHashSet<String>();
        for (Row row : rows) users.add(row.user);
        return users;
    }
}
