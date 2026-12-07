package codeatlas.ui;

import codeatlas.model.GraphSpec;
import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class GraphCanvas extends JComponent {
    private GraphSpec spec = GraphSpec.sample();
    private List<List<String>> levels = levels(spec);
    private GraphState graph = GraphState.EMPTY;
    private Set<String> visited = Set.of();
    private String active = "";

    GraphCanvas() {
        setToolTipText("Mint: markiert oder gelesen · Gelb: aktiver Knoten oder letzte gelesene Kante");
    }

    void show(GraphSpec spec, Step step) {
        if (!this.spec.equals(spec)) {
            this.spec = spec;
            levels = levels(spec);
        }
        graph = step == null ? GraphState.EMPTY : step.graph();
        visited = Set.of();
        active = "";
        if (step != null) {
            var node = step.variable("node");
            if (node != null && node.type().equals("java.lang.String")) {
                active = unquote(node.value());
            }
            var marked = step.variable("visited");
            if (marked != null && marked.kind() == Kind.SET) {
                visited = new LinkedHashSet<>(marked.items().stream().map(this::unquote).toList());
            }
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Theme.PANEL);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (getWidth() < 70 || getHeight() < 70) {
            g.dispose();
            return;
        }
        int columns = levels.stream().mapToInt(List::size).max().orElse(1);
        double width = getWidth() - 38;
        double height = getHeight() - 25;
        double radius = Math.max(9, Math.min(24, Math.min(width / (columns + 1), height / (levels.size() + 1)) * 0.39));
        var points = new LinkedHashMap<String, Point2D.Double>();
        for (int row = 0; row < levels.size(); row++) {
            List<String> layer = levels.get(row);
            for (int column = 0; column < layer.size(); column++) {
                points.put(layer.get(column), new Point2D.Double(19 + width * (column + 1) / (layer.size() + 1),
                        8 + height * (row + 1) / (levels.size() + 1)));
            }
        }
        for (GraphSpec.Edge edge : spec.edges()) {
            String forward = edge.key();
            String reverse = edge.to() + ":" + edge.from();
            boolean currentForward = graph.from().equals(edge.from()) && graph.to().equals(edge.to());
            boolean currentReverse = !spec.directed() && graph.from().equals(edge.to()) && graph.to().equals(edge.from());
            boolean current = currentForward || currentReverse;
            boolean tested = graph.testedEdges().contains(forward)
                    || (!spec.directed() && graph.testedEdges().contains(reverse));
            double offset = spec.directed() && spec.edges().contains(new GraphSpec.Edge(edge.to(), edge.from())) ? 5 : 0;
            drawEdge(g, points.get(currentReverse ? edge.to() : edge.from()),
                    points.get(currentReverse ? edge.from() : edge.to()), radius, offset,
                    current ? Theme.GOLD : tested ? Theme.MINT : Theme.isLight() ? Theme.EDGE.darker() : Theme.EDGE.brighter(),
                    current ? 3f : 2f, spec.directed() || current);
        }
        for (var entry : points.entrySet()) {
            String name = entry.getKey();
            var point = entry.getValue();
            boolean current = name.equals(active);
            boolean marked = visited.contains(name);
            if (current) {
                g.setColor(Theme.GOLD_SURFACE.brighter());
                g.setStroke(new BasicStroke(1.3f));
                g.draw(circle(point, radius + 5));
            }
            g.setColor(current ? Theme.GOLD_SURFACE : marked ? Theme.GREEN_SURFACE : Theme.SURFACE);
            g.fill(circle(point, radius));
            g.setColor(current ? Theme.GOLD : marked ? Theme.MINT : name.equals(spec.start()) ? Theme.BLUE : Theme.DIM);
            g.setStroke(new BasicStroke(name.equals(spec.start()) ? 2f : 1.4f));
            g.draw(circle(point, radius));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(9, (int) Math.min(19, radius * 0.8))));
            String label = name;
            while (g.getFontMetrics().stringWidth(label) > radius * 1.75 && label.length() > 2) {
                label = label.substring(0, label.endsWith("…") ? label.length() - 2 : label.length() - 1) + "…";
            }
            g.drawString(label, (float) (point.x - g.getFontMetrics().stringWidth(label) / 2.0),
                    (float) (point.y + (g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2.0));
        }
        g.dispose();
    }

    private Ellipse2D circle(Point2D.Double point, double radius) {
        return new Ellipse2D.Double(point.x - radius, point.y - radius, radius * 2, radius * 2);
    }

    private void drawEdge(Graphics2D g, Point2D.Double start, Point2D.Double end,
                          double radius, double offset, Color color, float weight, boolean arrow) {
        double length = start.distance(end);
        if (length <= 2 * radius) return;
        double dx = (end.x - start.x) / length;
        double dy = (end.y - start.y) / length;
        double a = start.x + dx * (radius + 4) - dy * offset;
        double b = start.y + dy * (radius + 4) + dx * offset;
        double x = end.x - dx * (radius + 4) - dy * offset;
        double y = end.y - dy * (radius + 4) + dx * offset;
        g.setColor(color);
        g.setStroke(new BasicStroke(weight, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(a, b, x, y));
        if (arrow) {
            var shape = new Path2D.Double();
            shape.moveTo(x, y);
            shape.lineTo(x - dx * 10 - dy * 4, y - dy * 10 + dx * 4);
            shape.lineTo(x - dx * 10 + dy * 4, y - dy * 10 - dx * 4);
            shape.closePath();
            g.fill(shape);
        }
    }

    private static List<List<String>> levels(GraphSpec spec) {
        Map<String, Integer> distances = new LinkedHashMap<>();
        var queue = new ArrayDeque<String>();
        distances.put(spec.start(), 0);
        queue.add(spec.start());
        while (!queue.isEmpty()) {
            String node = queue.remove();
            for (GraphSpec.Edge edge : spec.edges()) {
                String neighbor = edge.from().equals(node) ? edge.to()
                        : !spec.directed() && edge.to().equals(node) ? edge.from() : null;
                if (neighbor != null && !distances.containsKey(neighbor)) {
                    distances.put(neighbor, distances.get(node) + 1);
                    queue.add(neighbor);
                }
            }
        }
        var result = new ArrayList<List<String>>();
        for (String node : spec.nodes()) {
            int level = distances.getOrDefault(node, java.util.Collections.max(distances.values()) + 1);
            while (result.size() <= level) result.add(new ArrayList<>());
            result.get(level).add(node);
        }
        return result;
    }

    private String unquote(String value) {
        return value.startsWith("\"") && value.endsWith("\"") ? value.substring(1, value.length() - 1) : value;
    }
}
