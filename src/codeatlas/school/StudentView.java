package codeatlas.school;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutionException;

/** Ansicht der Schülerin / des Schülers: Aufgabe lesen, bearbeiten, testen, abgeben. */
final class StudentView extends JPanel {
    private final SchoolHost host;
    private final SchoolBackend backend;
    private final Profile profile;
    private final JComboBox<Task> tasks = new JComboBox<>();
    private final JLabel due = Ui.label(" ", 12, false, Ui.MUTED);
    private final JTextArea description = Ui.area(7, false);
    private final JTextArea hints = Ui.area(4, false);
    private final JTextArea results = Ui.area(10, false);
    private final JLabel summary = Ui.label("Noch nicht getestet", 14, true, Ui.MUTED);
    private final JTextArea feedback = Ui.area(6, false);
    private final JButton showHints = Ui.button("Hinweise anzeigen");
    private final JButton runTests = Ui.primary("Tests ausführen");
    private boolean loading;

    StudentView(SchoolPanel parent, SchoolHost host, SchoolBackend backend, Profile profile) {
        super(new BorderLayout(0, 8));
        this.host = host;
        this.backend = backend;
        this.profile = profile;
        setBackground(Ui.PANEL);
        setBorder(Ui.padding(4, 14, 12));
        Ui.style(tasks);
        add(top(), BorderLayout.NORTH);
        add(center(), BorderLayout.CENTER);
        add(bottom(), BorderLayout.SOUTH);
        tasks.addActionListener(event -> {
            if (!loading) showTask();
        });
        reload(null);
    }

    private JPanel top() {
        var box = Ui.column();
        var importTask = Ui.button("Aufgabe importieren …");
        importTask.addActionListener(event -> {
            Path file = Ui.choose(this, false, "Aufgabenpaket (*.catask, *.zip)", null, false, "catask", "zip");
            if (file != null) importTask(file, true);
        });
        var row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(tasks, BorderLayout.CENTER);
        row.add(importTask, BorderLayout.EAST);
        row.setAlignmentX(LEFT_ALIGNMENT);
        due.setAlignmentX(LEFT_ALIGNMENT);
        box.add(row);
        box.add(javax.swing.Box.createVerticalStrut(4));
        box.add(due);
        return box;
    }

    private JPanel center() {
        var box = Ui.column();
        var heading = Ui.label("Aufgabe", 13, true, Ui.TEXT);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        box.add(heading);
        var text = Ui.scroll(description);
        text.setAlignmentX(LEFT_ALIGNMENT);
        box.add(text);
        hints.setVisible(false);
        var hintScroll = Ui.scroll(hints);
        hintScroll.setVisible(false);
        hintScroll.setAlignmentX(LEFT_ALIGNMENT);
        showHints.setAlignmentX(LEFT_ALIGNMENT);
        showHints.addActionListener(event -> {
            boolean show = !hintScroll.isVisible();
            hintScroll.setVisible(show);
            hints.setVisible(show);
            showHints.setText(show ? "Hinweise verbergen" : "Hinweise anzeigen");
            box.revalidate();
        });
        box.add(javax.swing.Box.createVerticalStrut(6));
        box.add(showHints);
        box.add(hintScroll);
        box.add(javax.swing.Box.createVerticalStrut(8));
        summary.setAlignmentX(LEFT_ALIGNMENT);
        box.add(summary);
        var out = Ui.scroll(results);
        out.setAlignmentX(LEFT_ALIGNMENT);
        box.add(out);
        return box;
    }

