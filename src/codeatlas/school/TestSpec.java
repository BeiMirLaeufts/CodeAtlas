package codeatlas.school;

/**
 * Ein automatischer Test.
 * AUSGABE: "input" wird als Tastatureingabe übergeben, die Ausgabe des Programms wird mit "expected" verglichen.
 * AUFRUF: "input" ist ein Java-Ausdruck, z. B. {@code Main.summe(2, 3)}; sein Ergebnis wird mit "expected" verglichen.
 */
public record TestSpec(String name, Kind kind, String input, String expected, int timeLimitMs) {
    public enum Kind {
        AUSGABE("Eingabe → Ausgabe"), AUFRUF("Methodenaufruf");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static final int DEFAULT_LIMIT_MS = 5000;

    public TestSpec {
        name = name == null || name.isBlank() ? "Test" : name.strip();
        kind = kind == null ? Kind.AUSGABE : kind;
        input = input == null ? "" : input;
        expected = expected == null ? "" : expected;
        timeLimitMs = Math.max(500, Math.min(60_000, timeLimitMs));
    }
}
