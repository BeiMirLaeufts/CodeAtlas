package codeatlas.model;

import codeatlas.model.GraphSpec.Edge;
import codeatlas.model.GraphSpec.Mode;
import codeatlas.model.GraphSpec.Pos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Bäume und binäre Suchbäume für den Baum-Editor: Prüfung, Layout und Bearbeitung ohne Oberfläche.
 * Im Textformat sind Baumkanten gerichtet (Eltern → Kind) und stehen in Kindreihenfolge; im Suchbaum
 * kommt erst das linke, dann das rechte Kind, ein fehlendes linkes Kind vor einem rechten wird als
 * Kante {@code P -} notiert.
 */
public final class Trees {
    private Trees() {}

    /** Kennzahlen für die Infozeile. Höhe = Kanten von der Wurzel bis zum tiefsten Blatt. */
    public record Shape(int nodes, int height, int leaves) {
        public String describe() {
            if (nodes == 0) return "Leerer Baum";
            return nodes + (nodes == 1 ? " Knoten" : " Knoten") + " · Höhe " + height + " (" + (height + 1)
                    + (height == 0 ? " Ebene" : " Ebenen") + ") · " + leaves + (leaves == 1 ? " Blatt" : " Blätter");
        }
    }

    // ---- Prüfung ------------------------------------------------------------------------

    /** Verständliche Meldung, warum die Kanten keinen (Such-)Baum bilden, sonst null. */
    public static String problem(List<String> nodes, List<Edge> edges, String start, Mode mode) {
        var parent = new HashMap<String, String>();
        var children = new LinkedHashMap<String, List<String>>();
        for (String node : nodes) children.put(node, new ArrayList<>());
        for (Edge edge : edges) {
            if (GraphSpec.PLACEHOLDER.equals(edge.to())) continue;
            String earlier = parent.putIfAbsent(edge.to(), edge.from());
            if (earlier != null) {
                return "Knoten " + edge.to() + " hat zwei Eltern: " + earlier + " und " + edge.from()
                        + ". In einem Baum hat jeder Knoten höchstens einen Elternknoten.";
            }
            children.get(edge.from()).add(edge.to());
        }
        for (String node : nodes) {
            var chain = new ArrayList<String>();
            String current = node;
            while (current != null && !chain.contains(current)) {
                chain.add(current);
                current = parent.get(current);
            }
            if (current != null) {
                var cycle = new ArrayList<>(chain.subList(chain.indexOf(current), chain.size()));
                Collections.reverse(cycle);
                cycle.add(cycle.getFirst());
                return "Zyklus " + String.join(" → ", cycle) + ". Ein Baum enthält keine Kreise.";
            }
        }
        if (parent.containsKey(start)) {
            return "Die Wurzel " + start + " hat einen Elternknoten (" + parent.get(start)
                    + "). Wähle den obersten Knoten als Startknoten.";
        }
        var reached = new LinkedHashSet<String>();
        collect(start, children, reached);
        if (reached.size() < nodes.size()) {
            var missing = nodes.stream().filter(node -> !reached.contains(node)).toList();
            return "Der Baum ist nicht zusammenhängend: " + String.join(", ", missing)
                    + (missing.size() == 1 ? " hängt" : " hängen") + " nicht an der Wurzel " + start + ".";
        }
        if (mode == Mode.BST) return bstProblem(nodes, edges, start);
        return null;
    }

    private static void collect(String node, Map<String, List<String>> children, java.util.Set<String> reached) {
        if (!reached.add(node)) return;
        for (String child : children.get(node)) collect(child, children, reached);
    }

    private static String bstProblem(List<String> nodes, List<Edge> edges, String start) {
        for (String node : nodes) {
            if (!node.matches("0|[1-9]\\d{0,8}")) {
                return "Im binären Suchbaum müssen alle Knoten ganze Zahlen von 0 bis 999999999 ohne führende Nullen sein: "
                        + node;
            }
        }
        var sides = new HashMap<String, Integer[]>();
        for (String node : nodes) {
            var out = edges.stream().filter(edge -> edge.from().equals(node)).map(Edge::to).toList();
            if (out.size() > 2) return "Knoten " + node + " hat mehr als zwei Kinder; im Binärbaum sind es höchstens zwei.";
            if (out.contains(GraphSpec.PLACEHOLDER)
                    && (out.size() != 2 || !out.getFirst().equals(GraphSpec.PLACEHOLDER))) {
                return "Der Platzhalter - steht nur vor einem rechten Kind (Knoten " + node + ").";
            }
            Integer left = out.isEmpty() || out.getFirst().equals(GraphSpec.PLACEHOLDER) ? null : Integer.valueOf(out.getFirst());
            Integer right = out.size() == 2 ? Integer.valueOf(out.get(1)) : null;
            sides.put(node, new Integer[] {left, right});
        }
        return order(Integer.valueOf(start), sides, null, null);
    }