    private JPanel bottom() {
        var box = Ui.column();
        var rows = new JPanel(new GridLayout(2, 2, 6, 6));
        rows.setOpaque(false);
        var starter = Ui.button("Startcode laden");
        starter.addActionListener(event -> loadStarter());
        runTests.addActionListener(event -> runTests());
        var export = Ui.button("Abgabe exportieren …");
        export.addActionListener(event -> {
            Task task = selected();
            if (task == null) return;
            Path file = Ui.choose(this, true, "Abgabe (*.casub)",
                    LocalFolderBackend.safe(task.title()) + "_" + LocalFolderBackend.safe(profile.name()) + ".casub",
                    false, "casub");
            if (file != null) exportSubmission(file);
        });
        var returned = Ui.button("Rückmeldung importieren …");
        returned.addActionListener(event -> {
            Path file = Ui.choose(this, false, "Rückgabe (*.caback, *.zip)", null, false, "caback", "zip");
            if (file != null) importFeedback(file);
        });
        rows.add(starter);
        rows.add(runTests);
        rows.add(export);
        rows.add(returned);
        rows.setAlignmentX(LEFT_ALIGNMENT);
        box.add(rows);
        box.add(javax.swing.Box.createVerticalStrut(8));
        var heading = Ui.label("Rückmeldung der Lehrkraft", 12, true, Ui.MUTED);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        box.add(heading);
        feedback.setText("Noch keine Rückmeldung.");
        var scroll = Ui.scroll(feedback);
        scroll.setAlignmentX(LEFT_ALIGNMENT);
        box.add(scroll);
        return box;
    }

    // ---- Aktionen (auch für Tests aufrufbar) ----

    Task selected() {
        return (Task) tasks.getSelectedItem();
    }

    void reload(String selectId) {
        loading = true;
        try {
            tasks.removeAllItems();
            Task toSelect = null;
            for (Task task : backend.tasks()) {
                tasks.addItem(task);
                if (task.id().equals(selectId)) toSelect = task;
            }
            if (toSelect != null) tasks.setSelectedItem(toSelect);
        } catch (IOException exception) {
            Ui.error(this, "Aufgaben nicht lesbar", exception.getMessage());
        } finally {
            loading = false;
        }
        showTask();
    }

    private void showTask() {
        Task task = selected();
        results.setText("");
        summary.setText("Noch nicht getestet");
        summary.setForeground(Ui.MUTED);
        if (task == null) {
            due.setText("Noch keine Aufgabe – importiere ein .catask-Paket.");
            description.setText("");
            hints.setText("");
            showHints.setEnabled(false);
            runTests.setEnabled(false);
            return;
        }
        runTests.setEnabled(true);
        showHints.setEnabled(!task.hints().isBlank());
        description.setText(task.description());
        description.setCaretPosition(0);
        hints.setText(task.hints());
        long hidden = task.tests().stream().filter(TestSpec::hidden).count();
        due.setText(dueText(task) + " · Datei: " + task.fileName() + " · " + (task.tests().size() - hidden) + " Tests"
                + (hidden > 0 ? " + " + hidden + " versteckt" : "") + " · " + task.maxPoints() + " Punkte");
        due.setForeground(isLate(task) ? Ui.RED : Ui.MUTED);
        try {
            var saved = backend.feedback(task.id(), profile.name());
            feedback.setText(saved.map(StudentView::feedbackText).orElse("Noch keine Rückmeldung."));
        } catch (IOException exception) {
            feedback.setText("Rückmeldung nicht lesbar: " + exception.getMessage());
        }
    }

    private static String dueText(Task task) {
        if (task.due().isEmpty()) return "Keine Frist";
        return isLate(task) ? "Frist abgelaufen (" + task.due() + ")" : "Abgabe bis " + task.due();
    }

    private static boolean isLate(Task task) {
        try {
            return !task.due().isEmpty() && LocalDate.parse(task.due()).isBefore(LocalDate.now());
        } catch (DateTimeParseException exception) {
            return false;
        }
    }

    static String feedbackText(Feedback feedback) {
        return (feedback.grade().isEmpty() ? "" : "Note: " + feedback.grade() + "\n")
                + (feedback.total() > 0 ? "Tests: " + feedback.passed() + " von " + feedback.total() + " bestanden\n" : "")
                + (feedback.maxPoints() > 0 ? "Punkte: " + Grading.percentText(feedback.points(), feedback.maxPoints()) + "\n" : "")
                + (feedback.comment().isBlank() ? "" : feedback.comment() + "\n")
                + (feedback.details().isBlank() ? "" : "\nErgebnis je Test:\n" + feedback.details());
    }

    /** Importiert ein Aufgabenpaket und wählt die Aufgabe aus. */
    Task importTask(Path file, boolean report) {
        try {
            Task task = Packages.readTask(file);
            backend.saveTask(task);
            reload(task.id());
            return task;
        } catch (IOException | RuntimeException exception) {
            if (report) Ui.error(this, "Import fehlgeschlagen", String.valueOf(exception.getMessage()));
            return null;
        }
    }

