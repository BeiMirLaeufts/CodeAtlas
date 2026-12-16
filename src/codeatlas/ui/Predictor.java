package codeatlas.ui;

import codeatlas.model.Trace;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import java.util.List;
import java.util.Locale;

/**
 * Vorhersage-Modus: leitet aus einer echten Aufzeichnung Fragen ab, bevor der nächste Schritt gezeigt wird.
 * Gefragt wird nur bei interessanten Schritten (ein einfacher Wert ändert sich, eine Graph-Kante wird gelesen)
 * und höchstens alle {@link #gap} Schritte. Kein Spezialcode je Beispiel.
 */
final class Predictor {
    enum Kind { VALUE, NODE }

    /** Eine Frage vor dem Übergang von Schritt {@code step} zu {@code step + 1}. */
    record Question(int step, Kind kind, String subject, String prompt, String answer) {}

    private boolean enabled;
    private int gap = 3;
    private int lastAsked = Integer.MIN_VALUE / 2;
    private int asked;
    private int correct;

    boolean enabled() { return enabled; }

    void enabled(boolean on) {
        enabled = on;
        reset();
    }

    int gap() { return gap; }

    void gap(int steps) { gap = Math.max(1, steps); }

    int asked() { return asked; }

    int correct() { return correct; }

    void reset() {
        lastAsked = Integer.MIN_VALUE / 2;
        asked = 0;
        correct = 0;
    }

    /** Trefferquote als Text, z. B. „3 von 4 richtig (75 %)“. */
    String score() {
        if (asked == 0) return "Noch keine Vorhersage";
        return correct + " von " + asked + " richtig (" + Math.round(100.0 * correct / asked) + " %)";
    }

    /** Frage für den Schritt vor dem Weiterschalten, falls eingeschaltet, interessant und nicht zu dicht. */
    Question next(List<Step> steps, int step) {
        if (!enabled || step - lastAsked < gap) return null;
        Question question = question(steps, step);
        if (question != null) lastAsked = step;
        return question;
    }

    /** Wertet eine Antwort aus und zählt sie für die Trefferquote. */
    boolean grade(Question question, String answer) {
        boolean right = matches(question.answer(), answer);
        asked++;
        if (right) correct++;
        return right;
    }

    /** Reine Ableitung ohne Abstandsregel (für Tests und Auswertung). */
    static Question question(List<Step> steps, int step) {
        if (step < 0 || step + 1 >= steps.size()) return null;
        Step now = steps.get(step);
        Step after = steps.get(step + 1);
        Trace.GraphState before = now.graph();
        Trace.GraphState then = after.graph();
        if (then.readCount() > before.readCount() && !then.to().isEmpty()) {
            String from = then.from().isEmpty() ? "" : " (ausgehend von " + then.from() + ")";
            return new Question(step, Kind.NODE, then.to(),
                    "Welcher Knoten wird als Nächstes besucht bzw. über eine Kante erreicht" + from + "?", then.to());
        }
        if (after.callStack().size() > now.callStack().size()) {
            for (Variable argument : after.variables()) {
                if (!simple(argument) || argument.name().equals("args") || argument.value().length() > 24) continue;
                return new Question(step, Kind.VALUE, argument.name(), "Gleich wird " + after.method()
                        + "() aufgerufen. Welchen Wert hat " + argument.name() + " im neuen Aufruf?", argument.value());
            }
        }
        if (now.callStack().size() != after.callStack().size() || !now.method().equals(after.method())) return null;
        for (Variable later : after.variables()) {
            if (!simple(later) || later.name().equals("args")) continue;
            Variable earlier = now.variable(later.name());
            if (earlier == null || !simple(earlier)) continue;
            if (earlier.value().equals(later.value()) || later.value().length() > 24) continue;
            return new Question(step, Kind.VALUE, later.name(),
                    "Welchen Wert hat " + later.name() + " nach Zeile " + now.line() + "?", later.value());
        }
        for (Variable later : after.variables()) {
            Variable earlier = now.variable(later.name());
            if (earlier == null || later.kind() != Trace.Kind.ARRAY || earlier.kind() != Trace.Kind.ARRAY) continue;
            if (earlier.items().size() != later.items().size()) continue;
            for (int i = 0; i < later.items().size(); i++) {
                String value = later.items().get(i);
                if (value.equals(earlier.items().get(i)) || value.length() > 24) continue;
                String cell = later.name() + "[" + i + "]";
                return new Question(step, Kind.VALUE, cell,
                        "Welchen Wert hat " + cell + " nach Zeile " + now.line() + "?", value);
            }
        }
        // Abitur-List: Das aktuelle Element ist in der Aufzeichnung mit "▸ " markiert.
        for (Variable later : after.variables()) {
            Variable earlier = now.variable(later.name());
            if (earlier == null || !later.collection() || !earlier.collection()) continue;
            String was = current(earlier);
            String is = current(later);
            if (is == null || is.equals(was) || is.length() > 24) continue;
            return new Question(step, Kind.VALUE, later.name(),
                    "Auf welchem Element steht die Liste " + later.name() + " nach Zeile " + now.line() + "?", is);
        }
        for (Variable later : after.variables()) {
            if (!simple(later) || later.name().equals("args") || now.variable(later.name()) != null) continue;
            if (later.value().length() > 24 || later.value().equals("null")) continue;
            return new Question(step, Kind.VALUE, later.name(),
                    "Welchen Wert bekommt " + later.name() + " in Zeile " + now.line() + "?", later.value());
        }
        return null;
    }

    /** Aktuelles Element einer Abitur-List (Eintrag mit Markierung "▸ "), sonst null. */
    private static String current(Variable list) {
        for (String item : list.items()) {
            if (item.startsWith("▸ ")) return item.substring(2).strip();
        }
        return null;
    }

    private static boolean simple(Variable variable) {
        return variable.kind() == Trace.Kind.SCALAR || variable.kind() == Trace.Kind.TEXT;
    }

    static boolean matches(String expected, String given) {
        if (given == null) return false;
        String a = normalize(expected);
        String b = normalize(given);
        if (a.equals(b)) return true;
        try {
            return Double.parseDouble(a) == Double.parseDouble(b.replace(',', '.'));
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static String normalize(String text) {
        String value = text.strip();
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                || value.startsWith("'") && value.endsWith("'"))) {
            value = value.substring(1, value.length() - 1);
        }
        return value.toLowerCase(Locale.ROOT);
    }
}
