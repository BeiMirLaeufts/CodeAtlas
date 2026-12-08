package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace.HeapObject;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Result;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;
import codeatlas.trace.TraceRunner;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

/** Abnahmetests für Datenstrukturen (Maps, Gitter, Objekte, Bäume, Listen) und Rekursion. */
public class StructuresCheck {
    private static final GraphSpec GRAPH = GraphSpec.sample();

    public static void main(String[] args) throws Exception {
        sorting();
        objectsAndTrees();
        collections();
        recursion();
        panes();
        System.out.println("OK — Sortierung, binäre Suche, Baum, verkettete Liste, Maps, Gitter, Records, Text, "
                + "PriorityQueue, Objektverweise, Rekursion (Fibonacci, Hanoi, Mergesort), Strukturansicht.");
    }

    private static Result run(Examples example) {
        Result result = new TraceRunner().run(example.source(), "Main.java", GRAPH);
        check(result.message().endsWith("Schritte aufgezeichnet."), example + ": " + result.message());
        return result;
    }

    private static Result run(String source) {
        Result result = new TraceRunner().run(source, "Main.java", GRAPH);
        check(result.message().endsWith("Schritte aufgezeichnet."), result.message() + " " + result.output());
        return result;
    }

    private static void sorting() {
        for (Examples example : List.of(Examples.BUBBLE, Examples.SELECTION, Examples.INSERTION)) {
            Result result = run(example);
            check(result.output().strip().equals("[1, 2, 4, 5]"), example + ": " + result.output());
            check(result.steps().stream().anyMatch(step -> step.variable("zahlen") != null
                    && step.variable("zahlen").items().equals(List.of("5", "2", "4", "1"))), example + ": Start fehlt");
            check(result.steps().stream().anyMatch(step -> step.variable("zahlen") != null
                    && step.variable("zahlen").items().equals(List.of("1", "2", "4", "5"))), example + ": Ende fehlt");
        }
        Result search = run(Examples.BINARY_SEARCH);
        check(search.output().strip().equals("Gefunden an Position 5"), search.output());
        check(search.steps().stream().anyMatch(step -> step.variable("mitte") != null
                && step.variable("mitte").value().equals("3")), "mitte fehlt");
    }

    private static void objectsAndTrees() {
        Result tree = run(Examples.TREE);
        check(tree.output().strip().equals("Wurzel: 8"), tree.output());
        Step last = tree.steps().getLast();
        check(last.heap().size() == 6, "Baumknoten: " + last.heap().size());
        Variable root = last.variable("wurzel");
        check(root != null && root.kind() == Kind.OBJECT && root.ref() != 0, "wurzel ohne Objektnummer");
        HeapObject top = last.object(root.ref());
        check(top != null && top.simpleType().equals("Knoten"), "Wurzelobjekt fehlt");
        long left = top.fields().stream().filter(f -> f.name().equals("links")).findFirst().orElseThrow().ref();
        long right = top.fields().stream().filter(f -> f.name().equals("rechts")).findFirst().orElseThrow().ref();
        check(left != 0 && right != 0 && last.object(left).fields().get(0).value().equals("3")
                && last.object(right).fields().get(0).value().equals("10"), "Verweise links/rechts falsch");
        check(tree.steps().stream().anyMatch(step -> step.heap().size() == 1 && step.callStack().size() >= 2),
                "Wachstum des Baums nicht sichtbar");

        Result list = run(Examples.LINKED_LIST);
        check(list.output().strip().equals("Länge: 3"), list.output());
        Step end = list.steps().getLast();
        check(end.heap().size() == 3 && end.variable("kopf").ref() != 0, "Listenknoten fehlen");
        HeapObject head = end.object(end.variable("kopf").ref());
        check(head.fields().get(0).value().equals("\"Cem\"") && head.fields().get(1).ref() != 0, "Listenkopf falsch");

        // Static head, doubly linked list and enum field.
        Result custom = run("""
                public class Main {
                    enum Farbe { ROT, BLAU }
                    static class Glied {
                        Farbe farbe;
                        Glied next, prev;
                        Glied(Farbe farbe) { this.farbe = farbe; }
                    }
                    static Glied kopf;
                    public static void main(String[] args) {
                        kopf = new Glied(Farbe.ROT);
                        kopf.next = new Glied(Farbe.BLAU);
                        kopf.next.prev = kopf;
                        System.out.println(kopf.next.farbe);
                    }
                }
                """);
        Step done = custom.steps().getLast();
        check(done.heap().size() == 2 && done.statics().stream().anyMatch(v -> v.name().equals("kopf") && v.ref() != 0),
                "Statische Wurzel oder Objekte fehlen");
        check(done.heap().get(0).fields().stream().anyMatch(f -> f.name().equals("farbe") && f.value().equals("ROT")),
                "Enum-Feld falsch: " + done.heap());
    }