    private static String order(Integer node, Map<String, Integer[]> sides, Integer low, Integer high) {
        if (node == null) return null;
        if (low != null && node <= low) return "Suchbaum-Regel verletzt: " + node + " steht rechts unter " + low
                + ", muss aber größer sein.";
        if (high != null && node >= high) return "Suchbaum-Regel verletzt: " + node + " steht links unter " + high
                + ", muss aber kleiner sein.";
        Integer[] side = sides.get(node.toString());
        String problem = order(side[0], sides, low, node);
        return problem != null ? problem : order(side[1], sides, node, high);
    }

    // ---- Layout -------------------------------------------------------------------------

    /**
     * Ebenen-Layout: Blätter (und Platzhalter für fehlende Kinder) bekommen nebeneinander eigene Spalten,
     * jeder Elternknoten steht mittig über seinem ersten und letzten Kind. Teilbäume überlappen daher nie.
     * children liefert die Kinder; null steht für einen Platzhalter.
     */
    public static Map<String, Pos> layout(String root, Function<String, List<String>> children) {
        var column = new LinkedHashMap<String, Double>();
        var depth = new HashMap<String, Integer>();
        double[] next = {0};
        int[] deepest = {0};
        place(root, 0, children, column, depth, next, deepest);
        var result = new LinkedHashMap<String, Pos>();
        double columns = Math.max(1, next[0]);
        for (var entry : column.entrySet()) {
            int level = depth.get(entry.getKey());
            double x = 0.06 + 0.88 * (entry.getValue() + 0.5) / columns;
            double y = deepest[0] == 0 ? 0.12 : 0.1 + 0.8 * level / deepest[0];
            result.put(entry.getKey(), new Pos(x, y));
        }
        return result;
    }

    private static double place(String node, int level, Function<String, List<String>> children,
                                Map<String, Double> column, Map<String, Integer> depth, double[] next, int[] deepest) {
        if (node == null) return next[0]++;
        deepest[0] = Math.max(deepest[0], level);
        depth.put(node, level);
        var kids = children.apply(node);
        double x;
        if (kids.isEmpty()) {
            x = next[0]++;
        } else {
            double first = 0;
            double last = 0;
            for (int i = 0; i < kids.size(); i++) {
                double child = place(kids.get(i), level + 1, children, column, depth, next, deepest);
                if (i == 0) first = child;
                last = child;
            }
            x = (first + last) / 2;
        }
        column.put(node, x);
        return x;
    }

    // ---- Allgemeiner Baum ---------------------------------------------------------------

    /** Veränderbarer Baum mit geordneten Kindern (DFS besucht sie in dieser Reihenfolge). */
    public static final class Tree {
        private String root;
        private final Map<String, List<String>> children = new LinkedHashMap<>();

        public Tree() {}

        /** Übernimmt einen Graphen; wirft eine verständliche Meldung, wenn er kein Baum ist. */
        public static Tree of(GraphSpec spec) {
            var edges = spec.directed() ? spec.treeEdges() : orient(spec);
            String problem = problem(spec.nodes(), edges, spec.start(), Mode.TREE);
            if (problem != null) throw new IllegalArgumentException(problem);
            var tree = new Tree();
            tree.root = spec.start();
            for (String node : spec.nodes()) tree.children.put(node, new ArrayList<>());
            for (Edge edge : edges) {
                if (!GraphSpec.PLACEHOLDER.equals(edge.to())) tree.children.get(edge.from()).add(edge.to());
            }
            return tree;
        }

