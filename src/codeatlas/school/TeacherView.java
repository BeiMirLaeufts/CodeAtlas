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
        /** Vom Auswertungs-Thread geschrieben, im Bedienthread gelesen: daher volatile. */
        volatile TestRunner.Outcome outcome;
        Feedback feedback;

        Row(Submission submission) {
            this.submission = submission;
        }

        String testsText() {
            TestRunner.Outcome result = outcome;
            if (result == null) return feedback != null && feedback.total() > 0 ? feedback.passed() + "/" + feedback.total() : "–";
            return result.compiled() ? result.passed() + "/" + result.total() : "Fehler";
        }

        /** Punkte und Maximum, falls bekannt (aus der Auswertung oder der gespeicherten Rückmeldung). */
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

        /** Notenvorschlag aus den Prozenten, 0 = noch keine Auswertung. */
        int suggestion(Task task) {
            int[] values = points(task);
            return values == null ? 0 : Grading.suggest(task, Grading.percent(values[0], values[1]));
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
    private final JLabel stats = Ui.label(" ", 12, false, Ui.MUTED);
    private final JLabel suggestionLabel = Ui.label(" ", 12, false, Ui.MUTED);
    private final javax.swing.JCheckBox skipAfterTimeout = new javax.swing.JCheckBox(
            "Nach dem ersten Zeitlimit die übrigen Tests dieser Abgabe überspringen");
    private final EvalCache cache;
    private volatile boolean cancelRequested;
    private boolean running;
    private boolean loading;
    private Row shownRow;
    private Task shownTask;

    TeacherView(SchoolPanel parent, SchoolHost host, SchoolBackend backend, Profile profile) {
        super(new BorderLayout());
        this.host = host;
        this.backend = backend;
        this.cache = parent.cache();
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
            text.append(number++).append(". ").append(test.name()).append(" (").append(test.kind()).append(")")
                    .append(test.weight() > 1 ? ", Gewicht " + test.weight() : "")
                    .append(test.hidden() ? ", versteckt" : "").append("\n");
        }
        if (!task.tests().isEmpty()) {
            text.append("\nPunkte: ").append(task.maxPoints()).append(" · Notenschema ")
                    .append(task.gradeScheme().isEmpty() ? Task.DEFAULT_SCHEME + " (Standard)" : task.gradeScheme());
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
                    + "\nDiese Datei können die Schüler über \"Aufgabe importieren\" öffnen."
                    + (task.hasHiddenTests() ? "\nVersteckte Tests sind im Paket nicht enthalten (weder Eingabe noch erwarteter Wert)." : "")
                    + "\nHinweis: Ein Aufgabenpaket ist eine ZIP-Datei; sichtbare Tests und ihre erwarteten Werte sind darin lesbar."
                    + (task.hideExpected() ? "" : " Wer das nicht möchte, versteckt Tests oder lässt die erwarteten Werte weg."));
            return true;
        } catch (IOException exception) {
            Ui.error(this, "Export fehlgeschlagen", exception.getMessage());
            return false;
        }
    }

    Task importTask(Path file) {
        try {
            Task task = Packages.readTask(file);
            var existing = backend.task(task.id());
            if (existing.isPresent() && existing.get().forStudents().equals(task) && !existing.get().equals(task)) {
                Ui.info(this, "Schülerpaket erkannt", "Dieses Paket ist die Schülerfassung einer Aufgabe, die du schon "
                        + "hast. Deine vollständige Aufgabe (mit versteckten Tests) bleibt unverändert.");
                reloadTasks(task.id());
                return existing.get();
            }
            backend.saveTask(task);
            reloadTasks(task.id());
            return task;
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Import fehlgeschlagen", String.valueOf(exception.getMessage()));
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
        skipAfterTimeout.setOpaque(false);
        skipAfterTimeout.setForeground(Ui.MUTED);
        skipAfterTimeout.setFont(skipAfterTimeout.getFont().deriveFont(11f));
        var importButton = Ui.button("Abgaben importieren …");
        importButton.addActionListener(event -> {
            Path source = Ui.choose(this, false, "Abgaben (*.casub, *.zip oder Ordner)", null, true, "casub", "zip");
            if (source != null) importSubmissions(source, true);
        });
        evaluate.addActionListener(event -> {
            if (running) cancelRequested = true;
            else evaluateAll();
        });
        bar.add(importButton);
        bar.add(evaluate);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        top.add(bar);
        skipAfterTimeout.setAlignmentX(LEFT_ALIGNMENT);
        top.add(skipAfterTimeout);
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
            if (!event.getValueIsAdjusting() && !refreshing) showRow();
        });
        var tableScroll = Ui.scroll(table);
        tableScroll.getViewport().setBackground(Ui.SURFACE);
        tableScroll.setPreferredSize(new java.awt.Dimension(300, 140));

        var center = Ui.column();
        tableScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(tableScroll);
        stats.setAlignmentX(LEFT_ALIGNMENT);
        center.add(stats);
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
        gradeRow.add(suggestionLabel);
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
        var suggest = Ui.button("Noten vorschlagen");
        suggest.addActionListener(event -> suggestGrades());
        buttons.add(suggest);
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
        flush();
        var old = new java.util.HashMap<String, Row>();
        for (Row row : rows) old.put(row.submission.student(), row);
        rows.clear();
        shownRow = null;
        Task task = currentTask();
        try {
            if (task != null) {
                for (Submission submission : backend.submissions(task.id())) {
                    var row = new Row(submission);
                    Row before = old.get(submission.student());
                    if (before != null && before.submission.equals(submission)) row.outcome = before.outcome;
                    if (row.outcome == null) row.outcome = cache.get(task, submission);
                    row.feedback = backend.feedback(task.id(), submission.student()).orElse(null);
                    rows.add(row);
                }
            }
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Abgaben nicht lesbar", String.valueOf(exception.getMessage()));
        }
        tableModel.fireTableDataChanged();
        showRow();
        updateStats();
    }

    List<Row> rows() {
        return rows;
    }

    /** Wie die Lehrkraft mit doppelten Abgaben derselben Person umgeht. */
    enum DuplicatePolicy { NEWER, OLDER, BOTH }

    /** Ergebnis eines Imports: gelesene Dateien, Duplikate, gespeicherte Abgaben, Abgaben anderer Aufgaben. */
    record ImportSummary(int files, int duplicates, int imported, int otherTasks) {
        String text() {
            return files + " Dateien, " + duplicates + (duplicates == 1 ? " Duplikat, " : " Duplikate, ") + imported
                    + (imported == 1 ? " Abgabe" : " Abgaben") + " importiert"
                    + (otherTasks > 0 ? " (" + otherTasks + " gehören zu anderen Aufgaben)" : "");
        }
    }

    private ImportSummary lastImport = new ImportSummary(0, 0, 0, 0);

    ImportSummary lastImport() {
        return lastImport;
    }

    /** Importiert .casub, Klassen-ZIP oder Ordner; ordnet nur Abgaben zur gewählten Aufgabe ein. */
    int importSubmissions(Path source, boolean report) {
        return importSubmissions(source, report, null);
    }

    /** Wie {@link #importSubmissions(Path, boolean)}; {@code policy} null = bei Duplikaten nachfragen (ohne Fenster: neuere). */
    int importSubmissions(Path source, boolean report, DuplicatePolicy policy) {
        Task task = currentTask();
        if (task == null) {
            if (report) Ui.error(this, "Keine Aufgabe", "Bitte zuerst eine Aufgabe erstellen und auswählen.");
            return 0;
        }
        try {
            List<Submission> all = Packages.readSubmissions(source);
            var mine = new ArrayList<Submission>();
            for (Submission submission : all) if (submission.taskId().equals(task.id())) mine.add(submission);
            int other = all.size() - mine.size();
            // Gruppieren nach Name (ohne Beachtung von Groß-/Kleinschreibung), Reihenfolge erhalten
            var groups = new java.util.LinkedHashMap<String, List<Submission>>();
            for (Submission submission : mine) {
                groups.computeIfAbsent(submission.student().strip().toLowerCase(java.util.Locale.ROOT),
                        key -> new ArrayList<>()).add(submission);
            }
            int duplicates = 0;
            for (List<Submission> group : groups.values()) duplicates += group.size() - 1;
            if (duplicates > 0 && policy == null) policy = askDuplicates(groups, report);
            if (duplicates > 0 && policy == null) return 0; // abgebrochen
            int imported = 0;
            for (List<Submission> group : groups.values()) {
                var ordered = new ArrayList<>(group);
                ordered.sort(java.util.Comparator.comparing((Submission item) -> instant(item.submittedAt())));
                if (policy == DuplicatePolicy.BOTH) {
                    for (int i = 0; i < ordered.size(); i++) {
                        Submission item = ordered.get(i);
                        if (i > 0) item = new Submission(item.taskId(), item.student() + " (" + (i + 1) + ")",
                                item.fileName(), item.source(), item.submittedAt());
                        backend.saveSubmission(item);
                        imported++;
                    }
                } else {
                    backend.saveSubmission(policy == DuplicatePolicy.OLDER ? ordered.get(0) : ordered.get(ordered.size() - 1));
                    imported++;
                }
            }
            lastImport = new ImportSummary(all.size(), duplicates, imported, other);
            reloadRows();
            status.setText(lastImport.text());
            return imported;
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Import fehlgeschlagen", String.valueOf(exception.getMessage()));
            return 0;
        }
    }

    private static Instant instant(String text) {
        try {
            return Instant.parse(text);
        } catch (RuntimeException exception) {
            return Instant.EPOCH;
        }
    }

    private DuplicatePolicy askDuplicates(java.util.Map<String, List<Submission>> groups, boolean report) {
        if (!report || java.awt.GraphicsEnvironment.isHeadless()) return DuplicatePolicy.NEWER;
        var message = new StringBuilder("Diese Personen haben mehrfach abgegeben:\n\n");
        for (List<Submission> group : groups.values()) {
            if (group.size() < 2) continue;
            message.append(group.get(0).student()).append(":");
            for (Submission item : group) message.append("  ").append(item.submittedAt().isEmpty() ? "ohne Zeitstempel" : item.submittedAt());
            message.append('\n');
        }
        message.append("\nWelche Abgabe soll gelten?");
        String[] options = {"Neuere behalten", "Ältere behalten", "Beide behalten (Name (2))", "Abbrechen"};
        int choice = JOptionPane.showOptionDialog(this, message.toString(), "Doppelte Abgaben",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        return switch (choice) {
            case 0 -> DuplicatePolicy.NEWER;
            case 1 -> DuplicatePolicy.OLDER;
            case 2 -> DuplicatePolicy.BOTH;
            default -> null;
        };
    }

    private void evaluateAll() {
        Task task = currentTask();
        if (task == null || rows.isEmpty() || running) return;
        flush();
        running = true;
        cancelRequested = false;
        evaluate.setText("Abbrechen");
        var snapshot = new ArrayList<>(rows);
        var submissions = snapshot.stream().map(row -> row.submission).toList();
        boolean skip = skipAfterTimeout.isSelected();
        long started = System.nanoTime();
        new SwingWorker<Void, Integer>() {
            @Override
            protected Void doInBackground() {
                var done = new java.util.concurrent.atomic.AtomicInteger();
                List<TestRunner.Outcome> outcomes = Evaluator.evaluate(task, submissions, skip, () -> cancelRequested,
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
                status.setText("Ausgewertet: " + chunks.get(chunks.size() - 1) + " von " + snapshot.size()
                        + " (" + Evaluator.threads() + " parallel)");
                refreshTable();
            }

            @Override
            protected void done() {
                running = false;
                evaluate.setText("Alle auswerten");
                long seconds = (System.nanoTime() - started) / 1_000_000_000L;
                try {
                    get();
                    long finished = snapshot.stream().filter(row -> row.outcome != null).count();
                    status.setText(cancelRequested ? "Abgebrochen nach " + seconds + " s: " + finished + " von "
                            + snapshot.size() + " ausgewertet."
                            : "Alle " + snapshot.size() + " Abgaben ausgewertet (" + seconds + " s).");
                } catch (InterruptedException | ExecutionException exception) {
                    status.setText("Auswertung abgebrochen: " + exception.getMessage());
                }
                refreshTable();
                showRow();
                updateStats();
            }
        }.execute();
    }

    /** Synchrone Auswertung für Abnahmetests. */
    void evaluateAllNow() {
        Task task = currentTask();
        var submissions = rows.stream().map(row -> row.submission).toList();
        List<TestRunner.Outcome> outcomes = Evaluator.evaluate(task, submissions, skipAfterTimeout.isSelected(),
                () -> false, index -> { });
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).outcome = outcomes.get(i);
            cache.put(task, submissions.get(i), outcomes.get(i));
        }
        refreshTable();
        showRow();
        updateStats();
    }

    private boolean refreshing;

    /** Aktualisiert die Tabelle, ohne dass die Auswahl verloren geht (und ohne die Detailansicht neu zu laden). */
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
        flush();
        Row row = selectedRow();
        shownRow = row;
        shownTask = currentTask();
        if (row == null) {
            detail.setText("Wähle eine Abgabe in der Liste.");
            grade.setText("");
            comment.setText("");
            suggestionLabel.setText(" ");
            return;
        }
        detail.setText(row.outcome == null ? "Noch nicht ausgewertet. Mit \"Alle auswerten\" werden die Tests ausgeführt."
                : row.outcome.summary() + "\n\n" + Ui.describe(row.outcome));
        detail.setCaretPosition(0);
        grade.setText(row.feedback == null ? "" : row.feedback.grade());
        comment.setText(row.feedback == null ? "" : row.feedback.comment());
        int suggestion = shownTask == null ? 0 : row.suggestion(shownTask);
        suggestionLabel.setText(suggestion == 0 ? " " : "Vorschlag: Note " + suggestion + " · Punkte "
                + row.pointsText(shownTask));
    }

    /**
     * Speichert Note und Kommentar der angezeigten Zeile, falls sie geändert wurden (automatisch beim Zeilenwechsel,
     * beim Neuladen und beim Rollenwechsel), damit nichts verloren geht.
     */
    void flush() {
        if (shownRow == null || shownTask == null) return;
        String savedGrade = shownRow.feedback == null ? "" : shownRow.feedback.grade();
        String savedComment = shownRow.feedback == null ? "" : shownRow.feedback.comment();
        if (grade.getText().strip().equals(savedGrade) && comment.getText().equals(savedComment)) return;
        Row row = shownRow;
        saveFeedback(shownTask, row, grade.getText(), comment.getText());
        status.setText("Rückmeldung für " + row.submission.student() + " automatisch gespeichert.");
    }

    private void saveSelectedFeedback() {
        Row row = selectedRow();
        if (row == null) return;
        saveFeedback(row, grade.getText(), comment.getText());
    }

    void saveFeedback(Row row, String gradeText, String commentText) {
        saveFeedback(currentTask(), row, gradeText, commentText);
    }

    private void saveFeedback(Task task, Row row, String gradeText, String commentText) {
        TestRunner.Outcome result = row.outcome;
        int passed = result != null ? result.passed() : row.feedback != null ? row.feedback.passed() : 0;
        int total = result != null ? result.total() : row.feedback != null ? row.feedback.total() : 0;
        int points = result != null ? Grading.points(task, result) : row.feedback != null ? row.feedback.points() : 0;
        int maxPoints = result != null ? task.maxPoints() : row.feedback != null ? row.feedback.maxPoints() : 0;
        String details = result != null ? Grading.details(task, result) : row.feedback != null ? row.feedback.details() : "";
        var feedback = new Feedback(task.id(), row.submission.student(), gradeText, commentText, passed, total,
                Instant.now().toString(), points, maxPoints, details);
        try {
            backend.saveFeedback(feedback);
            row.feedback = feedback;
            refreshTable();
            status.setText("Rückmeldung für " + row.submission.student() + " gespeichert.");
            updateStats();
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Speichern fehlgeschlagen", String.valueOf(exception.getMessage()));
        }
    }

    /** Trägt für alle ausgewerteten Abgaben ohne Note den Notenvorschlag ein; gibt die Zahl der Änderungen zurück. */
    int suggestGrades() {
        Task task = currentTask();
        if (task == null) return 0;
        flush();
        int changed = 0;
        for (Row row : rows) {
            int suggestion = row.suggestion(task);
            if (suggestion == 0 || (row.feedback != null && !row.feedback.grade().isEmpty())) continue;
            saveFeedback(task, row, String.valueOf(suggestion), row.feedback == null ? "" : row.feedback.comment());
            changed++;
        }
        status.setText(changed + " Notenvorschläge eingetragen (nur Abgaben ohne Note).");
        shownRow = null;
        showRow();
        return changed;
    }

    /** Klassenstatistik als Textzeile: Durchschnitt und Notenspiegel mit Mini-Balken. */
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
        double total = 0;
        int count = 0;
        for (int grade = 1; grade <= 6; grade++) {
            text.append(grade).append(':').append("█".repeat(spread[grade])).append(spread[grade] == 0 ? "–" : "")
                    .append(grade < 6 ? "  " : "");
            total += grade * spread[grade];
            count += spread[grade];
        }
        if (count > 0) text.append(String.format(java.util.Locale.GERMAN, " · Ø Note %.1f", total / count));
        return text.toString();
    }

    private void updateStats() {
        String text = statsText();
        stats.setText(text.isBlank() ? " " : "<html>" + text.replace("&", "&amp;").replace("<", "&lt;") + "</html>");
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

    /** Für Abnahmetests: Note und Kommentar so setzen, als wären sie getippt (ungespeichert). */
    void typeFeedback(String gradeText, String commentText) {
        grade.setText(gradeText);
        comment.setText(commentText);
    }

    String detailText() {
        return detail.getText();
    }

    private final class SubmissionTable extends AbstractTableModel {
        private final String[] names = {"Schüler", "Tests", "Punkte", "Note"};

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
                case 2 -> currentTask() == null ? "–" : entry.pointsText(currentTask());
                default -> entry.feedback == null ? "" : entry.feedback.grade();
            };
        }
    }
}