    private static void collections() {
        Result maps = run(Examples.MAPS);
        check(maps.output().strip().equals("{a=3, b=2, c=1} Punkt[x=2, y=5] CodeAtlas 1"), maps.output());
        Step last = maps.steps().getLast();
        Variable map = last.variable("zaehler");
        check(map.kind() == Kind.MAP && map.rows().equals(List.of(List.of("\"a\"", "3"), List.of("\"b\"", "2"),
                List.of("\"c\"", "1"))), "TreeMap: " + map);
        Variable grid = last.variable("gitter");
        check(grid.kind() == Kind.GRID && grid.rows().size() == 3 && grid.rows().get(2).equals(List.of("0", "2", "4", "6")),
                "Gitter: " + grid);
        Variable point = last.variable("p");
        check(point.kind() == Kind.OBJECT && point.value().equals("Punkt[x=2, y=5]")
                && last.object(point.ref()).record(), "Record: " + point);
        check(last.variable("text").kind() == Kind.TEXT
                && String.join("", last.variable("text").items()).equals("CodeAtlas"), "StringBuilder");
        check(last.variable("warten").kind() == Kind.PRIORITY
                && last.variable("warten").items().equals(List.of("1", "3", "9", "7")), "PriorityQueue");

        Result more = run("""
                import java.util.*;
                public class Main {
                    public static void main(String[] args) {
                        Map<String, Integer> hash = new HashMap<>();
                        hash.put("x", 1);
                        hash.put("y", 2);
                        Map<String, List<Integer>> linked = new LinkedHashMap<>();
                        linked.put("z", new ArrayList<>(List.of(1, 2)));
                        linked.put("a", new ArrayList<>());
                        Set<Integer> sorted = new TreeSet<>(List.of(5, 1, 3));
                        Deque<Integer> deque = new ArrayDeque<>();
                        deque.addFirst(1);
                        deque.addLast(2);
                        StringBuilder umlaut = new StringBuilder("Grüße");
                        String wort = "Hallo";
                        boolean[][] belegt = new boolean[2][2];
                        belegt[1][0] = true;
                        System.out.println(hash.size());
                    }
                }
                """);
        Step end = more.steps().getLast();
        check(end.variable("hash").kind() == Kind.MAP && end.variable("hash").rows().size() == 2, "HashMap");
        check(end.variable("linked").rows().get(0).get(0).equals("\"z\"")
                && end.variable("linked").rows().get(1).get(0).equals("\"a\""), "LinkedHashMap-Reihenfolge");
        check(end.variable("sorted").kind() == Kind.SET && end.variable("sorted").items().equals(List.of("1", "3", "5")),
                "TreeSet sortiert: " + end.variable("sorted"));
        check(end.variable("deque").items().equals(List.of("1", "2")), "ArrayDeque");
        check(String.join("", end.variable("umlaut").items()).equals("Grüße"), "StringBuilder mit Umlauten");
        check(end.variable("belegt").rows().get(1).equals(List.of("true", "false")), "boolean-Gitter");
    }