        /** Ungerichtete Kanten von der Wurzel weg ausrichten; ein Kreis fällt dabei auf. */
        private static List<Edge> orient(GraphSpec spec) {
            var result = new ArrayList<Edge>();
            var seen = new LinkedHashSet<String>(List.of(spec.start()));
            var used = new java.util.HashSet<Edge>();
            var queue = new java.util.ArrayDeque<String>(List.of(spec.start()));
            while (!queue.isEmpty()) {
                String node = queue.remove();
                for (Edge edge : spec.treeEdges()) {
                    if (used.contains(edge) || !edge.from().equals(node) && !edge.to().equals(node)) continue;
                    used.add(edge);
                    String other = edge.from().equals(node) ? edge.to() : edge.from();
                    if (!seen.add(other)) {
                        throw new IllegalArgumentException("Zyklus über die Kante " + edge.from() + "–" + edge.to()
                                + ". Ein Baum enthält keine Kreise.");
                    }
                    result.add(new Edge(node, other));
                    queue.add(other);
                }
            }
            return result;
        }

        public String root() {
            return root;
        }

        public boolean isEmpty() {
            return root == null;
        }

        public List<String> children(String node) {
            return List.copyOf(children.getOrDefault(node, List.of()));
        }

        public String parent(String node) {
            for (var entry : children.entrySet()) {
                if (entry.getValue().contains(node)) return entry.getKey();
            }
            return null;
        }

        public boolean contains(String node) {
            return children.containsKey(node);
        }

        /** Knoten in Preorder (Wurzel, dann Kinder von links nach rechts). */
        public List<String> nodes() {
            var result = new ArrayList<String>();
            if (root != null) preorder(root, result);
            return result;
        }

        private void preorder(String node, List<String> result) {
            result.add(node);
            for (String child : children.get(node)) preorder(child, result);
        }

        public int depth(String node) {
            int depth = 0;
            for (String current = parent(node); current != null; current = parent(current)) depth++;
            return depth;
        }

        public Shape shape() {
            if (root == null) return new Shape(0, -1, 0);
            int height = 0;
            int leaves = 0;
            for (String node : nodes()) {
                height = Math.max(height, depth(node));
                if (children.get(node).isEmpty()) leaves++;
            }
            return new Shape(children.size(), height, leaves);
        }

        /** Freier Name wie im Graph-Editor: A … Z, danach K27 … */
        public String nextName() {
            for (char letter = 'A'; letter <= 'Z'; letter++) {
                if (!children.containsKey(String.valueOf(letter))) return String.valueOf(letter);
            }
            int number = children.size() + 1;
            while (children.containsKey("K" + number)) number++;
            return "K" + number;
        }

        /** Hängt ein neues Kind an (bei leerem Baum entsteht die Wurzel) und liefert seinen Namen. */
        public String addChild(String parent) {
            if (children.size() >= GraphSpec.MAX_NODES) {
                throw new IllegalArgumentException("Es sind höchstens " + GraphSpec.MAX_NODES + " Knoten möglich.");
            }
            String name = nextName();
            if (root == null) {
                root = name;
            } else {
                if (!children.containsKey(Objects.requireNonNull(parent, "Zuerst einen Elternknoten auswählen."))) {
                    throw new IllegalArgumentException("Unbekannter Knoten: " + parent);
                }
                children.get(parent).add(name);
            }
            children.put(name, new ArrayList<>());
            return name;
        }

        /** Löscht den Knoten mit allen Nachfahren; liefert die Zahl der gelöschten Knoten. */
        public int removeSubtree(String node) {
            if (!children.containsKey(node)) return 0;
            var gone = new ArrayList<String>();
            preorder(node, gone);
            String parent = parent(node);
            if (parent != null) children.get(parent).remove(node);
            for (String removed : gone) children.remove(removed);
            if (node.equals(root)) root = null;
            return gone.size();
        }

        public void rename(String old, String name) {
            name = name.strip();
            if (old.equals(name)) return;
            if (!children.containsKey(old)) throw new IllegalArgumentException("Unbekannter Knoten: " + old);
            if (!name.matches("[A-Za-z0-9_]{1,12}")) {
                throw new IllegalArgumentException("Knotenname ungültig (1 bis 12 Buchstaben, Ziffern oder _): " + name);
            }
            if (children.containsKey(name)) throw new IllegalArgumentException("Der Name " + name + " ist schon vergeben.");
            var renamed = new LinkedHashMap<String, List<String>>();
            for (var entry : children.entrySet()) {
                var kids = new ArrayList<String>();
                for (String kid : entry.getValue()) kids.add(kid.equals(old) ? name : kid);
                renamed.put(entry.getKey().equals(old) ? name : entry.getKey(), kids);
            }
            children.clear();
            children.putAll(renamed);
            if (root.equals(old)) root = name;
        }