    void loadStarter() {
        Task task = selected();
        if (task == null || !host.confirmReplace()) return;
        host.loadSource(task.starterCode(), task.fileName());
    }

    void runTests() {
        Task task = selected();
        if (task == null) return;
        String source = host.source();
        runTests.setEnabled(false);
        summary.setText("Tests laufen …");
        summary.setForeground(Ui.GOLD);
        results.setText("");
        new SwingWorker<TestRunner.Outcome, Void>() {
            @Override
            protected TestRunner.Outcome doInBackground() {
                // Nur das, was im Schülerpaket stand: versteckte Tests laufen erst bei der Lehrkraft.
                Task local = task.forStudents().withoutHiddenTests();
                return TestRunner.run(local, local.fileName(), source,
                        task.hideExpected() ? TestRunner.Options.blind() : TestRunner.Options.NONE);
            }

            @Override
            protected void done() {
                runTests.setEnabled(true);
                try {
                    showOutcome(get(), task);
                } catch (InterruptedException | ExecutionException exception) {
                    summary.setText("Tests konnten nicht ausgeführt werden");
                    results.setText(String.valueOf(exception.getMessage()));
                }
            }
        }.execute();
    }

    void showOutcome(TestRunner.Outcome outcome) {
        showOutcome(outcome, selected());
    }

    void showOutcome(TestRunner.Outcome outcome, Task task) {
        boolean blind = outcome.results().stream().anyMatch(result -> result.status() == TestResult.Status.UNGEPRUEFT);
        long hidden = task == null ? 0 : task.tests().stream().filter(TestSpec::hidden).count();
        summary.setText(blind ? "Ausgabe erzeugt – geprüft wird bei der Auswertung"
                : outcome.summary() + (hidden > 0 && outcome.compiled() ? " (+ " + hidden + " versteckt)" : ""));
        summary.setForeground(!outcome.compiled() ? Ui.RED : blind ? Ui.GOLD
                : outcome.total() > 0 && outcome.passed() == outcome.total() ? Ui.GREEN : Ui.GOLD);
        String hiddenLines = "";
        if (hidden > 0 && task != null) {
            var text = new StringBuilder();
            for (TestSpec test : task.tests()) {
                if (test.hidden()) text.append("• ").append(test.name())
                        .append(": Verstecktes Prüfwerkzeug – wird erst bei der Auswertung ausgeführt\n");
            }
            hiddenLines = "\n" + text;
        }
        results.setText(Ui.describe(outcome) + hiddenLines);
        results.setCaretPosition(0);
    }

    String resultsText() {
        return results.getText();
    }

    String summaryText() {
        return summary.getText();
    }

    String feedbackShown() {
        return feedback.getText();
    }

    /** Schreibt die Abgabe in eine .casub-Datei und legt eine Kopie in der lokalen Ablage ab. */
    void exportSubmission(Path file) {
        Task task = selected();
        if (task == null) return;
        var submission = new Submission(task.id(), profile.name(), task.fileName(), host.source(),
                Instant.now().toString());
        try {
            Packages.writeSubmission(submission, file);
            backend.saveSubmission(submission);
            Ui.info(this, "Abgabe gespeichert", "Die Abgabe wurde gespeichert:\n" + file
                    + "\nGib diese Datei deiner Lehrkraft ab.");
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Export fehlgeschlagen", String.valueOf(exception.getMessage()));
        }
    }

    /** Liest eine Rückgabe-Datei und zeigt die Rückmeldung für den eigenen Namen. */
    boolean importFeedback(Path file) {
        try {
            List<Feedback> all = Packages.readFeedback(file);
            String mine = profile.name().strip();
            for (Feedback entry : all) {
                if (entry.student().strip().equalsIgnoreCase(mine)) {
                    backend.saveFeedback(entry);
                    reload(entry.taskId());
                    return true;
                }
            }
            Ui.error(this, "Keine Rückmeldung für dich",
                    "In dieser Datei steht keine Rückmeldung für \"" + profile.name() + "\".");
        } catch (IOException | RuntimeException exception) {
            Ui.error(this, "Import fehlgeschlagen", String.valueOf(exception.getMessage()));
        }
        return false;
    }
}
