package codeatlas.school;

/**
 * Ein automatischer Test.
 * AUSGABE: "input" wird als Tastatureingabe übergeben, die Ausgabe des Programms wird mit "expected" verglichen.
 * AUFRUF: "input" ist ein Java-Ausdruck, z. B. {@code Main.summe(2, 3)}; sein Ergebnis wird mit "expected" verglichen.
 * weight: Gewicht für die Punkte (Standard 1). hidden: Der Test steht nicht im Schülerpaket (weder Eingabe noch
 * erwarteter Wert); er läuft erst bei der Auswertung durch die Lehrkraft.
 */
public record TestSpec(String name, Kind kind, String input, String expected, int timeLimitMs, int weight,
                       boolean hidden) {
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

    public static final int MAX_WEIGHT = 100;

    public TestSpec(String name, Kind kind, String input, String expected, int timeLimitMs) {
        this(name, kind, input, expected, timeLimitMs, 1, false);
    }

    public TestSpec {
        name = name == null || name.isBlank() ? "Test" : name.strip();
        kind = kind == null ? Kind.AUSGABE : kind;
        input = input == null ? "" : input;
        expected = expected == null ? "" : expected;
        timeLimitMs = Math.max(500, Math.min(60_000, timeLimitMs));
        weight = Math.max(1, Math.min(MAX_WEIGHT, weight));
    }

    /** Fassung fürs Schülerpaket: versteckte Tests ohne Inhalt, bei {@code hideExpected} ohne erwartete Werte. */
    TestSpec forStudents(boolean hideExpected) {
        if (hidden) return new TestSpec(name, kind, "", "", timeLimitMs, weight, true);
        return hideExpected ? new TestSpec(name, kind, input, "", timeLimitMs, weight, false) : this;
    }
}
