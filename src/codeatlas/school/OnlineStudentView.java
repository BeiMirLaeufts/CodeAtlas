package codeatlas.school;

import codeatlas.school.online.OnlineBackend;
import codeatlas.school.online.Session;
import codeatlas.school.online.StoreException;

import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/**
 * Ansicht der Schülerin / des Schülers in der Online-Klasse: Aufgabenliste mit Status, Aufgabe im Editor öffnen,
 * Tests ausführen, abgeben (mit Warteschlange bei fehlendem Internet), Rückmeldung lesen. Alle Aufrufe des
 * Online-Speichers laufen im Hintergrund.
 */
final class OnlineStudentView extends JPanel {
    /** Ergebnis des Aktualisierens: Aufgaben, Status und Verbindungszustand. */
    private record Snapshot(List<Task> tasks, Map<String, Feedback> feedback, Map<String, String> submitted,
                            boolean offline, int pending) {}

    private final SchoolHost host;
    private final Session session;
    private final OnlineBackend backend;
    private final String user;
    final Async.Busy busy = new Async.Busy();
    private final DefaultListModel<Task> model = new DefaultListModel<>();
    final JList<Task> list = new JList<>(model);
    private final JLabel connection = Ui.label("Verbinde …", 12, true, Ui.MUTED);
    private final JLabel due = Ui.label(" ", 12, false, Ui.MUTED);
    private final JTextArea description = Ui.area(6, false);
    private final JTextArea hints = Ui.area(3, false);
    private final JTextArea results = Ui.area(8, false);
    private final JLabel summary = Ui.label("Noch nicht getestet", 13, true, Ui.MUTED);
    private final JTextArea feedbackText = Ui.area(5, false);
    private final JLabel queue = Ui.label(" ", 12, false, Ui.GOLD);
    final JButton refresh = Ui.button("Aktualisieren");
    final JButton open = Ui.primary("In CodeAtlas öffnen");
    final JButton runTests = Ui.button("Tests ausführen");
    final JButton submit = Ui.primary("Abgeben");
    final JButton sendNow = Ui.button("Jetzt senden");
    private final JButton showHints = Ui.button("Hinweise anzeigen");
    private javax.swing.JScrollPane hintScroll;
    private final Map<String, Feedback> feedbacks = new HashMap<>();
    private final Map<String, String> submitted = new HashMap<>();
    private final Set<String> opened = new HashSet<>();
    private boolean offline;
    private int pending;
    private boolean loading;
    private String lastSent = "";

