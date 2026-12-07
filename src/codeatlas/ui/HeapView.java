package codeatlas.ui;

import codeatlas.model.Trace.Field;
import codeatlas.model.Trace.HeapObject;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Draws the objects of the student's own classes with their references.
 * Classes whose fields point to their own type are recognised automatically:
 * two or more such fields are drawn as a tree, a single one as a linked list.
 * Everything else is drawn as object cards with arrows from reference fields to their targets.
 */
final class HeapView extends JComponent {
    private static final Pattern BACK_FIELD = Pattern.compile("(?i)(prev.*|vorg.*|parent.*|eltern.*|zurueck.*|zurück.*|back.*)");
    private static final int MARGIN = 14;
    private static final int TITLE = 22;
    private static final int LABEL = 16;

    private enum Style { TREE, LIST, CARD }

    private static final class Box {
        final HeapObject object;
        final Style style;
        Rectangle bounds = new Rectangle();
        List<String> names = new ArrayList<>();
        boolean isNew;
        boolean changed;
        final List<Integer> fieldRows = new ArrayList<>();

        Box(HeapObject object, Style style) {
            this.object = object;
            this.style = style;
        }
    }

    private record Edge(Point from, Point to, boolean dashed, boolean toNull, boolean curved) {
        Edge(Point from, Point to, boolean dashed, boolean toNull) {
            this(from, to, dashed, toNull, false);
        }
    }

    private record Title(String text, int x, int y) {}

    private final Map<Long, Box> boxes = new LinkedHashMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private final List<Title> titles = new ArrayList<>();
    private Dimension size = new Dimension(10, 10);
    private final Font small = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    private final Font bold = new Font(Font.SANS_SERIF, Font.BOLD, 12);

    HeapView() {
        setOpaque(false);
        setFont(Theme.MONO);
    }

    /** Names of the structures found in the last call, for tests (for example "Baum Knoten"). */
    List<String> structures() {
        return titles.stream().map(Title::text).toList();
    }

    int objectCount() {
        return boxes.size();
    }

    void show(Step step, Step previous) {
        boxes.clear();
        edges.clear();
        titles.clear();
        Map<Long, HeapObject> objects = new LinkedHashMap<>();
        for (HeapObject object : step.heap()) {
            objects.put(object.id(), object);
        }
        Map<Long, HeapObject> before = new HashMap<>();
        if (previous != null) {
            for (HeapObject object : previous.heap()) {
                before.put(object.id(), object);
            }
        }
        Map<Long, List<String>> names = new HashMap<>();
        for (Variable variable : step.variables()) {
            name(names, variable);
        }
        if (!step.frames().isEmpty()) {
            for (Variable variable : step.frames().getFirst().locals()) {
                if (variable.name().equals("this")) {
                    name(names, variable);
                }
            }
        }
        for (Variable variable : step.statics()) {
            name(names, variable);
        }
        layout(objects, names);
        for (Box box : boxes.values()) {
            box.isNew = previous != null && !before.containsKey(box.object.id());
            HeapObject old = before.get(box.object.id());
            box.changed = old != null && !old.fields().equals(box.object.fields());
        }
        revalidate();
        repaint();
    }

