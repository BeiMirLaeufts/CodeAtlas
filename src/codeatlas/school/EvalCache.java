package codeatlas.school;

import java.util.HashMap;
import java.util.Map;

/**
 * Merkt sich Auswertungsergebnisse im Speicher, damit sie einen Rollenwechsel oder das Schließen der Lehrkraftansicht
 * überstehen. Ein Ergebnis gilt nur, solange Aufgabe und Abgabe unverändert sind.
 */
final class EvalCache {
    private record Entry(Task task, Submission submission, TestRunner.Outcome outcome) {}

    private final Map<String, Entry> entries = new HashMap<>();

    synchronized void put(Task task, Submission submission, TestRunner.Outcome outcome) {
        if (outcome != null) entries.put(task.id() + "\u0000" + submission.student(), new Entry(task, submission, outcome));
    }

    synchronized TestRunner.Outcome get(Task task, Submission submission) {
        Entry entry = entries.get(task.id() + "\u0000" + submission.student());
        return entry != null && entry.task.equals(task) && entry.submission.equals(submission) ? entry.outcome : null;
    }

    synchronized int size() {
        return entries.size();
    }
}
