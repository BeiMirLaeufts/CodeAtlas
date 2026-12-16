package codeatlas.school;

/**
 * Rückmeldung der Lehrkraft: Note, Kommentar und das Testergebnis zum Zeitpunkt der Bewertung,
 * dazu Punkte und eine Kurzdiagnose je Test.
 */
public record Feedback(String taskId, String student, String grade, String comment, int passed, int total,
                       String returnedAt, int points, int maxPoints, String details) {
    public Feedback {
        taskId = taskId == null ? "" : taskId;
        student = student == null || student.isBlank() ? "Unbekannt" : student.strip();
        grade = grade == null ? "" : grade.strip();
        comment = comment == null ? "" : comment;
        returnedAt = returnedAt == null ? "" : returnedAt;
        details = details == null ? "" : details;
    }

    public Feedback(String taskId, String student, String grade, String comment, int passed, int total,
                    String returnedAt) {
        this(taskId, student, grade, comment, passed, total, returnedAt, passed, total, "");
    }

    public String toText() {
        return new Props().put("format", 1).put("kind", "feedback").put("task", taskId).put("student", student)
                .put("grade", grade).put("comment", comment).put("passed", passed).put("total", total)
                .put("returned", returnedAt).put("points", points).put("maxpoints", maxPoints)
                .put("details", details).text();
    }

    public static Feedback fromText(String text) {
        Props props = Props.parse(text);
        if (!"feedback".equals(props.get("kind"))) throw new IllegalArgumentException("Das ist keine Rückmeldung.");
        int passed = props.integer("passed", 0);
        int total = props.integer("total", 0);
        return new Feedback(props.get("task"), props.get("student"), props.get("grade"), props.get("comment"),
                passed, total, props.get("returned"), props.integer("points", passed),
                props.integer("maxpoints", total), props.get("details"));
    }
}