        /** Verschiebt ein Kind unter seinen Geschwistern (-1 nach links, +1 nach rechts); false am Rand. */
        public boolean moveChild(String node, int delta) {
            String parent = parent(node);
            if (parent == null) return false;
            var siblings = children.get(parent);
            int from = siblings.indexOf(node);
            int to = from + delta;
            if (to < 0 || to >= siblings.size()) return false;
            Collections.swap(siblings, from, to);
            return true;
        }

        /** Macht node zur Wurzel; die Kanten auf dem Weg zur alten Wurzel drehen sich um. */
        public void makeRoot(String node) {
            if (!children.containsKey(node)) throw new IllegalArgumentException("Unbekannter Knoten: " + node);
            var path = new ArrayList<String>();
            for (String current = node; current != null; current = parent(current)) path.add(current);
            for (int i = path.size() - 1; i > 0; i--) {
                String upper = path.get(i);
                String lower = path.get(i - 1);
                children.get(upper).remove(lower);
                children.get(lower).add(upper);
            }
            root = node;
        }

        public Map<String, Pos> layout() {
            return root == null ? Map.of() : Trees.layout(root, children::get);
        }

        /** Testgraph im Baum-Modus mit frischem Layout; wirft bei leerem Baum. */
        public GraphSpec toSpec() {
            if (root == null) throw new IllegalArgumentException("Der Baum braucht mindestens einen Knoten.");
            var edges = new ArrayList<Edge>();
            for (String node : nodes()) {
                for (String child : children.get(node)) edges.add(new Edge(node, child));
            }
            return new GraphSpec(nodes(), edges, root, true, layout(), Mode.TREE);
        }
    }

    // ---- Binärer Suchbaum ---------------------------------------------------------------

    /** Ergebnis einer Suche: besuchter Pfad von der Wurzel und ob der Wert gefunden wurde. */
    public record Search(List<Integer> path, boolean found) {}

    /** Veränderbarer binärer Suchbaum; merkt sich die Reihenfolge der Eingaben für den Java-Code. */
    public static final class Bst {
        private Integer root;
        private final Map<Integer, Integer> left = new HashMap<>();
        private final Map<Integer, Integer> right = new HashMap<>();
        private final List<Integer> inserted = new ArrayList<>();

        public static Bst of(GraphSpec spec) {
            String problem = problem(spec.nodes(), spec.treeEdges(), spec.start(), Mode.BST);
            if (problem != null) throw new IllegalArgumentException(problem);
            var bst = new Bst();
            bst.root = Integer.valueOf(spec.start());
            for (String node : spec.nodes()) {
                var out = spec.treeEdges().stream().filter(edge -> edge.from().equals(node)).map(Edge::to).toList();
                int value = Integer.parseInt(node);
                if (!out.isEmpty() && !out.getFirst().equals(GraphSpec.PLACEHOLDER)) {
                    bst.left.put(value, Integer.valueOf(out.getFirst()));
                }
                if (out.size() == 2) bst.right.put(value, Integer.valueOf(out.get(1)));
            }
            bst.inserted.addAll(bst.preorder());
            return bst;
        }

        public Integer root() {
            return root;
        }

        public Integer left(int node) {
            return left.get(node);
        }

        public Integer right(int node) {
            return right.get(node);
        }

        public boolean isEmpty() {
            return root == null;
        }

        public int size() {
            return preorder().size();
        }

        public boolean contains(int value) {
            return search(value).found();
        }

        public List<Integer> preorder() {
            var result = new ArrayList<Integer>();
            preorder(root, result);
            return result;
        }

        private void preorder(Integer node, List<Integer> result) {
            if (node == null) return;
            result.add(node);
            preorder(left.get(node), result);
            preorder(right.get(node), result);
        }

        public List<Integer> inorder() {
            var result = new ArrayList<Integer>();
            inorder(root, result);
            return result;
        }

        private void inorder(Integer node, List<Integer> result) {
            if (node == null) return;
            inorder(left.get(node), result);
            result.add(node);
            inorder(right.get(node), result);
        }

