package codeatlas.school;

/** Die Abgabe einer Schülerin oder eines Schülers zu einer Aufgabe. */
public record Submission(String taskId, String student, String fileName, String source, String submittedAt) {
    public Submission {
        taskId = taskId == null ? "" : taskId;
        student = student == null || student.isBlank() ? "Unbekannt" : student.strip();
        fileName = fileName == null || !fileName.matches(Task.FILE_PATTERN) ? "Main.java" : fileName;
        source = source == null ? "" : source;
        submittedAt = submittedAt == null ? "" : submittedAt;
    }

    public String toText() {
        return new Props().put("format", 1).put("kind", "submission").put("task", taskId).put("student", student)
                .put("file", fileName).put("source", source).put("submitted", submittedAt).text();
    }

    public static Submission fromText(String text) {
        Props props = Props.parse(text);
        if (!"submission".equals(props.get("kind")) || props.get("task").isEmpty()) {
            throw new IllegalArgumentException("Das ist keine CodeAtlas-Abgabe.");
        }
        return new Submission(props.get("task"), props.get("student"), props.get("file"), props.get("source"),
                props.get("submitted"));
    }
}
