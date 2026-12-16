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

    private static final java.util.Set<String> RESERVED = java.util.Set.of("CON", "PRN", "AUX", "NUL", "COM1", "COM2",
            "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6",
            "LPT7", "LPT8", "LPT9");

    /**
     * Macht aus beliebigem Text einen sicheren Dateinamen aus reinem ASCII (Buchstaben, Ziffern, _ und -):
     * Umlaute und Akzente werden transliteriert (ä wird ae, ß wird ss, é wird e, ø wird o), alles andere
     * (z. B. chinesische Zeichen, Emoji) wird durch eine Kennung aus dem Text ersetzt, damit verschiedene Namen
     * verschiedene Dateien ergeben. Keine Pfadtrenner, keine Punkte, keine reservierten Windows-Namen.
     * Der echte Name steht immer in der Datei selbst (UTF-8).
     */
    static String safe(String text) {
        String normalized = java.text.Normalizer.normalize(text.strip(), java.text.Normalizer.Form.NFC);
        var out = new StringBuilder();
        boolean lossy = false;
        boolean separator = false;
        for (int i = 0; i < normalized.length(); ) {
            int cp = normalized.codePointAt(i);
            i += Character.charCount(cp);
            String mapped = transliterate(cp);
            if (mapped == null) {
                lossy = true;
                mapped = "_";
            }
            if (mapped.equals("_")) {
                separator = true;
                continue;
            }
            if (separator && out.length() > 0) out.append('_');
            separator = false;
            out.append(mapped);
        }
        String cleaned = out.toString();
        boolean tooLong = cleaned.length() > 48;
        if (tooLong) cleaned = cleaned.substring(0, 48);
        if (cleaned.isEmpty()) cleaned = "unbekannt";
        if (RESERVED.contains(cleaned.toUpperCase(java.util.Locale.ROOT))) cleaned = "_" + cleaned;
        if (lossy || tooLong) cleaned += "-" + Integer.toHexString(normalized.hashCode() & 0xffffff);
        return cleaned;
    }

    /** Ein Zeichen als ASCII-Text; "_" für Trennzeichen, null für nicht abbildbare Zeichen. */
    private static String transliterate(int cp) {
        switch (cp) {
            case 'ä': return "ae";
            case 'ö': return "oe";
            case 'ü': return "ue";
            case 'Ä': return "Ae";
            case 'Ö': return "Oe";
            case 'Ü': return "Ue";
            case 'ß': return "ss";
            case 'ø': return "o";
            case 'Ø': return "O";
            case 'å': return "a";
            case 'Å': return "A";
            case 'æ': return "ae";
            case 'Æ': return "Ae";
            case 'œ': return "oe";
            case 'Œ': return "Oe";
            case 'ł': return "l";
            case 'Ł': return "L";
            case 'đ': return "d";
            case 'Đ': return "D";
            case 'ı': return "i";
            default: break;
        }
        if (cp < 128) {
            return Character.isLetterOrDigit(cp) || cp == '-' ? String.valueOf((char) cp) : "_";
        }
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return "_";
        // Akzente abspalten (é wird e + Akzent) und nur den ASCII-Grundbuchstaben behalten
        String base = java.text.Normalizer.normalize(new String(Character.toChars(cp)), java.text.Normalizer.Form.NFD);
        var kept = new StringBuilder();
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            if (c < 128 && Character.isLetterOrDigit(c)) kept.append(c);
        }
        return kept.length() > 0 ? kept.toString() : null;
    }

    private Path taskFile(String id) {
        return root.resolve("tasks").resolve(safe(id) + ".properties");
    }

    /**
     * Datei für eine Person. Verschiedene Namen, die zum selben Dateinamen führen würden (Müller und Mueller),
     * bekommen ein Suffix -2, -3 ...; der Name steht in der Datei und wird verglichen.
     */
    private Path entry(String area, String taskId, String student) throws IOException {
        try {
            Path dir = root.resolve(area).resolve(safe(taskId));
            String base = safe(student);
            for (int n = 1; n < 1000; n++) {
                Path file = dir.resolve((n == 1 ? base : base + "-" + n) + ".properties");
                if (!Files.exists(file)) return file;
                if (sameStudent(file, student)) return file;
            }
            throw new IOException("Zu viele ähnliche Namen: " + student);
        } catch (java.nio.file.InvalidPathException exception) {
            throw new IOException("Der Name \"" + student + "\" lässt sich nicht als Dateiname speichern: "
                    + exception.getMessage(), exception);
        }
    }

    private static boolean sameStudent(Path file, String student) {
        try {
            return Props.parse(Files.readString(file, StandardCharsets.UTF_8)).get("student").strip()
                    .equals(student.strip());
        } catch (IOException | RuntimeException exception) {
            return false;
        }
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