    private static void name(Map<Long, List<String>> names, Variable variable) {
        if (variable.ref() != 0) {
            names.computeIfAbsent(variable.ref(), id -> new ArrayList<>()).add(variable.name());
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return size;
    }

    // ---------------------------------------------------------------- layout

    private void layout(Map<Long, HeapObject> objects, Map<Long, List<String>> names) {
        // Weakly connected groups, in discovery order.
        Map<Long, Set<Long>> neighbours = new HashMap<>();
        Map<Long, Integer> incoming = new HashMap<>();
        for (HeapObject object : objects.values()) {
            for (Field field : object.fields()) {
                if (field.ref() != 0 && objects.containsKey(field.ref())) {
                    neighbours.computeIfAbsent(object.id(), id -> new LinkedHashSet<>()).add(field.ref());
                    neighbours.computeIfAbsent(field.ref(), id -> new LinkedHashSet<>()).add(object.id());
                    incoming.merge(field.ref(), 1, Integer::sum);
                }
            }
        }
        Set<Long> done = new LinkedHashSet<>();
        int y = MARGIN;
        int width = 0;
        for (HeapObject first : objects.values()) {
            if (done.contains(first.id())) {
                continue;
            }
            List<HeapObject> group = new ArrayList<>();
            var queue = new java.util.ArrayDeque<Long>(List.of(first.id()));
            done.add(first.id());
            while (!queue.isEmpty()) {
                long id = queue.poll();
                group.add(objects.get(id));
                for (long next : neighbours.getOrDefault(id, Set.of())) {
                    if (done.add(next)) {
                        queue.add(next);
                    }
                }
            }
            // Keep discovery order, so the first object found leads the group.
            group.sort((a, b) -> Integer.compare(indexOf(objects, a), indexOf(objects, b)));
            Rectangle area = layoutGroup(group, objects, names, incoming, y);
            y = area.y + area.height + 16;
            width = Math.max(width, area.x + area.width);
        }
        size = new Dimension(width + MARGIN, boxes.isEmpty() ? 10 : y);
    }

    private static int indexOf(Map<Long, HeapObject> objects, HeapObject object) {
        int index = 0;
        for (long id : objects.keySet()) {
            if (id == object.id()) {
                return index;
            }
            index++;
        }
        return index;
    }

    /** Returns the area used by the group. */
    private Rectangle layoutGroup(List<HeapObject> group, Map<Long, HeapObject> objects, Map<Long, List<String>> names,
                                  Map<Long, Integer> incoming, int top) {
        // The structure class is the first class in the group that points to itself.
        String structure = null;
        int forward = 0;
        for (HeapObject object : group) {
            int count = selfFields(object).size();
            if (count > 0) {
                structure = object.type();
                forward = count;
                break;
            }
        }
        FontMetrics metrics = getFontMetrics(getFont());
        int x0 = MARGIN;
        int y0 = top + TITLE;
        Rectangle used;
        List<HeapObject> rest = new ArrayList<>();
        String heading;
        if (structure == null) {
            heading = "Objekte";
            rest.addAll(group);
            used = new Rectangle(x0, y0, 0, 0);
        } else {
            final String type = structure;
            List<HeapObject> nodes = group.stream().filter(object -> object.type().equals(type)).toList();
            for (HeapObject object : group) {
                if (!object.type().equals(type)) {
                    rest.add(object);
                }
            }
            String simple = nodes.getFirst().simpleType();
            boolean tree = forward >= 2;
            heading = (tree ? "Baum" : "Verkettete Liste") + " · " + simple;
            used = tree ? layoutTree(nodes, objects, names, incoming, x0, y0, metrics)
                    : layoutList(nodes, objects, names, incoming, x0, y0, metrics);
        }
        int bottom = used.y + used.height;
        int right = used.x + used.width;
        if (!rest.isEmpty()) {
            int cardTop = structure == null ? y0 : bottom + 30;
            Rectangle cards = layoutCards(rest, objects, names, incoming, x0, cardTop, metrics, structure != null);
            bottom = Math.max(bottom, cards.y + cards.height);
            right = Math.max(right, cards.x + cards.width);
        }
        titles.add(new Title(heading, MARGIN, top + 12));
        addEdgesForCards(group);
        return new Rectangle(0, top, right, bottom - top);
    }

    private static List<Field> selfFields(HeapObject object) {
        return object.fields().stream().filter(field -> field.type().equals(object.type())
                && !BACK_FIELD.matcher(field.name()).matches()).toList();
    }

    private static List<Field> backFields(HeapObject object) {
        return object.fields().stream().filter(field -> field.type().equals(object.type())
                && BACK_FIELD.matcher(field.name()).matches()).toList();
    }

    private static String label(HeapObject object) {
        List<String> values = object.fields().stream()
                .filter(field -> field.ref() == 0 && !field.type().equals(object.type()))
                .filter(field -> !field.value().equals("null") || !isReferenceType(field.type()))
                .map(Field::value).toList();
        String text = String.join(", ", values);
        return text.length() > 16 ? text.substring(0, 15) + "…" : text;
    }

    private static boolean isReferenceType(String type) {
        return !(type.equals("int") || type.equals("long") || type.equals("double") || type.equals("float")
                || type.equals("boolean") || type.equals("char") || type.equals("short") || type.equals("byte"));
    }

    private Rectangle layoutTree(List<HeapObject> nodes, Map<Long, HeapObject> objects, Map<Long, List<String>> names,
                                 Map<Long, Integer> incoming, int x0, int y0, FontMetrics metrics) {
        Map<Long, Box> placed = new LinkedHashMap<>();
        int slotWidth = 40;
        for (HeapObject node : nodes) {
            slotWidth = Math.max(slotWidth, metrics.stringWidth(label(node)) + 22);
        }
        slotWidth += 12;
        int[] counter = {0};
        int labelRoom = LABEL;
        int rowHeight = 62;
        // Roots of the structure: nodes no other node of the same class points to.
        Set<Long> pointedTo = new LinkedHashSet<>();
        for (HeapObject node : nodes) {
            for (Field field : selfFields(node)) {
                pointedTo.add(field.ref());
            }
        }
        List<HeapObject> roots = new ArrayList<>(nodes.stream().filter(node -> !pointedTo.contains(node.id())).toList());
        if (roots.isEmpty()) {
            roots.add(nodes.getFirst());
        }
        int maxDepth = 0;
        for (HeapObject root : roots) {
            maxDepth = Math.max(maxDepth, placeTree(root, 0, objects, placed, counter, slotWidth, x0, y0 + labelRoom,
                    rowHeight, names, incoming));
        }
        for (Box box : placed.values()) {
            boxes.put(box.object.id(), box);
            int diameter = Math.max(36, metrics.stringWidth(label(box.object)) + 18);
            Rectangle slot = box.bounds;
            box.bounds = new Rectangle(slot.x + (slot.width - diameter) / 2, slot.y, diameter, 36);
        }
        for (Box box : placed.values()) {
            for (Field field : selfFields(box.object)) {
                Box child = placed.get(field.ref());
                if (child != null) {
                    edges.add(new Edge(new Point(center(box.bounds).x, box.bounds.y + box.bounds.height),
                            new Point(center(child.bounds).x, child.bounds.y), false, false));
                }
            }
        }
        return new Rectangle(x0, y0, Math.max(counter[0], 1) * slotWidth, labelRoom + (maxDepth + 1) * rowHeight);
    }

    private int placeTree(HeapObject node, int depth, Map<Long, HeapObject> objects, Map<Long, Box> placed, int[] counter,
                          int slot, int x0, int y0, int rowHeight, Map<Long, List<String>> names,
                          Map<Long, Integer> incoming) {
        if (placed.containsKey(node.id())) {
            return depth;
        }
        Box box = new Box(node, Style.TREE);
        box.names = names.getOrDefault(node.id(), List.of());
        placed.put(node.id(), box);
        List<Field> children = selfFields(node);
        int deepest = depth;
        // In-order placement: the first child's subtree, the node itself, then the remaining children.
        for (int i = 0; i < children.size(); i++) {
            if (i == 1) {
                box.bounds = new Rectangle(x0 + counter[0]++ * slot, y0 + depth * rowHeight, slot, 36);
            }
            HeapObject child = objects.get(children.get(i).ref());
            if (child != null) {
                deepest = Math.max(deepest, placeTree(child, depth + 1, objects, placed, counter, slot, x0, y0,
                        rowHeight, names, incoming));
            }
        }
        if (children.size() < 2) {
            box.bounds = new Rectangle(x0 + counter[0]++ * slot, y0 + depth * rowHeight, slot, 36);
        }
        return deepest;
    }

    private Rectangle layoutList(List<HeapObject> nodes, Map<Long, HeapObject> objects, Map<Long, List<String>> names,
                                 Map<Long, Integer> incoming, int x0, int y0, FontMetrics metrics) {
        Set<Long> pointedTo = new LinkedHashSet<>();
        for (HeapObject node : nodes) {
            for (Field field : selfFields(node)) {
                pointedTo.add(field.ref());
            }
        }
        List<HeapObject> heads = new ArrayList<>(nodes.stream().filter(node -> !pointedTo.contains(node.id())).toList());
        if (heads.isEmpty()) {
            heads.add(nodes.getFirst());
        }
        int rowHeight = 70;
        int row = 0;
        int right = x0;
        Set<Long> seen = new LinkedHashSet<>();
        for (HeapObject head : heads) {
            int x = x0;
            int y = y0 + LABEL + row * rowHeight;
            HeapObject current = head;
            Box previous = null;
            while (current != null && seen.add(current.id())) {
                String text = label(current);
                int width = Math.max(56, metrics.stringWidth(text) + 20 + 26);
                Box box = new Box(current, Style.LIST);
                box.names = names.getOrDefault(current.id(), List.of());
                box.bounds = new Rectangle(x, y, width, 34);
                boxes.put(current.id(), box);
                if (previous != null) {
                    edges.add(new Edge(new Point(previous.bounds.x + previous.bounds.width - 13,
                            previous.bounds.y + 17), new Point(box.bounds.x, box.bounds.y + 17), false, false));
                }
                x += width + 34;
                right = Math.max(right, x);
                previous = box;
                List<Field> next = selfFields(current);
                HeapObject following = next.isEmpty() ? null : objects.get(next.getFirst().ref());
                if (following == null && previous != null) {
                    edges.add(new Edge(new Point(previous.bounds.x + previous.bounds.width - 13, previous.bounds.y + 17),
                            new Point(previous.bounds.x + previous.bounds.width + 22, previous.bounds.y + 17), false, true));
                }
                current = following;
            }
            row++;
        }
        // Backward links of doubly linked lists are drawn below the forward arrows.
        for (Box box : new ArrayList<>(boxes.values())) {
            if (box.style != Style.LIST) {
                continue;
            }
            for (Field field : backFields(box.object)) {
                Box target = boxes.get(field.ref());
                if (target != null) {
                    int ty = target.bounds.y + 28;
                    edges.add(new Edge(new Point(box.bounds.x + 6, box.bounds.y + 28),
                            new Point(target.bounds.x + target.bounds.width - 6, ty), true, false));
                }
            }
        }
        return new Rectangle(x0, y0, right - x0, LABEL + row * rowHeight);
    }

    private Rectangle layoutCards(List<HeapObject> list, Map<Long, HeapObject> objects, Map<Long, List<String>> names,
                                  Map<Long, Integer> incoming, int x0, int y0, FontMetrics metrics, boolean satellites) {
        // Columns follow the reference depth: heads first, then what they point to.
        Map<Long, Integer> column = new LinkedHashMap<>();
        var queue = new java.util.ArrayDeque<HeapObject>();
        Set<Long> inGroup = new LinkedHashSet<>();
        for (HeapObject object : list) {
            inGroup.add(object.id());
        }
        for (HeapObject object : list) {
            if (incoming.getOrDefault(object.id(), 0) == 0 && column.putIfAbsent(object.id(), 0) == null) {
                queue.add(object);
            }
        }
        if (queue.isEmpty()) {
            column.put(list.getFirst().id(), 0);
            queue.add(list.getFirst());
        }
        while (!queue.isEmpty()) {
            HeapObject object = queue.poll();
            for (Field field : object.fields()) {
                if (inGroup.contains(field.ref()) && column.putIfAbsent(field.ref(), column.get(object.id()) + 1) == null) {
                    queue.add(objects.get(field.ref()));
                }
            }
        }
        for (HeapObject object : list) {
            column.putIfAbsent(object.id(), 0);
        }
        if (satellites) {
            // Cards beside a tree or list sit in one row below it.
            column.replaceAll((id, value) -> 0);
        }
        Map<Integer, Integer> columnWidth = new HashMap<>();
        Map<Long, Dimension> card = new HashMap<>();
        FontMetrics header = getFontMetrics(bold);
        for (HeapObject object : list) {
            int width = header.stringWidth(heading(object)) + 28;
            for (Field field : object.fields()) {
                width = Math.max(width, metrics.stringWidth(field.name() + ": " + shorten(field.value())) + 40);
            }
            int height = 26 + Math.max(1, object.fields().size()) * 20 + 6;
            card.put(object.id(), new Dimension(width, height));
            columnWidth.merge(column.get(object.id()), width, Math::max);
        }
        Map<Integer, Integer> columnX = new HashMap<>();
        int x = x0;
        int right = x0;
        for (int c = 0; c <= columnWidth.keySet().stream().mapToInt(Integer::intValue).max().orElse(0); c++) {
            columnX.put(c, x);
            x += columnWidth.getOrDefault(c, 0) + 56;
            right = Math.max(right, x - 56);
        }
        Map<Integer, Integer> columnY = new HashMap<>();
        int bottom = y0;
        int rowX = x0;
        for (HeapObject object : list) {
            Dimension dimension = card.get(object.id());
            int c = column.get(object.id());
            Box box = new Box(object, Style.CARD);
            box.names = names.getOrDefault(object.id(), List.of());
            int bx;
            int by;
            if (satellites) {
                bx = rowX;
                by = y0 + LABEL;
                rowX += dimension.width + 36;
                right = Math.max(right, rowX);
            } else {
                bx = columnX.get(c);
                by = columnY.getOrDefault(c, y0) + LABEL;
                columnY.put(c, by + dimension.height + 8);
            }
            box.bounds = new Rectangle(bx, by, dimension.width, dimension.height);
            for (int i = 0; i < object.fields().size(); i++) {
                box.fieldRows.add(by + 26 + i * 20 + 10);
            }
            boxes.put(object.id(), box);
            bottom = Math.max(bottom, by + dimension.height);
        }
        return new Rectangle(x0, y0, right - x0, bottom - y0);
    }

    private static String heading(HeapObject object) {
        return (object.record() ? "record " : "") + object.simpleType() + " #" + object.id();
    }

    private static String shorten(String text) {
        return text.length() > 24 ? text.substring(0, 23) + "…" : text;
    }

    /** Arrows from reference fields of cards, and from tree or list nodes to cards they point to. */
    private void addEdgesForCards(List<HeapObject> group) {
        Set<Long> ids = new LinkedHashSet<>();
        for (HeapObject object : group) {
            ids.add(object.id());
        }
        for (Box box : boxes.values()) {
            if (!ids.contains(box.object.id())) {
                continue;
            }
            for (int i = 0; i < box.object.fields().size(); i++) {
                Field field = box.object.fields().get(i);
                Box target = boxes.get(field.ref());
                if (field.ref() == 0 || target == null || target == box) {
                    continue;
                }
                if (box.style == Style.CARD) {
                    boolean right = center(target.bounds).x >= center(box.bounds).x;
                    Point from = new Point(right ? box.bounds.x + box.bounds.width : box.bounds.x, box.fieldRows.get(i));
                    Point to = target.style == Style.CARD && target.bounds.y == box.bounds.y && right
                            ? new Point(target.bounds.x, target.bounds.y + 13) : anchor(target.bounds, from);
                    edges.add(new Edge(from, to, false, false, true));
                } else if (target.style == Style.CARD) {
                    edges.add(new Edge(new Point(center(box.bounds).x, box.bounds.y + box.bounds.height),
                            anchor(target.bounds, center(box.bounds)), true, false));
                }
            }
        }
    }

    private static Point center(Rectangle rectangle) {
        return new Point(rectangle.x + rectangle.width / 2, rectangle.y + rectangle.height / 2);
    }

    /** The point on the rectangle's border nearest to the given point. */
    private static Point anchor(Rectangle target, Point from) {
        if (from.x < target.x) {
            return new Point(target.x, Math.max(target.y + 10, Math.min(target.y + target.height - 10, from.y)));
        }
        if (from.x > target.x + target.width) {
            return new Point(target.x + target.width, Math.max(target.y + 10, Math.min(target.y + target.height - 10, from.y)));
        }
        return new Point(Math.max(target.x + 10, Math.min(target.x + target.width - 10, from.x)),
                from.y < target.y ? target.y : target.y + target.height);
    }

    // ---------------------------------------------------------------- painting

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(bold);
        g.setColor(Theme.MUTED);
        for (Title title : titles) {
            g.drawString(title.text(), title.x(), title.y());
        }
        for (Edge edge : edges) {
            arrow(g, edge);
        }
        for (Box box : boxes.values()) {
            switch (box.style) {
                case TREE -> paintTreeNode(g, box);
                case LIST -> paintListNode(g, box);
                case CARD -> paintCard(g, box);
            }
            paintNames(g, box);
        }
        g.dispose();
    }

