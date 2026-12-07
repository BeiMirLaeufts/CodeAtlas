package codeatlas.school;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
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
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

/** Ansicht der Lehrkraft: Aufgaben verwalten, Abgaben importieren und auswerten, Rückgabe exportieren. */
final class TeacherView extends JPanel {
    /** Eine Zeile der Abgabenübersicht. */
    static final class Row {
        final Submission submission;
        TestRunner.Outcome outcome;
        Feedback feedback;

        Row(Submission submission) {
            this.submission = submission;
        }

        String testsText() {
            if (outcome == null) return feedback != null && feedback.total() > 0 ? feedback.passed() + "/" + feedback.total() : "–";
            return outcome.compiled() ? outcome.passed() + "/" + outcome.total() : "Fehler";
        }
    }

    private final SchoolHost host;
    private final SchoolBackend backend;
    private final DefaultListModel<Task> taskModel = new DefaultListModel<>();
    private final JList<Task> taskList = new JList<>(taskModel);
    private final JTextArea taskInfo = Ui.area(6, false);
    private final JComboBox<Task> submissionTask = new JComboBox<>();
    private final List<Row> rows = new ArrayList<>();
    private final SubmissionTable tableModel = new SubmissionTable();
    private final JTable table = new JTable(tableModel);
    private final JTextArea detail = Ui.area(8, false);
    private final JTextField grade = Ui.field(8);
    private final JTextArea comment = Ui.area(3, true);
    private final JLabel status = Ui.label(" ", 12, false, Ui.MUTED);
    private final JButton evaluate = Ui.primary("Alle auswerten");
    private boolean loading;

    TeacherView(SchoolPanel parent, SchoolHost host, SchoolBackend backend, Profile profile) {
        super(new BorderLayout());
        this.host = host;
        this.backend = backend;
        setBackground(Ui.PANEL);
        var tabs = new JTabbedPane();
        tabs.addTab("Aufgaben", tasksTab());
        tabs.addTab("Abgaben", submissionsTab());
        add(tabs, BorderLayout.CENTER);
        add(Ui.label(" " + backend.name(), 11, false, Ui.MUTED), BorderLayout.SOUTH);
        reloadTasks(null);
    }

    // ---- Aufgaben ----

