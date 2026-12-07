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

    /** F10: der nächste Schritt auf gleicher oder höherer Ebene des Aufrufstapels. */
    static int over(List<Step> steps, int index) {
        if (steps.isEmpty()) return 0;
        int depth = steps.get(clamp(steps, index)).callStack().size();
        for (int i = index + 1; i < steps.size(); i++) {
            if (steps.get(i).callStack().size() <= depth) return i;
        }
        return steps.size() - 1;
    }

    /** Shift+F10: rückwärts über Aufrufe hinweg. */
    static int backOver(List<Step> steps, int index) {
        if (steps.isEmpty()) return 0;
        int depth = steps.get(clamp(steps, index)).callStack().size();
        for (int i = index - 1; i >= 0; i--) {
            if (steps.get(i).callStack().size() <= depth) return i;
        }
        return 0;
    }

    /** Index des nächsten (forward) oder vorherigen Schritts auf einem Haltepunkt, sonst -1. */
    static int breakpoint(List<Step> steps, int index, Set<String> breakpoints, boolean forward) {
        if (breakpoints.isEmpty()) return -1;
        for (int i = index + (forward ? 1 : -1); i >= 0 && i < steps.size(); i += forward ? 1 : -1) {
            Step step = steps.get(i);
            if (breakpoints.contains(key(step.file(), step.line()))) return i;
        }
        return -1;
    }

    private static int clamp(List<Step> steps, int index) {
        return Math.max(0, Math.min(steps.size() - 1, index));
    }
}
