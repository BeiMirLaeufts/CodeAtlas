package codeatlas.school;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Austauschbare Ablage für Aufgaben, Abgaben und Rückmeldungen.
 * Heute: {@link LocalFolderBackend} (Ordner auf dem Rechner bzw. Netzlaufwerk, Austausch per ZIP-Dateien).
 * Nächster Schritt: eine GitHub-Variante (Repository je Klasse; tasks/, submissions/, feedback/ als Ordner,
 * Abgaben als Commits oder Pull Requests der Schüler) hinter derselben Schnittstelle.
 */
public interface SchoolBackend {
    String name();

    void saveTask(Task task) throws IOException;

    List<Task> tasks() throws IOException;

    Optional<Task> task(String id) throws IOException;

    void deleteTask(String id) throws IOException;

    /** Speichert eine Abgabe; eine frühere Abgabe derselben Person zur selben Aufgabe wird ersetzt. */
    void saveSubmission(Submission submission) throws IOException;

    List<Submission> submissions(String taskId) throws IOException;

    Optional<Submission> submission(String taskId, String student) throws IOException;

    void saveFeedback(Feedback feedback) throws IOException;

    List<Feedback> feedbacks(String taskId) throws IOException;

    Optional<Feedback> feedback(String taskId, String student) throws IOException;
}