        /** Sucht nach der BST-Regel: kleiner → links, größer → rechts. */
        public Search search(int value) {
            var path = new ArrayList<Integer>();
            Integer current = root;
            while (current != null) {
                path.add(current);
                if (value == current) return new Search(path, true);
                current = value < current ? left.get(current) : right.get(current);
            }
            return new Search(path, false);
        }

        /** Fügt ein und liefert den Suchpfad bis zum neuen Knoten. Duplikate werden abgelehnt. */
        public List<Integer> insert(int value) {
            if (value < 0) {
                throw new IllegalArgumentException("Negative Zahlen wie " + value + " sind im Baum-Editor nicht möglich "
                        + "(Knotennamen bestehen nur aus Ziffern). Bitte Zahlen ab 0 verwenden.");
            }
            if (value > 999_999_999) throw new IllegalArgumentException("Zahl zu groß: " + value);
            var search = search(value);
            if (search.found()) {
                throw new IllegalArgumentException("Der Wert " + value + " ist schon im Baum. "
                        + "Ein Suchbaum enthält jeden Wert nur einmal.");
            }
            if (size() >= GraphSpec.MAX_NODES) {
                throw new IllegalArgumentException("Es sind höchstens " + GraphSpec.MAX_NODES + " Knoten möglich.");
            }
            pendingNode = null;
            var path = new ArrayList<>(search.path());
            if (path.isEmpty()) {
                root = value;
            } else {
                int parent = path.getLast();
                (value < parent ? left : right).put(parent, value);
            }
            path.add(value);
            inserted.add(value);
            return path;
        }

        /** Löscht einen Wert und erklärt, welcher der drei Fälle vorlag. */
        public String delete(int value) {
            Integer parent = null;
            Integer current = root;
            while (current != null && current != value) {
                parent = current;
                current = value < current ? left.get(current) : right.get(current);
            }
            if (current == null) throw new IllegalArgumentException("Der Wert " + value + " ist nicht im Baum.");
            pendingNode = null;
            Integer l = left.get(value);
            Integer r = right.get(value);
            String explanation;
            if (l == null && r == null) {
                replace(parent, value, null);
                explanation = value + " war ein Blatt und wurde einfach entfernt.";
            } else if (l == null || r == null) {
                Integer child = l != null ? l : r;
                replace(parent, value, child);
                explanation = value + " hatte nur ein Kind (" + child + "); dieses rückt an seine Stelle"
                        + (parent == null ? " und ist jetzt die Wurzel." : ".");
            } else {
                Integer successorParent = value;
                Integer successor = r;
                while (left.get(successor) != null) {
                    successorParent = successor;
                    successor = left.get(successor);
                }
                // Nachfolger aus seiner alten Position lösen (er hat höchstens ein rechtes Kind).
                Integer successorRight = right.get(successor);
                if (successorParent.equals(value)) {
                    putOrRemove(right, value, successorRight);
                } else {
                    putOrRemove(left, successorParent, successorRight);
                }
                right.remove(successor);
                left.remove(successor);
                putOrRemove(left, successor, left.get(value));
                putOrRemove(right, successor, right.get(value));
                left.remove(value);
                right.remove(value);
                replace(parent, value, successor);
                explanation = value + " hatte zwei Kinder. Der In-Order-Nachfolger " + successor
                        + " (kleinster Wert im rechten Teilbaum) übernimmt seinen Platz.";
            }
            left.remove(value);
            right.remove(value);
            inserted.remove(Integer.valueOf(value));
            return explanation;
        }

        private void replace(Integer parent, int old, Integer child) {
            if (parent == null) {
                root = child;
            } else if (Objects.equals(left.get(parent), old)) {
                putOrRemove(left, parent, child);
            } else {
                putOrRemove(right, parent, child);
            }
        }

        private static void putOrRemove(Map<Integer, Integer> map, Integer key, Integer value) {
            if (value == null) map.remove(key);
            else map.put(key, value);
        }

        public void clear() {
            pendingNode = null;
            root = null;
            left.clear();
            right.clear();
            inserted.clear();
        }

        /** Höhe in Kanten; leer = -1. */
        public int height() {
            return height(root);
        }

        private int height(Integer node) {
            return node == null ? -1 : 1 + Math.max(height(left.get(node)), height(right.get(node)));
        }

        public Shape shape() {
            int leaves = 0;
            for (int node : preorder()) {
                if (left.get(node) == null && right.get(node) == null) leaves++;
            }
            return new Shape(size(), height(), leaves);
        }

