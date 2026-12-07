package codeatlas.school;

/** Rückmeldung der Lehrkraft: Note, Kommentar und das Testergebnis zum Zeitpunkt der Bewertung. */
public record Feedback(String taskId, String student, String grade, String comment, int passed, int total,
                       String returnedAt) {
    public Feedback {
        taskId = taskId == null ? "" : taskId;
        student = student == null || student.isBlank() ? "Unbekannt" : student.strip();
        grade = grade == null ? "" : grade.strip();
        comment = comment == null ? "" : comment;
        returnedAt = returnedAt == null ? "" : returnedAt;
    }

    public String toText() {
        return new Props().put("format", 1).put("kind", "feedback").put("task", taskId).put("student", student)
                .put("grade", grade).put("comment", comment).put("passed", passed).put("total", total)
                .put("returned", returnedAt).text();
    }

    public static Feedback fromText(String text) {
        Props props = Props.parse(text);
        if (!"feedback".equals(props.get("kind"))) throw new IllegalArgumentException("Das ist keine Rückmeldung.");
        return new Feedback(props.get("task"), props.get("student"), props.get("grade"), props.get("comment"),
                props.integer("passed", 0), props.integer("total", 0), props.get("returned"));
    }
}
