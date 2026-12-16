package codeatlas.school;

import codeatlas.school.online.LoginException;
import codeatlas.school.online.StoreException;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Hintergrundarbeit für alle Aufrufe des Online-Kerns (Netzwerk, PBKDF2): nie im Ereignisthread, mit
 * Fortschrittsanzeige, Abbrechen und verständlichen Fehlermeldungen.
 */
final class Async {
    /** Anzahl laufender Aufträge (für Abnahmetests, die auf das Ende warten). */
    static final AtomicInteger RUNNING = new AtomicInteger();

    private Async() {}

    interface Work<T> {
        T run() throws Exception;
    }

    /** Ein laufender Auftrag; {@link #cancel()} verwirft sein Ergebnis und unterbricht den Thread. */
    static final class Job {
        private SwingWorker<?, ?> worker;
        private final java.util.concurrent.atomic.AtomicBoolean open = new java.util.concurrent.atomic.AtomicBoolean(true);

        void cancel() {
            if (worker != null) worker.cancel(true);
            close();
        }

        /** Zählt den Auftrag genau einmal als beendet (bei Ende oder Abbruch). */
        private void close() {
            if (open.compareAndSet(true, false)) RUNNING.decrementAndGet();
        }

        boolean cancelled() {
            return worker != null && worker.isCancelled();
        }
    }

    /** Führt {@code work} im Hintergrund aus; {@code ok} und {@code fail} laufen im Ereignisthread. */
    static <T> Job run(Work<T> work, Consumer<T> ok, Consumer<Throwable> fail) {
        var job = new Job();
        RUNNING.incrementAndGet();
        job.worker = new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.run();
            }

            @Override
            protected void done() {
                try {
                    if (isCancelled()) return;
                    try {
                        ok.accept(get());
                    } catch (ExecutionException exception) {
                        fail.accept(exception.getCause() == null ? exception : exception.getCause());
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                } finally {
                    job.close();
                }
            }
        };
        job.worker.execute();
        return job;
    }

    /** Verständliche deutsche Meldung zu einem Fehler des Online-Kerns. Enthält nie Passwörter oder Token. */
    static String explain(Throwable error) {
        if (error instanceof LoginException login) return login.getMessage();
        if (error instanceof StoreException store) {
            return switch (store.kind()) {
                case OFFLINE -> "Keine Verbindung zu GitHub. Bitte die Internetverbindung prüfen und es später noch einmal versuchen.";
                case AUTH -> "GitHub lehnt den Zugang ab: Das Token ist ungültig oder abgelaufen. "
                        + "Bitte die Lehrkraft um einen neuen Klassencode bitten.";
                case FORBIDDEN -> "Keine Berechtigung für diese Aktion. Das Token braucht \"Contents: Read and write\" für das Klassen-Repository.";
                case NOT_FOUND -> "Das Klassen-Repository wurde nicht gefunden. Stimmt der Klassencode, und hat das Token Zugriff?";
                case RATE_LIMIT -> store.getMessage();
                case TOO_LARGE -> store.getMessage();
                case CONFLICT -> "Zur gleichen Zeit wurde etwas anderes geändert. Bitte noch einmal versuchen.";
                case SERVER -> "GitHub hat gerade ein Problem. Bitte später noch einmal versuchen.";
                case OTHER -> store.getMessage();
            };
        }
        if (error instanceof IllegalArgumentException || error instanceof IllegalStateException || error instanceof IOException) {
            String message = error.getMessage();
            if (message != null && !message.isBlank()) return message;
        }
        return "Unerwarteter Fehler (" + error.getClass().getSimpleName() + ").";
    }

    /** Statuszeile mit Fortschrittsbalken und Abbrechen, die zu jeder Online-Ansicht gehört. */
    static final class Busy extends JPanel {
        private final javax.swing.JTextArea text = Ui.note("");
        private final JProgressBar bar = new JProgressBar();
        private final JButton cancel = Ui.button("Abbrechen");
        private Job job;

        Busy() {
            super(new BorderLayout(8, 0));
            setOpaque(false);
            bar.setIndeterminate(true);
            bar.setVisible(false);
            cancel.setVisible(false);
            cancel.addActionListener(event -> cancelNow());
            add(text, BorderLayout.CENTER);
            var right = new JPanel(new BorderLayout(6, 0));
            right.setOpaque(false);
            right.add(bar, BorderLayout.CENTER);
            right.add(cancel, BorderLayout.EAST);
            add(right, BorderLayout.EAST);
        }

        /** Bricht den laufenden Auftrag ab (Abbrechen-Knopf, Esc). */
        void cancelNow() {
            if (job == null) return;
            job.cancel();
            job = null;
            bar.setVisible(false);
            cancel.setVisible(false);
            info("Abgebrochen. Eine schon abgeschickte Änderung kann trotzdem angekommen sein.");
            if (onCancel != null) onCancel.run();
        }

        /** Wird nach einem Abbruch aufgerufen (z. B. um gesperrte Knöpfe wieder freizugeben). */
        Runnable onCancel;

        boolean busy() {
            return job != null;
        }

        /** Startet {@code work}; {@code ok} läuft im Ereignisthread. Läuft schon ein Auftrag, passiert nichts. */
        <T> boolean run(String message, Work<T> work, Consumer<T> ok) {
            return run(message, work, ok, null);
        }

        <T> boolean run(String message, Work<T> work, Consumer<T> ok, Consumer<Throwable> failed) {
            if (job != null) {
                info("Bitte einen Moment warten, es läuft noch etwas …");
                return false;
            }
            info(message);
            progress = message;
            bar.setVisible(true);
            cancel.setVisible(true);
            job = Async.run(work, result -> {
                finish();
                ok.accept(result);
            }, error -> {
                finish();
                error(explain(error));
                if (failed != null) failed.accept(error);
            });
            return true;
        }

        private void finish() {
            job = null;
            bar.setVisible(false);
            cancel.setVisible(false);
            // Nur die eigene Fortschrittsmeldung wegnehmen, eine inzwischen gesetzte Fehlermeldung bleibt stehen.
            if (text.getText().equals(progress)) info("");
        }

        private String progress = "";

        void info(String message) {
            text.setForeground(Ui.MUTED);
            text.setText(message);
        }

        void error(String message) {
            text.setForeground(Ui.RED);
            text.setText(message);
        }

        void ok(String message) {
            text.setForeground(Ui.GREEN);
            text.setText(message);
        }

        String message() {
            return text.getText();
        }

        Color color() {
            return text.getForeground();
        }
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