        /** Tiefster Knoten, an dem die AVL-Bedingung (Höhen der Teilbäume unterscheiden sich um höchstens 1) verletzt ist; sonst null. */
        public Integer avlViolation() {
            Integer[] found = {null};
            avl(root, found);
            return found[0];
        }

        private int avl(Integer node, Integer[] found) {
            if (node == null) return -1;
            int l = avl(left.get(node), found);
            int r = avl(right.get(node), found);
            if (found[0] == null && Math.abs(l - r) > 1) found[0] = node;
            return 1 + Math.max(l, r);
        }

        /** Balancefaktor = Höhe des linken minus Höhe des rechten Teilbaums (AVL: −1, 0 oder +1). */
        public int balance(int node) {
            return height(left.get(node)) - height(right.get(node));
        }

        /** Balancefaktoren aller Knoten (für die Anzeige). */
        public Map<Integer, Integer> balances() {
            var result = new java.util.LinkedHashMap<Integer, Integer>();
            for (int node : preorder()) result.put(node, balance(node));
            return result;
        }

        private Integer parentOf(int node) {
            for (var e : left.entrySet()) if (e.getValue() == node) return e.getKey();
            for (var e : right.entrySet()) if (e.getValue() == node) return e.getKey();
            return null;
        }

        /** Linksrotation um x: das rechte Kind y wird zur Wurzel des Teilbaums, x sein linkes Kind. */
        public void rotateLeft(int x) {
            Integer y = right.get(x);
            if (y == null) throw new IllegalArgumentException("Linksrotation um " + x + " braucht ein rechtes Kind.");
            Integer parent = parentOf(x);
            putOrRemove(right, x, left.get(y));
            left.put(y, x);
            replace(parent, x, y);
        }

        /** Rechtsrotation um x: das linke Kind y wird zur Wurzel des Teilbaums, x sein rechtes Kind. */
        public void rotateRight(int x) {
            Integer y = left.get(x);
            if (y == null) throw new IllegalArgumentException("Rechtsrotation um " + x + " braucht ein linkes Kind.");
            Integer parent = parentOf(x);
            putOrRemove(left, x, right.get(y));
            right.put(y, x);
            replace(parent, x, y);
        }

        /** Art der nötigen AVL-Rotation. */
        public enum Rotation {
            LINKS("Linksrotation"), RECHTS("Rechtsrotation"),
            LINKS_RECHTS("Links-Rechts-Rotation"), RECHTS_LINKS("Rechts-Links-Rotation");

            public final String title;

            Rotation(String title) {
                this.title = title;
            }
        }

        /** Ein ausgeführter Rotationsschritt: Fall, Knoten mit verletzter Bedingung, um welchen Knoten gedreht wurde, Erklärung. */
        public record AvlStep(Rotation kind, int unbalanced, int pivot, boolean firstHalf, String explanation) {}

        /** Welche Rotation am tiefsten unausgeglichenen Knoten nötig ist (null: AVL-Bedingung überall erfüllt). */
        public Rotation plannedRotation() {
            if (pendingNode != null) return pendingKind;
            Integer n = avlViolation();
            if (n == null) return null;
            if (balance(n) > 1) return balance(left.get(n)) >= 0 ? Rotation.RECHTS : Rotation.LINKS_RECHTS;
            return balance(right.get(n)) <= 0 ? Rotation.LINKS : Rotation.RECHTS_LINKS;
        }

        /** Erklärt die anstehende Rotation, ohne den Baum zu ändern (null: nichts zu tun). */
        public String plannedText() {
            Rotation kind = plannedRotation();
            if (kind == null) return null;
            if (pendingNode != null) {
                return "Teil 2 der Doppelrotation: " + kind.title + " um " + pendingNode + " (Balancefaktor "
                        + (balance(pendingNode) > 0 ? "+" : "") + balance(pendingNode) + ").";
            }
            int n = avlViolation();
            int bf = balance(n);
            String side = bf > 1 ? "links" : "rechts";
            String text = "Knoten " + n + " hat Balancefaktor " + (bf > 0 ? "+" : "") + bf + ": Sein " + side
                    + "er Teilbaum ist um " + Math.abs(bf) + " höher. ";
            return text + switch (kind) {
                case RECHTS -> "Das Übergewicht liegt außen links (Links-Links-Fall) → Rechtsrotation um " + n + ".";
                case LINKS -> "Das Übergewicht liegt außen rechts (Rechts-Rechts-Fall) → Linksrotation um " + n + ".";
                case LINKS_RECHTS -> "Das Übergewicht liegt innen (Links-Rechts-Fall: linkes Kind " + left.get(n)
                        + " ist rechtslastig) → Doppelrotation: erst Linksrotation um " + left.get(n) + ", dann Rechtsrotation um " + n + ".";
                case RECHTS_LINKS -> "Das Übergewicht liegt innen (Rechts-Links-Fall: rechtes Kind " + right.get(n)
                        + " ist linkslastig) → Doppelrotation: erst Rechtsrotation um " + right.get(n) + ", dann Linksrotation um " + n + ".";
            };
        }