    private JPanel tasksTab() {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(8, 12, 8));
        taskList.setBackground(Ui.SURFACE);
        taskList.setForeground(Ui.TEXT);
        taskList.setSelectionBackground(Ui.EDGE);
        taskList.setSelectionForeground(Ui.TEXT);
        taskList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) showTaskInfo();
        });
        var listScroll = Ui.scroll(taskList);
        panel.add(listScroll, BorderLayout.CENTER);

        var south = Ui.column();
        var info = Ui.scroll(taskInfo);
        info.setAlignmentX(LEFT_ALIGNMENT);
        south.add(info);
        south.add(javax.swing.Box.createVerticalStrut(8));
        var buttons = new JPanel(new GridLayout(3, 2, 6, 6));
        buttons.setOpaque(false);
        var create = Ui.primary("Neue Aufgabe …");
        create.addActionListener(event -> createTask());
        var edit = Ui.button("Bearbeiten …");
        edit.addActionListener(event -> editTask());
        var export = Ui.button("Paket exportieren …");
        export.addActionListener(event -> {
            Task task = taskList.getSelectedValue();
            if (task == null) return;
            Path file = Ui.choose(this, true, "Aufgabenpaket (*.catask)", LocalFolderBackend.safe(task.title()) + ".catask",
                    false, "catask");
            if (file != null) exportTask(task, file, true);
        });
        var importPackage = Ui.button("Paket importieren …");
        importPackage.addActionListener(event -> {
            Path file = Ui.choose(this, false, "Aufgabenpaket (*.catask, *.zip)", null, false, "catask", "zip");
            if (file != null) importTask(file);
        });
        var tryOut = Ui.button("Tests mit Editor-Code prüfen");
        tryOut.addActionListener(event -> tryTests());
        var delete = Ui.button("Löschen");
        delete.addActionListener(event -> deleteTask());
        for (JButton button : List.of(create, edit, export, importPackage, tryOut, delete)) buttons.add(button);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        south.add(buttons);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private void showTaskInfo() {
        Task task = taskList.getSelectedValue();
        if (task == null) {
            taskInfo.setText("Wähle eine Aufgabe oder erstelle eine neue.");
            return;
        }
        var text = new StringBuilder();
        text.append(task.title()).append("\nDatei: ").append(task.fileName())
                .append(task.due().isEmpty() ? "" : " · Frist: " + task.due()).append("\n\n");
        int number = 1;
        for (TestSpec test : task.tests()) {
            text.append(number++).append(". ").append(test.name()).append(" (").append(test.kind()).append(")\n");
        }
        if (task.tests().isEmpty()) text.append("Noch keine automatischen Tests.");
        taskInfo.setText(text.toString());
        taskInfo.setCaretPosition(0);
    }

    void reloadTasks(String selectId) {
        loading = true;
        try {
            taskModel.clear();
            submissionTask.removeAllItems();
            Task toSelect = null;
            for (Task task : backend.tasks()) {
                taskModel.addElement(task);
                submissionTask.addItem(task);
                if (task.id().equals(selectId)) toSelect = task;
            }
            if (toSelect != null) {
                taskList.setSelectedValue(toSelect, true);
                submissionTask.setSelectedItem(toSelect);
            } else if (!taskModel.isEmpty()) {
                taskList.setSelectedIndex(0);
            }
        } catch (IOException exception) {
            Ui.error(this, "Aufgaben nicht lesbar", exception.getMessage());
        } finally {
            loading = false;
        }
        showTaskInfo();
        reloadRows();
    }

    private void createTask() {
        Task task = TaskEditor.edit(this, null, host::source);
        if (task != null) saveTask(task);
    }

    private void editTask() {
        Task existing = taskList.getSelectedValue();
        if (existing == null) return;
        Task task = TaskEditor.edit(this, existing, host::source);
        if (task != null) saveTask(task);
    }

    void saveTask(Task task) {
        try {
            backend.saveTask(task);
            reloadTasks(task.id());
        } catch (IOException exception) {
            Ui.error(this, "Speichern fehlgeschlagen", exception.getMessage());
        }
    }

    private void deleteTask() {
        Task task = taskList.getSelectedValue();
        if (task == null) return;
        if (JOptionPane.showConfirmDialog(this, "Aufgabe \"" + task.title() + "\" löschen?\n"
                        + "Importierte Abgaben bleiben im Ordner erhalten.", "Aufgabe löschen",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            backend.deleteTask(task.id());
            reloadTasks(null);
        } catch (IOException exception) {
            Ui.error(this, "Löschen fehlgeschlagen", exception.getMessage());
        }
    }

    boolean exportTask(Task task, Path file, boolean report) {
        try {
            Packages.writeTask(task, file);
            if (report) Ui.info(this, "Aufgabenpaket gespeichert", "Gespeichert: " + file
                    + "\nDiese Datei können die Schüler über \"Aufgabe importieren\" öffnen.");
            return true;
        } catch (IOException exception) {
            Ui.error(this, "Export fehlgeschlagen", exception.getMessage());
            return false;
        }
    }

    Task importTask(Path file) {
        try {
            Task task = Packages.readTask(file);
            backend.saveTask(task);
            reloadTasks(task.id());
            return task;
        } catch (IOException exception) {
            Ui.error(this, "Import fehlgeschlagen", exception.getMessage());
            return null;
        }
    }

    /** Probelauf der Tests mit dem Code im Editor, z. B. mit der Musterlösung. */
    private void tryTests() {
        Task task = taskList.getSelectedValue();
        if (task == null) return;
        String source = host.source();
        taskInfo.setText("Tests laufen …");
        new SwingWorker<TestRunner.Outcome, Void>() {
            @Override
            protected TestRunner.Outcome doInBackground() {
                return TestRunner.run(task, source);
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

    // ---- Abgaben ----

    private JPanel submissionsTab() {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(8, 12, 8));
        Ui.style(submissionTask);
        submissionTask.addActionListener(event -> {
            if (!loading) reloadRows();
        });
        var top = Ui.column();
        submissionTask.setAlignmentX(LEFT_ALIGNMENT);
        top.add(submissionTask);
        top.add(javax.swing.Box.createVerticalStrut(6));
        var bar = new JPanel(new GridLayout(1, 2, 6, 0));
        bar.setOpaque(false);
        var importButton = Ui.button("Abgaben importieren …");
        importButton.addActionListener(event -> {
            Path source = Ui.choose(this, false, "Abgaben (*.casub, *.zip oder Ordner)", null, true, "casub", "zip");
            if (source != null) importSubmissions(source, true);
        });
        evaluate.addActionListener(event -> evaluateAll());
        bar.add(importButton);
        bar.add(evaluate);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        top.add(bar);
        panel.add(top, BorderLayout.NORTH);

        table.setBackground(Ui.SURFACE);
        table.setForeground(Ui.TEXT);
        table.setGridColor(Ui.EDGE);
        table.setSelectionBackground(Ui.EDGE);
        table.setSelectionForeground(Ui.TEXT);
        table.setRowHeight(24);
        table.getTableHeader().setBackground(Ui.PANEL);
        table.getTableHeader().setForeground(Ui.MUTED);
        table.setFillsViewportHeight(true);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) showRow();
        });
        var tableScroll = Ui.scroll(table);
        tableScroll.getViewport().setBackground(Ui.SURFACE);
        tableScroll.setPreferredSize(new java.awt.Dimension(300, 140));

        var center = Ui.column();
        tableScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(tableScroll);
        center.add(javax.swing.Box.createVerticalStrut(6));
        var detailScroll = Ui.scroll(detail);
        detailScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(detailScroll);
        panel.add(center, BorderLayout.CENTER);

        var south = Ui.column();
        var gradeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        gradeRow.setOpaque(false);
        gradeRow.add(Ui.label("Note / Punkte", 12, false, Ui.MUTED));
        gradeRow.add(grade);
        gradeRow.setAlignmentX(LEFT_ALIGNMENT);
        south.add(gradeRow);
        south.add(javax.swing.Box.createVerticalStrut(4));
        var commentLabel = Ui.label("Kommentar", 12, false, Ui.MUTED);
        commentLabel.setAlignmentX(LEFT_ALIGNMENT);
        south.add(commentLabel);
        var commentScroll = Ui.scroll(comment);
        commentScroll.setAlignmentX(LEFT_ALIGNMENT);
        south.add(commentScroll);
        south.add(javax.swing.Box.createVerticalStrut(6));
        var buttons = new JPanel(new GridLayout(2, 2, 6, 6));
        buttons.setOpaque(false);
        var save = Ui.primary("Rückmeldung speichern");
        save.addActionListener(event -> saveSelectedFeedback());
        var open = Ui.button("Code im Editor ansehen");
        open.addActionListener(event -> openSelected());
        var export = Ui.button("Rückgabe exportieren …");
        export.addActionListener(event -> {
            Task task = (Task) submissionTask.getSelectedItem();
            if (task == null) return;
            Path file = Ui.choose(this, true, "Rückgabe (*.caback)", LocalFolderBackend.safe(task.title()) + "_rueckgabe.caback",
                    false, "caback");
            if (file != null) exportReturn(file, true);
        });
        buttons.add(save);
        buttons.add(open);
        buttons.add(export);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        south.add(buttons);
        status.setAlignmentX(LEFT_ALIGNMENT);
        south.add(javax.swing.Box.createVerticalStrut(4));
        south.add(status);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private Task currentTask() {
        return (Task) submissionTask.getSelectedItem();
    }

    /** Lädt Abgaben und Rückmeldungen der gewählten Aufgabe neu, vorhandene Auswertungen bleiben erhalten. */
    void reloadRows() {
        var old = new java.util.HashMap<String, Row>();
        for (Row row : rows) old.put(row.submission.student(), row);
        rows.clear();
        Task task = currentTask();
        try {
            if (task != null) {
                for (Submission submission : backend.submissions(task.id())) {
                    var row = new Row(submission);
                    Row before = old.get(submission.student());
                    if (before != null && before.submission.equals(submission)) row.outcome = before.outcome;
                    row.feedback = backend.feedback(task.id(), submission.student()).orElse(null);
                    rows.add(row);
                }
            }
        } catch (IOException exception) {
            Ui.error(this, "Abgaben nicht lesbar", exception.getMessage());
        }
        tableModel.fireTableDataChanged();
        showRow();
    }

    List<Row> rows() {
        return rows;
    }

    /** Importiert .casub, Klassen-ZIP oder Ordner; ordnet nur Abgaben zur gewählten Aufgabe ein. */
    int importSubmissions(Path source, boolean report) {
        Task task = currentTask();
        if (task == null) {
            if (report) Ui.error(this, "Keine Aufgabe", "Bitte zuerst eine Aufgabe erstellen und auswählen.");
            return 0;
        }
        try {
            int imported = 0;
            int other = 0;
            for (Submission submission : Packages.readSubmissions(source)) {
                if (!submission.taskId().equals(task.id())) {
                    other++;
                    continue;
                }
                backend.saveSubmission(submission);
                imported++;
            }
            reloadRows();
            status.setText(imported + " Abgaben importiert" + (other > 0 ? ", " + other + " gehören zu anderen Aufgaben" : ""));
            return imported;
        } catch (IOException exception) {
            Ui.error(this, "Import fehlgeschlagen", exception.getMessage());
            return 0;
        }
    }

    private void evaluateAll() {
        Task task = currentTask();
        if (task == null || rows.isEmpty()) return;
        evaluate.setEnabled(false);
        var snapshot = new ArrayList<>(rows);
        new SwingWorker<Void, Integer>() {
            @Override
            protected Void doInBackground() {
                int done = 0;
                for (Row row : snapshot) {
                    row.outcome = TestRunner.run(task, row.submission.fileName(), row.submission.source());
                    publish(++done);
                }
                return null;
            }

            @Override
            protected void process(List<Integer> chunks) {
                status.setText("Ausgewertet: " + chunks.get(chunks.size() - 1) + " von " + snapshot.size());
                tableModel.fireTableDataChanged();
            }

            @Override
            protected void done() {
                evaluate.setEnabled(true);
                try {
                    get();
                    status.setText("Alle " + snapshot.size() + " Abgaben ausgewertet.");
                } catch (InterruptedException | ExecutionException exception) {
                    status.setText("Auswertung abgebrochen: " + exception.getMessage());
                }
                tableModel.fireTableDataChanged();
                showRow();
            }
        }.execute();
    }

    /** Synchrone Auswertung für Abnahmetests. */
    void evaluateAllNow() {
        Task task = currentTask();
        for (Row row : rows) row.outcome = TestRunner.run(task, row.submission.fileName(), row.submission.source());
        tableModel.fireTableDataChanged();
        showRow();
    }

    private Row selectedRow() {
        int index = table.getSelectedRow();
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    void select(String student) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).submission.student().equals(student)) table.setRowSelectionInterval(i, i);
        }
    }

    private void showRow() {
        Row row = selectedRow();
        if (row == null) {
            detail.setText("Wähle eine Abgabe in der Liste.");
            grade.setText("");
            comment.setText("");
            return;
        }
        detail.setText(row.outcome == null ? "Noch nicht ausgewertet. Mit \"Alle auswerten\" werden die Tests ausgeführt."
                : row.outcome.summary() + "\n\n" + Ui.describe(row.outcome));
        detail.setCaretPosition(0);
        grade.setText(row.feedback == null ? "" : row.feedback.grade());
        comment.setText(row.feedback == null ? "" : row.feedback.comment());
    }

    private void saveSelectedFeedback() {
        Row row = selectedRow();
        if (row == null) return;
        saveFeedback(row, grade.getText(), comment.getText());
    }

    void saveFeedback(Row row, String gradeText, String commentText) {
        Task task = currentTask();
        int passed = row.outcome != null ? row.outcome.passed() : row.feedback != null ? row.feedback.passed() : 0;
        int total = row.outcome != null ? row.outcome.total() : row.feedback != null ? row.feedback.total() : 0;
        var feedback = new Feedback(task.id(), row.submission.student(), gradeText, commentText, passed, total,
                Instant.now().toString());
        try {
            backend.saveFeedback(feedback);
            row.feedback = feedback;
            tableModel.fireTableDataChanged();
            status.setText("Rückmeldung für " + row.submission.student() + " gespeichert.");
        } catch (IOException exception) {
            Ui.error(this, "Speichern fehlgeschlagen", exception.getMessage());
        }
    }

    private void openSelected() {
        Row row = selectedRow();
        if (row == null || !host.confirmReplace()) return;
        host.loadSource(row.submission.source(), row.submission.fileName());
    }

    /** Schreibt alle gespeicherten Rückmeldungen der gewählten Aufgabe in eine .caback-Datei. */
    boolean exportReturn(Path file, boolean report) {
        Task task = currentTask();
        if (task == null) return false;
        try {
            List<Feedback> all = backend.feedbacks(task.id());
            if (all.isEmpty()) {
                Ui.error(this, "Keine Rückmeldungen", "Es wurde noch keine Rückmeldung gespeichert.");
                return false;
            }
            Packages.writeFeedback(all, task, file);
            status.setText(all.size() + " Rückmeldungen exportiert.");
            if (report) Ui.info(this, "Rückgabe gespeichert", "Gespeichert: " + file
                    + "\nSchüler öffnen die Datei über \"Rückmeldung importieren\".");
            return true;
        } catch (IOException exception) {
            Ui.error(this, "Export fehlgeschlagen", exception.getMessage());
            return false;
        }
    }

    String detailText() {
        return detail.getText();
    }

    private final class SubmissionTable extends AbstractTableModel {
        private final String[] names = {"Schüler", "Tests", "Note"};

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Row entry = rows.get(row);
            return switch (column) {
                case 0 -> entry.submission.student();
                case 1 -> entry.testsText();
                default -> entry.feedback == null ? "" : entry.feedback.grade();
            };
        }
    }
}