    private static void recursion() {
        Result fib = run(Examples.FIBONACCI);
        check(fib.output().strip().equals("fib(4) = 3"), fib.output());
        check(fib.steps().stream().mapToInt(step -> step.frames().size()).max().orElse(0) == 5, "Tiefe des Aufrufstapels");
        check(fib.steps().stream().anyMatch(step -> step.frames().size() == 4
                && step.frames().getFirst().args().get(0).value().equals("2")
                && step.frames().get(1).args().get(0).value().equals("3")), "Parameter je Aufruf");
        CallTree full = CallTree.build(fib.steps(), fib.steps().size() - 1);
        check(full.roots.size() == 1 && full.roots.getFirst().label.equals("fib(4)") && full.size() == 9,
                "Aufrufbaum Fibonacci: " + full.size());
        check(full.roots.getFirst().children.stream().map(n -> n.label).toList().equals(List.of("fib(3)", "fib(2)")),
                "Kinder von fib(4)");
        check(full.roots.getFirst().returned, "Rückkehr nicht erkannt");
        boolean returned = false;
        boolean running = false;
        for (int i = 0; i < fib.steps().size(); i++) {
            CallTree tree = CallTree.build(fib.steps(), i);
            returned |= tree.event.startsWith("Rücksprung");
            running |= tree.active.size() == fib.steps().get(i).frames().size() - 1 && tree.size() >= 1;
        }
        check(returned && running, "Rücksprung nicht sichtbar");

        Result hanoi = run(Examples.HANOI);
        check(hanoi.output().lines().toList().equals(List.of("Scheibe 1: A -> B", "Scheibe 2: A -> C",
                "Scheibe 1: B -> C", "3 Züge")), hanoi.output());
        check(CallTree.build(hanoi.steps(), hanoi.steps().size() - 1).size() == 7, "Aufrufbaum Hanoi");

        Result merge = run(Examples.MERGESORT);
        check(merge.output().strip().equals("[1, 2, 4, 5]"), merge.output());
        CallTree mergeTree = CallTree.build(merge.steps(), merge.steps().size() - 1);
        check(mergeTree.size() == 7 && mergeTree.roots.getFirst().label.startsWith("mergeSort("), "Aufrufbaum Mergesort");

        Result tree = run(Examples.TREE);
        check(CallTree.build(tree.steps(), tree.steps().size() - 1).size() > 6, "Aufrufbaum Baum-Einfügen");
        Result plain = run(Examples.BUBBLE);
        check(CallTree.build(plain.steps(), plain.steps().size() - 1).size() == 0, "Rekursion ohne Rekursion erkannt");
    }

    private static void panes() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Theme.apply();
            var pane = new StructuresPane();

            Result tree = run(Examples.TREE);
            show(pane, tree, tree.steps().size() - 1);
            check(pane.heapView().structures().contains("Baum · Knoten") && pane.heapView().objectCount() == 6,
                    "Baum nicht erkannt: " + pane.heapView().structures());
            check(texts(pane).stream().anyMatch(t -> t.startsWith("Rekursion · Aufrufbaum")), "Rekursionsbereich fehlt");

            Result list = run(Examples.LINKED_LIST);
            show(pane, list, list.steps().size() - 1);
            check(pane.heapView().structures().contains("Verkettete Liste · Element"), "Liste nicht erkannt");

            Result maps = run(Examples.MAPS);
            show(pane, maps, maps.steps().size() - 1);
            check(texts(pane).stream().anyMatch(t -> t.startsWith("zaehler")) && texts(pane).contains("Schlüssel")
                    && texts(pane).stream().anyMatch(t -> t.startsWith("gitter")) && pane.heapView().objectCount() == 1,
                    "Karten für Map/Gitter fehlen: " + texts(pane));

            Result fib = run(Examples.FIBONACCI);
            int middle = 0;
            for (int i = 0; i < fib.steps().size(); i++) {
                if (fib.steps().get(i).frames().size() == 4) {
                    middle = i;
                    break;
                }
            }
            show(pane, fib, middle);
            check(texts(pane).stream().anyMatch(t -> t.startsWith("Aufrufstapel")) && pane.callTree().active.size() == 3,
                    "Aufrufstapel: " + texts(pane));
            show(pane, fib, 0);
            check(pane.callTree().size() == 0, "Baum vor dem ersten Aufruf");
        });
    }

    private static void show(StructuresPane pane, Result result, int index) {
        pane.show(result.steps().get(index), index == 0 ? null : result.steps().get(index - 1), result.steps(), index);
    }

    private static List<String> texts(Container parent) {
        var found = new ArrayList<String>();
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel label && label.getText() != null) {
                found.add(label.getText());
            }
            if (child instanceof Container group) {
                found.addAll(texts(group));
            }
        }
        return found;
    }

    private static void check(boolean passed, String details) {
        if (!passed) {
            throw new AssertionError(details);
        }
    }
}