    OnlineStudentView(SchoolHost host, Session session) {
        super(new BorderLayout(0, 6));
        this.host = host;
        this.session = session;
        this.backend = session.backend();
        this.user = session.user();
        loadOpened();
        setBackground(Ui.PANEL);
        setBorder(Ui.padding(4, 12, 10));

        var top = Ui.column();
        var bar = new JPanel(new BorderLayout(6, 0));
        bar.setOpaque(false);
        bar.add(connection, BorderLayout.CENTER);
        bar.add(refresh, BorderLayout.EAST);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        top.add(bar);
        top.add(Box.createVerticalStrut(4));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Ui.SURFACE);
        list.setForeground(Ui.TEXT);
        list.setSelectionBackground(Ui.EDGE);
        list.setSelectionForeground(Ui.TEXT);
        list.setVisibleRowCount(4);
        list.setCellRenderer(new TaskRenderer());
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !loading) showTask();
        });
        var listScroll = Ui.scroll(list);
        listScroll.setAlignmentX(LEFT_ALIGNMENT);
        top.add(listScroll);
        add(top, BorderLayout.NORTH);

        var center = Ui.column();
        due.setAlignmentX(LEFT_ALIGNMENT);
        center.add(due);
        var text = Ui.scroll(description);
        text.setAlignmentX(LEFT_ALIGNMENT);
        center.add(text);
        hintScroll = Ui.scroll(hints);
        hintScroll.setVisible(false);
        hintScroll.setAlignmentX(LEFT_ALIGNMENT);
        showHints.setAlignmentX(LEFT_ALIGNMENT);
        showHints.addActionListener(event -> {
            hintScroll.setVisible(!hintScroll.isVisible());
            showHints.setText(hintScroll.isVisible() ? "Hinweise verbergen" : "Hinweise anzeigen");
            center.revalidate();
        });
        center.add(Box.createVerticalStrut(4));
        center.add(showHints);
        center.add(hintScroll);
        center.add(Box.createVerticalStrut(6));
        var actions = new JPanel(new GridLayout(1, 3, 6, 0));
        actions.setOpaque(false);
        actions.add(open);
        actions.add(runTests);
        actions.add(submit);
        actions.setAlignmentX(LEFT_ALIGNMENT);
        center.add(actions);
        center.add(Box.createVerticalStrut(6));
        summary.setAlignmentX(LEFT_ALIGNMENT);
        center.add(summary);
        var out = Ui.scroll(results);
        out.setAlignmentX(LEFT_ALIGNMENT);
        center.add(out);
        center.add(Box.createVerticalStrut(4));
        var queueRow = new JPanel(new BorderLayout(6, 0));
        queueRow.setOpaque(false);
        queueRow.add(queue, BorderLayout.CENTER);
        queueRow.add(sendNow, BorderLayout.EAST);
        queueRow.setAlignmentX(LEFT_ALIGNMENT);
        center.add(queueRow);
        center.add(Box.createVerticalStrut(4));
        var feedbackHeading = Ui.label("Rückmeldung der Lehrkraft", 12, true, Ui.MUTED);
        feedbackHeading.setAlignmentX(LEFT_ALIGNMENT);
        center.add(feedbackHeading);
        feedbackText.setText("Noch keine Rückmeldung.");
        var feedbackScroll = Ui.scroll(feedbackText);
        feedbackScroll.setAlignmentX(LEFT_ALIGNMENT);
        center.add(feedbackScroll);
        add(Ui.scroll(center), BorderLayout.CENTER);
        ((javax.swing.JScrollPane) getComponent(1)).setBorder(null);
        add(busy, BorderLayout.SOUTH);

        refresh.addActionListener(event -> refresh(null));
        open.addActionListener(event -> openSelected());
        runTests.addActionListener(event -> runTests());
        submit.addActionListener(event -> submit());
        sendNow.addActionListener(event -> flush());
        sendNow.setVisible(false);
        showTask();
        refresh(null);
    }

    // ---- Anzeige ----

    private final class TaskRenderer implements javax.swing.ListCellRenderer<Task> {
        private final JPanel panel = new JPanel(new BorderLayout());
        private final JLabel name = new JLabel();
        private final JLabel meta = new JLabel();

        TaskRenderer() {
            panel.add(name, BorderLayout.NORTH);
            panel.add(meta, BorderLayout.SOUTH);
            panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 6, 3, 6));
        }

        @Override
        public java.awt.Component getListCellRendererComponent(JList<? extends Task> list, Task task, int index,
                                                               boolean selected, boolean focus) {
            var foreground = selected ? list.getSelectionForeground() : list.getForeground();
            panel.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            name.setForeground(foreground);
            meta.setForeground(foreground);
            name.setFont(codeatlas.ui.Fonts.safe(list.getFont().deriveFont(java.awt.Font.BOLD), task.title()));
            String info = dueText(task) + " · " + statusOf(task);
            meta.setFont(codeatlas.ui.Fonts.safe(list.getFont().deriveFont(list.getFont().getSize2D() - 1), info));
            name.setText(task.title());
            meta.setText(info);
            return panel;
        }
    }

    /** Status einer Aufgabe: neu, in Arbeit, abgegeben, Rückmeldung da. */
    String statusOf(Task task) {
        if (feedbacks.containsKey(task.id())) return "Rückmeldung da";
        if (submitted.containsKey(task.id())) return "abgegeben";
        if (opened.contains(task.id())) return "in Arbeit";
        return "neu";
    }

    String statusOf(String taskId) {
        for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(taskId)) return statusOf(model.get(i));
        return "";
    }

    private static String dueText(Task task) {
        if (task.due().isEmpty()) return "keine Frist";
        return isLate(task) ? "Frist abgelaufen (" + task.due() + ")" : "Frist " + task.due();
    }

    private static boolean isLate(Task task) {
        try {
            return !task.due().isEmpty() && LocalDate.parse(task.due()).isBefore(LocalDate.now());
        } catch (DateTimeParseException exception) {
            return false;
        }
    }

    Task selected() {
        return list.getSelectedValue();
    }

    void select(String taskId) {
        for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(taskId)) list.setSelectedIndex(i);
    }

    int taskCount() {
        return model.size();
    }

    boolean offline() {
        return offline;
    }

    int pending() {
        return pending;
    }

    private void showTask() {
        Task task = selected();
        results.setText("");
        summary.setText("Noch nicht getestet");
        summary.setForeground(Ui.MUTED);
        boolean has = task != null;
        open.setEnabled(has);
        runTests.setEnabled(has);
        submit.setEnabled(has);
        showHints.setEnabled(has && !task.hints().isBlank());
        if (!has) {
            due.setText(model.isEmpty() ? "Noch keine Aufgabe von der Lehrkraft." : "Wähle eine Aufgabe.");
            description.setText("");
            hints.setText("");
            feedbackText.setText("Noch keine Rückmeldung.");
            return;
        }
        description.setText(task.description());
        description.setCaretPosition(0);
        hints.setText(task.hints());
        long hidden = task.tests().stream().filter(TestSpec::hidden).count();
        due.setText(dueText(task) + " · Datei " + task.fileName() + " · " + (task.tests().size() - hidden) + " Tests"
                + (hidden > 0 ? " + " + hidden + " versteckt" : "") + " · " + task.maxPoints() + " Punkte");
        due.setForeground(isLate(task) ? Ui.RED : Ui.MUTED);
        Feedback feedback = feedbacks.get(task.id());
        feedbackText.setText(feedback == null ? "Noch keine Rückmeldung." : StudentView.feedbackText(feedback));
        feedbackText.setCaretPosition(0);
    }

    private void updateConnection() {
        connection.setText(offline ? "Offline – gespeicherte Aufgaben" : "Online · " + session.className());
        connection.setForeground(offline ? Ui.GOLD : Ui.GREEN);
        queue.setText(pending == 0 ? " " : pending == 1 ? "1 Abgabe wartet auf den Versand." : pending + " Abgaben warten auf den Versand.");
        sendNow.setVisible(pending > 0);
        revalidate();
    }

    // ---- Aktionen ----

    /** Lädt Aufgaben, Rückmeldungen und Verbindungszustand im Hintergrund. */
    void refresh(String selectId) {
        String keep = selectId != null ? selectId : selected() == null ? null : selected().id();
        busy.run("Aufgaben werden geladen …", () -> {
            boolean off = false;
            try {
                session.store().exists("class.json");
            } catch (StoreException exception) {
                if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
                off = true;
            }
            List<Task> tasks = backend.tasks();
            var fb = new HashMap<String, Feedback>();
            var sub = new HashMap<String, String>();
            for (Task task : tasks) {
                backend.submission(task.id(), user).ifPresent(value -> sub.put(task.id(), value.source()));
                if (!off) {
                    try {
                        backend.feedback(task.id(), user).ifPresent(value -> fb.put(task.id(), value));
                    } catch (StoreException exception) {
                        if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
                        off = true;
                    }
                }
            }
            return new Snapshot(tasks, fb, sub, off, backend.pendingCount());
        }, snapshot -> {
            loading = true;
            try {
                model.clear();
                for (Task task : snapshot.tasks) model.addElement(task);
                feedbacks.clear();
                if (!snapshot.offline) feedbacks.putAll(snapshot.feedback);
                submitted.clear();
                submitted.putAll(snapshot.submitted);
                offline = snapshot.offline;
                pending = snapshot.pending;
                for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(keep)) list.setSelectedIndex(i);
                if (list.getSelectedIndex() < 0 && !model.isEmpty()) list.setSelectedIndex(0);
            } finally {
                loading = false;
            }
            updateConnection();
            showTask();
            if (offline) busy.info("Kein Internet: Du siehst die gespeicherten Aufgaben. Abgaben warten und werden später gesendet.");
        }, error -> {
            updateConnection();
        });
    }

    /** Lädt den Startcode der Aufgabe in den Editor (wie bei einer importierten Aufgabe). */
    void openSelected() {
        Task task = selected();
        if (task == null || !host.confirmReplace()) return;
        String previous = submitted.get(task.id());
        String code = task.starterCode();
        if (previous != null && !java.awt.GraphicsEnvironment.isHeadless() && javax.swing.JOptionPane.showConfirmDialog(this,
                "Du hast diese Aufgabe schon abgegeben. Die abgegebene Version laden? (Nein lädt den Startcode.)",
                "Aufgabe öffnen", javax.swing.JOptionPane.YES_NO_OPTION) == javax.swing.JOptionPane.YES_OPTION) {
            code = previous;
        }
        host.loadSource(code, task.fileName());
        if (opened.add(task.id())) saveOpened();
        list.repaint();
        busy.ok("Aufgabe \"" + task.title() + "\" ist im Editor. Löse sie dort und klicke dann auf \"Tests ausführen\".");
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

    void showOutcome(TestRunner.Outcome outcome, Task task) {
        boolean blind = outcome.results().stream().anyMatch(result -> result.status() == TestResult.Status.UNGEPRUEFT);
        long hidden = task == null ? 0 : task.tests().stream().filter(TestSpec::hidden).count();
        summary.setText(blind ? "Ausgabe erzeugt – geprüft wird bei der Auswertung"
                : outcome.summary() + (hidden > 0 && outcome.compiled() ? " (+ " + hidden + " versteckt)" : ""));
        summary.setForeground(!outcome.compiled() ? Ui.RED : blind ? Ui.GOLD
                : outcome.total() > 0 && outcome.passed() == outcome.total() ? Ui.GREEN : Ui.GOLD);
        results.setText(Ui.describe(outcome));
        results.setCaretPosition(0);
    }

    /** Sendet den Editor-Inhalt als Abgabe (die letzte Version zählt). */
    void submit() {
        Task task = selected();
        if (task == null || busy.busy()) return;
        var submission = new Submission(task.id(), user, task.fileName(), host.source(), Instant.now().toString());
        busy.run("Abgabe wird gesendet …", () -> {
            OnlineBackend.SubmitResult result = backend.submit(submission);
            return new Object[]{result, backend.pendingCount()};
        }, result -> {
            pending = (Integer) result[1];
            submitted.put(task.id(), submission.source());
            if (result[0] == OnlineBackend.SubmitResult.SENT) {
                lastSent = "gesendet";
                busy.ok("Abgegeben ✔ Deine Lehrkraft kann die Abgabe jetzt sehen. Du kannst jederzeit noch einmal abgeben; "
                        + "es zählt die letzte Version.");
            } else {
                lastSent = "wartet";
                busy.info("Kein Internet: Die Abgabe ist auf diesem Rechner gespeichert und wartet. Sie wird gesendet, "
                        + "sobald du wieder online bist (Knopf \"Jetzt senden\").");
            }
            updateConnection();
            list.repaint();
        });
    }

    /** Sendet wartende Abgaben. */
    void flush() {
        busy.run("Wartende Abgaben werden gesendet …", () -> {
            int sent = backend.flushQueue();
            return new int[]{sent, backend.pendingCount()};
        }, result -> {
            pending = result[1];
            updateConnection();
            if (result[0] > 0) {
                busy.ok(result[0] == 1 ? "1 Abgabe gesendet ✔" : result[0] + " Abgaben gesendet ✔");
            } else if (pending > 0) {
                busy.info("Immer noch kein Internet. Die Abgaben bleiben gespeichert.");
            }
        });
    }

    String lastSent() {
        return lastSent;
    }

    String resultsText() {
        return results.getText();
    }

    String summaryText() {
        return summary.getText();
    }

    String feedbackShown() {
        return feedbackText.getText();
    }

    String descriptionShown() {
        return description.getText();
    }

    // ---- "in Arbeit" merken (nur lokal) ----

    private Path stateFile() {
        return Profile.home().resolve("school").resolve("online").resolve(session.repoName().replace('/', '_'))
                .resolve(user).resolve("opened.properties");
    }

    private void loadOpened() {
        try {
            Path file = stateFile();
            if (Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) if (!line.isBlank()) opened.add(line.strip());
            }
        } catch (IOException ignored) {
            // nur eine Anzeige
        }
    }

    private void saveOpened() {
        try {
            Path file = stateFile();
            Files.createDirectories(file.getParent());
            Files.write(file, opened, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // nur eine Anzeige
        }
    }
}