    private void arrow(Graphics2D g, Edge edge) {
        g.setColor(edge.dashed() ? Theme.DIM : Theme.BLUE);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                edge.dashed() ? new float[]{5f, 4f} : null, 0f));
        Point a = edge.from();
        Point b = edge.to();
        double angle;
        if (edge.toNull()) {
            g.drawLine(a.x, a.y, b.x, b.y);
            g.setStroke(new BasicStroke(1.6f));
            g.setColor(Theme.DIM);
            g.drawLine(b.x, b.y - 8, b.x, b.y + 8);
            g.drawLine(b.x + 5, b.y - 5, b.x + 5, b.y + 5);
            return;
        }
        if (Math.abs(a.y - b.y) > 12 && Math.abs(a.x - b.x) > 12 && edge.curved()) {
            var curve = new CubicCurve2D.Double(a.x, a.y, a.x + (b.x - a.x) / 2.0, a.y, a.x + (b.x - a.x) / 2.0, b.y, b.x, b.y);
            g.draw(curve);
            angle = Math.atan2(b.y - curve.ctrly2, b.x - curve.ctrlx2);
        } else {
            g.drawLine(a.x, a.y, b.x, b.y);
            angle = Math.atan2(b.y - a.y, b.x - a.x);
        }
        g.setStroke(new BasicStroke(1f));
        var head = new Path2D.Double();
        head.moveTo(b.x, b.y);
        head.lineTo(b.x - 9 * Math.cos(angle - 0.4), b.y - 9 * Math.sin(angle - 0.4));
        head.lineTo(b.x - 9 * Math.cos(angle + 0.4), b.y - 9 * Math.sin(angle + 0.4));
        head.closePath();
        g.fill(head);
    }

    private Color fill(Box box) {
        return box.isNew ? Theme.GREEN_SURFACE : box.changed ? Theme.GOLD_SURFACE : Theme.SURFACE;
    }

    private Color border(Box box) {
        return box.isNew ? Theme.MINT : box.changed ? Theme.GOLD : Theme.EDGE;
    }

    private void paintTreeNode(Graphics2D g, Box box) {
        Rectangle r = box.bounds;
        g.setColor(fill(box));
        g.fillOval(r.x, r.y, r.width, r.height);
        g.setStroke(new BasicStroke(1.6f));
        g.setColor(border(box));
        g.drawOval(r.x, r.y, r.width, r.height);
        centered(g, label(box.object), r, Theme.TEXT);
    }

    private void paintListNode(Graphics2D g, Box box) {
        Rectangle r = box.bounds;
        g.setColor(fill(box));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
        g.setStroke(new BasicStroke(1.6f));
        g.setColor(border(box));
        g.drawRoundRect(r.x, r.y, r.width, r.height, 8, 8);
        g.drawLine(r.x + r.width - 26, r.y, r.x + r.width - 26, r.y + r.height);
        centered(g, label(box.object), new Rectangle(r.x, r.y, r.width - 26, r.height), Theme.TEXT);
        g.setColor(Theme.BLUE);
        g.fillOval(r.x + r.width - 17, r.y + r.height / 2 - 4, 8, 8);
    }

    private void paintCard(Graphics2D g, Box box) {
        Rectangle r = box.bounds;
        g.setColor(fill(box));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
        g.setStroke(new BasicStroke(1.6f));
        g.setColor(border(box));
        g.drawRoundRect(r.x, r.y, r.width, r.height, 10, 10);
        g.drawLine(r.x, r.y + 24, r.x + r.width, r.y + 24);
        g.setFont(bold);
        g.setColor(Theme.TEXT);
        g.drawString(heading(box.object), r.x + 10, r.y + 17);
        g.setFont(getFont());
        int row = 0;
        for (Field field : box.object.fields()) {
            int baseline = r.y + 26 + row * 20 + 15;
            g.setColor(Theme.MUTED);
            String name = field.name() + ": ";
            g.drawString(name, r.x + 10, baseline);
            int offset = g.getFontMetrics().stringWidth(name);
            if (field.ref() != 0) {
                g.setColor(Theme.BLUE);
                g.fillOval(r.x + r.width - 18, baseline - 9, 8, 8);
                g.drawString("→", r.x + 10 + offset, baseline);
            } else {
                g.setColor(field.value().equals("null") ? Theme.DIM : Theme.TEXT);
                g.drawString(shorten(field.value()), r.x + 10 + offset, baseline);
            }
            row++;
        }
    }

    private void paintNames(Graphics2D g, Box box) {
        if (box.names.isEmpty()) {
            return;
        }
        g.setFont(small);
        g.setColor(Theme.GOLD);
        String text = String.join(", ", box.names) + " ▼";
        int width = g.getFontMetrics().stringWidth(text);
        Rectangle r = box.bounds;
        g.drawString(text, Math.max(2, r.x + r.width / 2 - width / 2), r.y - 4);
    }

    private void centered(Graphics2D g, String text, Rectangle r, Color color) {
        g.setFont(getFont());
        g.setColor(color);
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, r.x + (r.width - metrics.stringWidth(text)) / 2,
                r.y + (r.height - metrics.getHeight()) / 2 + metrics.getAscent());
    }
}
