package codeatlas.school;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Eine Aufgabe der Lehrkraft. */
public record Task(String id, String title, String description, String hints, String starterCode,
                   String fileName, String due, List<TestSpec> tests) {
    public static final String FILE_PATTERN = "[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*\\.java";

    public Task {
        id = id == null || id.isBlank() ? newId() : id;
        title = title == null || title.isBlank() ? "Aufgabe" : title.strip();
        description = description == null ? "" : description;
        hints = hints == null ? "" : hints;
        starterCode = starterCode == null ? "" : starterCode;
        fileName = fileName == null || !fileName.matches(FILE_PATTERN) ? "Main.java" : fileName;
        due = due == null ? "" : due.strip();
        tests = List.copyOf(tests == null ? List.of() : tests);
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    public String toText() {
        var props = new Props().put("format", 1).put("id", id).put("title", title).put("description", description)
                .put("hints", hints).put("starter", starterCode).put("file", fileName).put("due", due)
                .put("tests", tests.size());
        for (int i = 0; i < tests.size(); i++) {
            TestSpec test = tests.get(i);
            String key = "test." + i + ".";
            props.put(key + "name", test.name()).put(key + "kind", test.kind().name())
                    .put(key + "input", test.input()).put(key + "expected", test.expected())
                    .put(key + "limit", test.timeLimitMs());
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
                    props.get(key + "expected"), props.integer(key + "limit", TestSpec.DEFAULT_LIMIT_MS)));
        }
        return new Task(props.get("id"), props.get("title"), props.get("description"), props.get("hints"),
                props.get("starter"), props.get("file"), props.get("due"), List.copyOf(tests));
    }

    @Override
    public String toString() {
        return due.isEmpty() ? title : title + " (Frist " + due + ")";
    }
}
