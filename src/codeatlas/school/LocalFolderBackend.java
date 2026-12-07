package codeatlas.school;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/** Ablage in einem Ordner: tasks/ID.properties, submissions/ID/NAME.properties, feedback/ID/NAME.properties. */
public final class LocalFolderBackend implements SchoolBackend {
    private final Path root;

    public LocalFolderBackend(Path root) {
        this.root = root;
    }

    public static LocalFolderBackend standard() {
        return new LocalFolderBackend(Profile.home().resolve("school"));
    }

    @Override
    public String name() {
        return "Lokaler Ordner (" + root + ")";
    }

    /** Macht aus beliebigem Text einen sicheren Dateinamen (keine Pfadtrenner, keine Punkte). */
    static String safe(String text) {
        String cleaned = text.strip().replaceAll("[^\\p{L}\\p{N}_-]+", "_").replaceAll("^_+|_+$", "");
        return cleaned.isEmpty() ? "unbekannt" : cleaned.length() > 60 ? cleaned.substring(0, 60) : cleaned;
    }

    private Path taskFile(String id) {
        return root.resolve("tasks").resolve(safe(id) + ".properties");
    }

    private Path entry(String area, String taskId, String student) {
        return root.resolve(area).resolve(safe(taskId)).resolve(safe(student) + ".properties");
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), ".schreiben", ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static <T> List<T> readAll(Path dir, Function<String, T> parser) throws IOException {
        var result = new ArrayList<T>();
        if (!Files.isDirectory(dir)) return result;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".properties")).sorted().toList()) {
                try {
                    result.add(parser.apply(Files.readString(file, StandardCharsets.UTF_8)));
                } catch (IllegalArgumentException exception) {
                    // Beschädigte Dateien überspringen, statt die ganze Liste zu verlieren.
                }
            }
        }
        return result;
    }

    @Override
    public void saveTask(Task task) throws IOException {
        write(taskFile(task.id()), task.toText());
    }

    @Override
    public List<Task> tasks() throws IOException {
        var list = readAll(root.resolve("tasks"), Task::fromText);
        list.sort(Comparator.comparing(Task::title, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    @Override
    public Optional<Task> task(String id) throws IOException {
        Path file = taskFile(id);
        return Files.isRegularFile(file) ? Optional.of(Task.fromText(Files.readString(file, StandardCharsets.UTF_8)))
                : Optional.empty();
    }

    @Override
    public void deleteTask(String id) throws IOException {
        Files.deleteIfExists(taskFile(id));
    }

    @Override
    public void saveSubmission(Submission submission) throws IOException {
        write(entry("submissions", submission.taskId(), submission.student()), submission.toText());
    }

    @Override
    public List<Submission> submissions(String taskId) throws IOException {
        var list = readAll(root.resolve("submissions").resolve(safe(taskId)), Submission::fromText);
        list.sort(Comparator.comparing(Submission::student, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    @Override
    public Optional<Submission> submission(String taskId, String student) throws IOException {
        Path file = entry("submissions", taskId, student);
        return Files.isRegularFile(file)
                ? Optional.of(Submission.fromText(Files.readString(file, StandardCharsets.UTF_8))) : Optional.empty();
    }

    @Override
    public void saveFeedback(Feedback feedback) throws IOException {
        write(entry("feedback", feedback.taskId(), feedback.student()), feedback.toText());
    }

    @Override
    public List<Feedback> feedbacks(String taskId) throws IOException {
        return readAll(root.resolve("feedback").resolve(safe(taskId)), Feedback::fromText);
    }

    @Override
    public Optional<Feedback> feedback(String taskId, String student) throws IOException {
        Path file = entry("feedback", taskId, student);
        return Files.isRegularFile(file)
                ? Optional.of(Feedback.fromText(Files.readString(file, StandardCharsets.UTF_8))) : Optional.empty();
    }
}