        /**
         * Führt genau eine Einzelrotation aus (bei Doppelrotationen zuerst die innere). Liefert den Schritt oder null,
         * wenn der Baum bereits AVL-ausgeglichen ist. Die Suchbaum-Eigenschaft bleibt immer erhalten.
         */
        public AvlStep rotateStep() {
            Rotation kind = plannedRotation();
            if (kind == null) return null;
            if (pendingNode != null) {
                int n = pendingNode;
                pendingNode = null;
                pendingKind = null;
                int y = kind == Rotation.RECHTS ? left.get(n) : right.get(n);
                if (kind == Rotation.RECHTS) rotateRight(n);
                else rotateLeft(n);
                return new AvlStep(kind, n, n, false, "Teil 2: " + kind.title + " um " + n + " – " + y
                        + " steigt an die Spitze des Teilbaums, " + n + " wird sein " + (kind == Rotation.RECHTS ? "rechtes" : "linkes") + " Kind.");
            }
            int n = avlViolation();
            return switch (kind) {
                case RECHTS -> {
                    int y = left.get(n);
                    rotateRight(n);
                    yield new AvlStep(kind, n, n, false, "Rechtsrotation um " + n + ": " + y + " steigt auf, " + n
                            + " wird sein rechtes Kind; der rechte Teilbaum von " + y + " wandert als linker Teilbaum zu " + n + ".");
                }
                case LINKS -> {
                    int y = right.get(n);
                    rotateLeft(n);
                    yield new AvlStep(kind, n, n, false, "Linksrotation um " + n + ": " + y + " steigt auf, " + n
                            + " wird sein linkes Kind; der linke Teilbaum von " + y + " wandert als rechter Teilbaum zu " + n + ".");
                }
                case LINKS_RECHTS -> {
                    int c = left.get(n);
                    int g = right.get(c);
                    rotateLeft(c);
                    pendingNode = n;
                    pendingKind = Rotation.RECHTS;
                    yield new AvlStep(kind, n, c, true, "Links-Rechts-Fall, Teil 1: Linksrotation um " + c + " – " + g
                            + " steigt auf. Jetzt liegt das Übergewicht außen links; als Nächstes folgt die Rechtsrotation um " + n + ".");
                }
                case RECHTS_LINKS -> {
                    int c = right.get(n);
                    int g = left.get(c);
                    rotateRight(c);
                    pendingNode = n;
                    pendingKind = Rotation.LINKS;
                    yield new AvlStep(kind, n, c, true, "Rechts-Links-Fall, Teil 1: Rechtsrotation um " + c + " – " + g
                            + " steigt auf. Jetzt liegt das Übergewicht außen rechts; als Nächstes folgt die Linksrotation um " + n + ".");
                }
            };
        }

        /** Zweite Hälfte einer begonnenen Doppelrotation (sonst null). */
        private Integer pendingNode;
        private Rotation pendingKind;

        /** Rotiert, bis die AVL-Bedingung überall gilt; liefert alle Schritte. */
        public List<AvlStep> rebalance() {
            var steps = new ArrayList<AvlStep>();
            for (AvlStep s = rotateStep(); s != null; s = rotateStep()) {
                steps.add(s);
                if (steps.size() > 4 * GraphSpec.MAX_NODES + 8) throw new IllegalStateException("AVL-Ausgleich endet nicht");
            }
            return steps;
        }

        /** Einfügen als AVL-Baum: einfügen und sofort ausgleichen. */
        public List<AvlStep> insertAvl(int value) {
            insert(value);
            return rebalance();
        }

