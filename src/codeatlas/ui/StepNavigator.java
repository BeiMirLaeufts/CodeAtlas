package codeatlas.ui;

import codeatlas.model.Trace.Step;

import java.util.List;
import java.util.Set;

/**
 * Sprungziele in der Zeitleiste wie in einem Debugger: einzelner Schritt,
 * "über" einen Methodenaufruf hinweg und Haltepunkte.
 */
final class StepNavigator {
    private StepNavigator() {}

    static String key(String file, int line) {
        return file + ":" + line;
    }

    /** F11: der nächste Schritt, auch in aufgerufene Methoden hinein. */
    static int into(List<Step> steps, int index) {
        return clamp(steps, index + 1);
    }

    /**
     * F10: der nächste Schritt auf gleicher oder höherer Ebene des Aufrufstapels. Kehrt ein Aufruf in dieselbe
     * Zeile zurück (zum Beispiel int z = f(g(x));), ist das dieselbe Ausführung der Zeile und zählt nicht.
     */
    static int over(List<Step> steps, int index) {
        if (steps.isEmpty()) return 0;
        index = clamp(steps, index);
        Step start = steps.get(index);
        int depth = start.callStack().size();
        String here = key(start.file(), start.line());
        for (int i = index + 1; i < steps.size(); i++) {
            Step step = steps.get(i);
            int level = step.callStack().size();
            if (level > depth) continue;
            if (level == depth && key(step.file(), step.line()).equals(here)) continue;
            return i;
        }
        return steps.size() - 1;
    }

    /** Shift+F10: rückwärts über Aufrufe hinweg, bis zum Beginn der vorherigen Zeilenausführung. */
    static int backOver(List<Step> steps, int index) {
        if (steps.isEmpty()) return 0;
        index = clamp(steps, index);
        int depth = steps.get(index).callStack().size();
        int start = head(steps, index);
        for (int i = start - 1; i >= 0; i--) {
            if (steps.get(i).callStack().size() <= depth) return head(steps, i);
        }
        return 0;
    }

    /** Index des nächsten (forward) oder vorherigen Schritts auf einem Haltepunkt, sonst -1. */
    static int breakpoint(List<Step> steps, int index, Set<String> breakpoints, boolean forward) {
        if (breakpoints.isEmpty()) return -1;
        int own = steps.isEmpty() ? -1 : head(steps, clamp(steps, index));
        for (int i = index + (forward ? 1 : -1); i >= 0 && i < steps.size(); i += forward ? 1 : -1) {
            Step step = steps.get(i);
            if (breakpoints.contains(key(step.file(), step.line())) && head(steps, i) != own
                    && (!forward || head(steps, i) == i)) {
                return head(steps, i);
            }
        }
        return -1;
    }

    /**
     * Erster Schritt der Zeilenausführung, zu der der Schritt gehört: Kommt dieselbe Zeile auf gleicher Ebene
     * nach Aufrufen (tiefere Schritte) erneut als Schritt vor, ist das noch dieselbe Ausführung.
     */
    private static int head(List<Step> steps, int index) {
        Step step = steps.get(index);
        int depth = step.callStack().size();
        String here = key(step.file(), step.line());
        int found = index;
        for (int k = index - 1; k >= 0; k--) {
            Step before = steps.get(k);
            int level = before.callStack().size();
            if (level > depth) continue;
            if (level == depth && key(before.file(), before.line()).equals(here)) {
                found = k;
                continue;
            }
            break;
        }
        return found;
    }

    private static int clamp(List<Step> steps, int index) {
        return Math.max(0, Math.min(steps.size() - 1, index));
    }
}
