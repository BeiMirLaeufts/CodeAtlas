package codeatlas.school;

import java.util.List;
import java.util.Locale;

/** Punkte, Prozent, Notenvorschlag und Kurzdiagnose einer Auswertung. */
public final class Grading {
    private Grading() {}

    /**
     * Liest ein Notenschema "92/81/67/50/30": Mindestprozente für die Noten 1 bis 5, darunter Note 6.
     * Leer = Standard. Ungültig (nicht fünf absteigende Zahlen von 1 bis 100) ergibt null.
     */
    public static int[] parseScheme(String text) {
        String source = text == null || text.isBlank() ? Task.DEFAULT_SCHEME : text.strip();
        String[] parts = source.split("[/;,\\s]+");
        if (parts.length != 5) return null;
        int[] limits = new int[5];
        try {
            for (int i = 0; i < 5; i++) {
                limits[i] = Integer.parseInt(parts[i]);
                if (limits[i] < 1 || limits[i] > 100 || (i > 0 && limits[i] >= limits[i - 1])) return null;
            }
        } catch (NumberFormatException exception) {
            return null;
        }
        return limits;
    }

    /** Summe der Gewichte bestandener Tests. */
    public static int points(Task task, TestRunner.Outcome outcome) {
        int sum = 0;
        List<TestResult> results = outcome.results();
        for (int i = 0; i < results.size() && i < task.tests().size(); i++) {
            if (results.get(i).passed()) sum += task.tests().get(i).weight();
        }
        return sum;
    }

    public static double percent(int points, int max) {
        return max <= 0 ? 0 : 100.0 * points / max;
    }

    /** Notenvorschlag 1 bis 6 aus Prozent. */
    public static int suggest(Task task, double percent) {
        int[] limits = parseScheme(task.gradeScheme());
        if (limits == null) limits = parseScheme(Task.DEFAULT_SCHEME);
        for (int i = 0; i < 5; i++) if (percent + 1e-9 >= limits[i]) return i + 1;
        return 6;
    }

    public static String percentText(int points, int max) {
        return String.format(Locale.GERMAN, "%d/%d (%.0f %%)", points, max, percent(points, max));
    }

    /**
     * Kurzdiagnose je Test für die Rückmeldung an Schüler. Verrät bei versteckten Tests (oder wenn die Aufgabe
     * erwartete Werte verbirgt) nichts über erwartete Werte.
     */
    public static String details(Task task, TestRunner.Outcome outcome) {
        if (!outcome.compiled()) {
            String error = outcome.compileError().strip();
            return "Kompilierfehler: " + (error.length() > 500 ? error.substring(0, 500) + " …" : error);
        }
        var text = new StringBuilder();
        List<TestResult> results = outcome.results();
        for (int i = 0; i < results.size(); i++) {
            TestResult result = results.get(i);
            TestSpec spec = i < task.tests().size() ? task.tests().get(i) : null;
            boolean secret = spec != null && (spec.hidden() || task.hideExpected());
            text.append(result.passed() ? "✔ " : "✘ ").append(result.name()).append(": ");
            if (result.passed()) {
                text.append("bestanden");
            } else {
                text.append(result.status());
                String note = shortNote(result, secret);
                if (!note.isEmpty()) text.append(" – ").append(note);
            }
            text.append('\n');
        }
        return text.toString().stripTrailing();
    }

    private static String shortNote(TestResult result, boolean secret) {
        return switch (result.status()) {
            case FALSCH -> secret ? "Ausgabe weicht ab" : result.message().replace("\n", " · ");
            case ZEITLIMIT -> "Zeitlimit überschritten (Endlosschleife?)";
            case NICHT_KOMPILIERT -> result.message();
            default -> {
                String first = result.message().lines().findFirst().orElse("");
                yield secret ? first.replaceAll("(?i)erwartet.*", "").strip() : first;
            }
        };
    }
}