        /** Löschen als AVL-Baum: löschen und sofort ausgleichen. */
        public List<AvlStep> deleteAvl(int value) {
            delete(value);
            return rebalance();
        }

        public String balanceText() {
            if (root == null) return "";
            Integer violation = avlViolation();
            return violation == null ? "ausgeglichen? ja, AVL-Bedingung erfüllt"
                    : "ausgeglichen? nein, AVL-Bedingung verletzt an Knoten " + violation;
        }

        /**
         * Werte in einer Einfügereihenfolge, die genau diesen Baum ergibt: die Reihenfolge der Eingaben,
         * solange sie ihn noch erzeugt (nach dem Löschen eines Knotens mit zwei Kindern nicht immer), sonst Preorder.
         */
        public List<Integer> insertionOrder() {
            var rebuilt = new Bst();
            for (int value : inserted) rebuilt.insert(value);
            boolean same = rebuilt.preorder().equals(preorder()) && rebuilt.inorder().equals(inorder())
                    && rebuilt.left.equals(left) && rebuilt.right.equals(right);
            return List.copyOf(same ? inserted : preorder());
        }

        public Map<String, Pos> layout() {
            if (root == null) return Map.of();
            return Trees.layout(root.toString(), node -> {
                int value = Integer.parseInt(node);
                Integer l = left.get(value);
                Integer r = right.get(value);
                if (l == null && r == null) return List.of();
                var kids = new ArrayList<String>();
                kids.add(l == null ? null : l.toString());
                kids.add(r == null ? null : r.toString());
                return kids;
            });
        }

        /** Testgraph im BST-Modus: erst linkes, dann rechtes Kind; fehlendes linkes Kind als Platzhalter. */
        public GraphSpec toSpec() {
            if (root == null) throw new IllegalArgumentException("Der Suchbaum ist leer. Bitte Zahlen einfügen.");
            var edges = new ArrayList<Edge>();
            for (int node : preorder()) {
                Integer l = left.get(node);
                Integer r = right.get(node);
                if (l != null) edges.add(new Edge(Integer.toString(node), l.toString()));
                else if (r != null) edges.add(new Edge(Integer.toString(node), GraphSpec.PLACEHOLDER));
                if (r != null) edges.add(new Edge(Integer.toString(node), r.toString()));
            }
            return new GraphSpec(preorder().stream().map(String::valueOf).toList(), edges, root.toString(), true,
                    layout(), Mode.BST);
        }

        /** Beispielprogramm mit eigener Klasse Knoten, das die Werte in derselben Reihenfolge einfügt. */
        public String javaCode() {
            var values = insertionOrder();
            var list = String.join(", ", values.stream().map(String::valueOf).toList());
            return """
                    // Binärer Suchbaum, im Baum-Editor gebaut.
                    // Die Werte werden in derselben Reihenfolge eingefügt wie im Editor.
                    // Tipp: Schritt für Schritt ausführen und in der Strukturansicht und im Aufrufbaum
                    // zusehen, wie einfuegen rekursiv den Platz für jeden neuen Wert sucht.

                    public class Main {
                        static Knoten einfuegen(Knoten knoten, int wert) {
                            if (knoten == null) {
                                return new Knoten(wert);          // freier Platz gefunden
                            }
                            if (wert < knoten.wert) {
                                knoten.links = einfuegen(knoten.links, wert);    // kleiner: nach links
                            } else if (wert > knoten.wert) {
                                knoten.rechts = einfuegen(knoten.rechts, wert);  // größer: nach rechts
                            }
                            return knoten;
                        }

                        static void inorder(Knoten knoten) {
                            if (knoten == null) {
                                return;
                            }
                            inorder(knoten.links);
                            System.out.print(knoten.wert + " ");
                            inorder(knoten.rechts);
                        }

                        public static void main(String[] args) {
                            int[] werte = {%s};
                            Knoten wurzel = null;
                            for (int wert : werte) {
                                wurzel = einfuegen(wurzel, wert);
                            }
                            inorder(wurzel);   // gibt die Werte sortiert aus
                            System.out.println();
                        }
                    }

                    class Knoten {
                        int wert;
                        Knoten links, rechts;

                        Knoten(int wert) {
                            this.wert = wert;
                        }
                    }
                    """.formatted(list);
        }
    }
}
