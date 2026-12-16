package codeatlas.ui;

import codeatlas.model.Trace.Frame;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Rebuilds the tree of recursive calls from the recorded steps up to a given step.
 * A call appears when the call stack grows and is marked as returned when it shrinks again.
 * Only methods that call themselves (directly or indirectly) are part of the tree.
 */
final class CallTree {
    static final class Node {
        final String method;
        final String label;
        final String key;
        final Node parent;
        final List<Node> children = new ArrayList<>();
        boolean returned;
        boolean justReturned;
        boolean running;

        Node(String method, String label, String key, Node parent) {
            this.method = method;
            this.label = label;
            this.key = key;
            this.parent = parent;
        }
    }

    final List<Node> roots = new ArrayList<>();
    /** Innermost running call last. */
    final List<Node> active = new ArrayList<>();
    /** One sentence about what just happened, or an empty text. */
    String event = "";
    int calls;
    int depth;

    /** Names of the methods that appear more than once in one call stack during the whole run. */
    static Set<String> recursiveMethods(List<Step> steps) {
        Set<String> found = new LinkedHashSet<>();
        for (Step step : steps) {
            Set<String> seen = new LinkedHashSet<>();
            for (Frame frame : step.frames()) {
                if (!seen.add(frame.method())) {
                    found.add(frame.method());
                }
            }
        }
        return found;
    }

    static CallTree build(List<Step> steps, int index) {
        var tree = new CallTree();
        Set<String> recursive = recursiveMethods(steps);
        if (recursive.isEmpty() || steps.isEmpty()) {
            return tree;
        }
        List<Node> stack = new ArrayList<>();
        List<Node> lastPopped = List.of();
        int lastGrowth = 0;
        for (int i = 0; i <= Math.min(index, steps.size() - 1); i++) {
            List<Frame> chain = new ArrayList<>();
            List<Frame> frames = steps.get(i).frames();
            for (int f = frames.size() - 1; f >= 0; f--) {
                if (recursive.contains(frames.get(f).method())) {
                    chain.add(frames.get(f));
                }
            }
            int common = 0;
            while (common < chain.size() && common < stack.size()
                    && stack.get(common).key.equals(key(chain.get(common)))) {
                common++;
            }
            lastPopped = new ArrayList<>(stack.subList(common, stack.size()));
            for (Node node : lastPopped) {
                node.returned = true;
            }
            stack.subList(common, stack.size()).clear();
            lastGrowth = chain.size() - common;
            for (int f = common; f < chain.size(); f++) {
                Node parent = stack.isEmpty() ? null : stack.getLast();
                Node node = new Node(chain.get(f).method(), label(chain.get(f)), key(chain.get(f)), parent);
                if (parent == null) {
                    tree.roots.add(node);
                } else {
                    parent.children.add(node);
                }
                tree.calls++;
                stack.add(node);
            }
            if (i == Math.min(index, steps.size() - 1)) {
                for (Node node : lastPopped) {
                    node.justReturned = true;
                }
            }
        }
        if (!stack.isEmpty()) {
            stack.getLast().running = true;
        }
        tree.active.addAll(stack);
        tree.depth = stack.size();
        if (!lastPopped.isEmpty()) {
            String back = stack.isEmpty() ? "zurück im Hauptprogramm" : "weiter in " + stack.getLast().label;
            tree.event = "Rücksprung: " + lastPopped.getFirst().label + " ist fertig, " + back + ".";
        } else if (lastGrowth > 0 && !stack.isEmpty()) {
            tree.event = "Neuer Aufruf: " + stack.getLast().label + " (Tiefe " + stack.size() + ").";
        }
        return tree;
    }

    /** Identifies a call by its arguments; arrays and collections count only by position, as their content changes. */
    static String key(Frame frame) {
        var values = new ArrayList<String>();
        for (Variable argument : frame.args()) {
            values.add(argument.collection() ? "#" : argument.value());
        }
        return frame.method() + "(" + String.join(", ", values) + ")";
    }

    static String label(Frame frame) {
        var values = new ArrayList<String>();
        for (Variable argument : frame.args()) {
            String value = argument.value();
            values.add(value.length() > 16 ? value.substring(0, 15) + "…" : value);
        }
        return frame.method() + "(" + String.join(", ", values) + ")";
    }

    int size() {
        int count = 0;
        var pending = new ArrayList<>(roots);
        while (!pending.isEmpty()) {
            Node node = pending.removeLast();
            count++;
            pending.addAll(node.children);
        }
        return count;
    }
}
