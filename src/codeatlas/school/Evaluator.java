package codeatlas.school;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Wertet viele Abgaben parallel aus (begrenzter Pool: höchstens 4 Prozesse gleichzeitig, nie mehr als Kerne),
 * damit eine Klasse in vertretbarer Zeit fertig wird und die Oberfläche nicht blockiert.
 */
final class Evaluator {
    private Evaluator() {}

    static int threads() {
        return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    }

    /**
     * Wertet alle Abgaben aus und gibt die Ergebnisse in derselben Reihenfolge zurück (null = nicht ausgewertet,
     * weil abgebrochen). {@code onDone} wird mit dem Index jeder fertigen Abgabe aufgerufen (aus Arbeitsthreads).
     */
    static List<TestRunner.Outcome> evaluate(Task task, List<Submission> submissions, boolean skipAfterTimeout,
                                             BooleanSupplier cancelled, IntConsumer onDone) {
        var outcomes = new TestRunner.Outcome[submissions.size()];
        var options = new TestRunner.Options(cancelled, skipAfterTimeout);
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(threads(), Math.max(1, submissions.size())), runnable -> {
            Thread thread = new Thread(runnable, "CodeAtlas-Auswertung");
            thread.setDaemon(true);
            return thread;
        });
        try {
            var futures = new ArrayList<Future<?>>();
            for (int i = 0; i < submissions.size(); i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    if (cancelled.getAsBoolean()) return;
                    Submission submission = submissions.get(index);
                    outcomes[index] = TestRunner.run(task, submission.fileName(), submission.source(), options);
                    onDone.accept(index);
                }));
            }
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (java.util.concurrent.ExecutionException exception) {
                    // Einzelne Abgabe fehlgeschlagen: ihr Ergebnis bleibt leer, die anderen laufen weiter.
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return java.util.Arrays.asList(outcomes);
    }
}
