package codeatlas.school;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Eine Aufgabe der Lehrkraft. */
public record Task(String id, String title, String description, String hints, String starterCode,
                   String fileName, String due, List<TestSpec> tests, String gradeScheme, boolean hideExpected) {
    public static final String FILE_PATTERN = "[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*\\.java";

    /** Notenschema: Prozentgrenzen für die Noten 1 bis 5 (darunter Note 6). */
    public static final String DEFAULT_SCHEME = "92/81/67/50/30";

    public Task(String id, String title, String description, String hints, String starterCode, String fileName,
                String due, List<TestSpec> tests) {
        this(id, title, description, hints, starterCode, fileName, due, tests, "", false);
    }

    public Task {
        id = id == null || id.isBlank() ? newId() : id;
        title = title == null || title.isBlank() ? "Aufgabe" : title.strip();
        description = description == null ? "" : description;
        hints = hints == null ? "" : hints;
        starterCode = starterCode == null ? "" : starterCode;
        fileName = fileName == null || !fileName.matches(FILE_PATTERN) ? "Main.java" : fileName;
        due = due == null ? "" : due.strip();
        tests = List.copyOf(tests == null ? List.of() : tests);
        gradeScheme = Grading.parseScheme(gradeScheme) == null ? "" : gradeScheme.strip();
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    public String toText() {
        var props = new Props().put("format", 1).put("id", id).put("title", title).put("description", description)
                .put("hints", hints).put("starter", starterCode).put("file", fileName).put("due", due)
                .put("tests", tests.size()).put("scheme", gradeScheme).put("hideexpected", hideExpected);
        for (int i = 0; i < tests.size(); i++) {
            TestSpec test = tests.get(i);
            String key = "test." + i + ".";
            props.put(key + "name", test.name()).put(key + "kind", test.kind().name())
                    .put(key + "input", test.input()).put(key + "expected", test.expected())
                    .put(key + "limit", test.timeLimitMs()).put(key + "weight", test.weight())
                    .put(key + "hidden", test.hidden());
        }
        return props.text();
    }

    public static Task fromText(String text) {
        Props props = Props.parse(text);
        if (!props.has("title")) throw new IllegalArgumentException("Das ist keine CodeAtlas-Aufgabe.");
        var tests = new ArrayList<TestSpec>();
        int count = Math.min(props.integer("tests", 0), 500);
        for (int i = 0; i < count; i++) {
            String key = "test." + i + ".";
            TestSpec.Kind kind;
            try {
                kind = TestSpec.Kind.valueOf(props.get(key + "kind"));
            } catch (IllegalArgumentException exception) {
                kind = TestSpec.Kind.AUSGABE;
            }
            tests.add(new TestSpec(props.get(key + "name"), kind, props.get(key + "input"),
                    props.get(key + "expected"), props.integer(key + "limit", TestSpec.DEFAULT_LIMIT_MS), props.integer(key + "weight", 1),
                    Boolean.parseBoolean(props.get(key + "hidden"))));
        }
        return new Task(props.get("id"), props.get("title"), props.get("description"), props.get("hints"),
                props.get("starter"), props.get("file"), props.get("due"), List.copyOf(tests), props.get("scheme"),
                Boolean.parseBoolean(props.get("hideexpected")));
    }

    /** Fassung fürs Schülerpaket: versteckte Tests ohne Eingabe und erwarteten Wert, optional ohne alle erwarteten Werte. */
    public Task forStudents() {
        return new Task(id, title, description, hints, starterCode, fileName, due,
                tests.stream().map(test -> test.forStudents(hideExpected)).toList(), gradeScheme, hideExpected);
    }

    /** Ohne versteckte Tests: das, was bei den Schülern lokal läuft. */
    public Task withoutHiddenTests() {
        return new Task(id, title, description, hints, starterCode, fileName, due,
                tests.stream().filter(test -> !test.hidden()).toList(), gradeScheme, hideExpected);
    }

    public int maxPoints() {
        return tests.stream().mapToInt(TestSpec::weight).sum();
    }

    public boolean hasHiddenTests() {
        return tests.stream().anyMatch(TestSpec::hidden);
    }

    @Override
    public String toString() {
        return due.isEmpty() ? title : title + " (Frist " + due + ")";
    }
}
