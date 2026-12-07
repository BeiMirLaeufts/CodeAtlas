package codeatlas.ui;

import codeatlas.model.GraphRoles;
import codeatlas.model.GraphSpec;
import codeatlas.model.RoleGraph;
import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.Step;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zeichnet den Graphen zum aktuellen Schritt. Grundlage ist der Testgraph oder, wenn Knoten
 * und Kanten einer Variablen zugeordnet sind, der Graph aus dem Programm. Besucht, aktueller
 * Knoten, Warteschlange und Werte am Knoten stammen aus den Rollenzuordnungen.
 */
final class GraphCanvas extends JComponent {
    private GraphSpec spec = GraphSpec.sample();
    private GraphRoles roles = GraphRoles.AUTO;
    private GraphState graph = GraphState.EMPTY;
    private Step step;
    private RoleGraph.View view = RoleGraph.resolve(spec, roles, null);
    private List<List<String>> levels = levels(spec);

    GraphCanvas() {
        setToolTipText("Mint: markiert oder gelesen · Gelb: aktiver Knoten oder letzte gelesene Kante");
    }

    void roles(GraphRoles roles) {
        this.roles = roles;
        refresh();
    }

    void show(GraphSpec spec, Step step) {
        if (!this.spec.equals(spec)) {
            this.spec = spec;
            levels = levels(spec);
        }
        this.step = step;
        graph = step == null ? GraphState.EMPTY : step.graph();
        refresh();
    }

    private void refresh() {
        view = RoleGraph.resolve(spec, roles, step);
        repaint();
    }

    /** Aktuelle Darstellungsdaten (für Hinweise in der Oberfläche und für Tests). */
    RoleGraph.View view() {
        return view;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Theme.PANEL);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (getWidth() < 70 || getHeight() < 70) {
            g.dispose();
            return;
        }
        double width = getWidth() - 38;
        double height = getHeight() - 25;
        var points = positions(width, height);
        double radius = GraphPainter.radius(getWidth(), getHeight(), view.nodes().size());
        if (!view.derived() && levels.size() > 0 && !spec.positions().keySet().containsAll(spec.nodes())) {
            int columns = levels.stream().mapToInt(List::size).max().orElse(1);
            radius = Math.max(9, Math.min(24, Math.min(width / (columns + 1), height / (levels.size() + 1)) * 0.39));
        }
        paintEdges(g, points, radius);
        paintNodes(g, points, radius);
        g.dispose();
    }

    private void paintEdges(Graphics2D g, Map<String, Point2D.Double> points, double radius) {
        for (GraphSpec.Edge edge : view.edges()) {
            var from = points.get(edge.from());
            var to = points.get(edge.to());
            if (from == null || to == null) continue;
            String forward = edge.key();
            String reverse = edge.to() + ":" + edge.from();
            boolean currentForward = graph.from().equals(edge.from()) && graph.to().equals(edge.to());
            boolean currentReverse = !view.directed() && graph.from().equals(edge.to()) && graph.to().equals(edge.from());
            boolean currentRole = view.currentEdge() != null
                    && (view.currentEdge().from().equals(edge.from()) && view.currentEdge().to().equals(edge.to())
                    || !view.directed() && view.currentEdge().from().equals(edge.to())
                    && view.currentEdge().to().equals(edge.from()));
            boolean current = currentForward || currentReverse || currentRole;
            boolean tested = graph.testedEdges().contains(forward)
                    || (!view.directed() && graph.testedEdges().contains(reverse));
            boolean marked = view.markedEdges().contains(forward);
            double offset = view.directed() && view.hasEdge(edge.to(), edge.from()) ? 5 : 0;
            Color color = current ? Theme.GOLD : marked ? Theme.MINT : tested ? Theme.MINT : Theme.EDGE.brighter();
            float stroke = current ? 3f : marked ? 4f : 2f;
            Point2D.Double a = currentReverse ? to : from;
            Point2D.Double b = currentReverse ? from : to;
            GraphPainter.edge(g, a, b, radius, offset, color, stroke, view.directed() || current,
                    view.weighted() ? Integer.toString(edge.weight()) : null);
        }
    }

    private void paintNodes(Graphics2D g, Map<String, Point2D.Double> points, double radius) {
        String start = view.derived() ? "" : spec.start();
        for (var entry : points.entrySet()) {
            String name = entry.getKey();
            var point = entry.getValue();
            boolean current = name.equals(view.current())
                    || view.currentEdge() != null && (name.equals(view.currentEdge().from())
                    || name.equals(view.currentEdge().to()));
            boolean marked = view.visited().contains(name);
            int queued = view.frontier().indexOf(name);
            if (current) {
                g.setColor(Theme.GOLD_SURFACE.brighter());
                g.setStroke(new BasicStroke(1.3f));
                g.draw(GraphPainter.circle(point, radius + 5));
            }
            if (queued >= 0) {
                g.setColor(Theme.BLUE);
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                        new float[] {4f, 3f}, 0f));
                g.draw(GraphPainter.circle(point, radius + (current ? 9 : 5)));
            }
            GraphPainter.node(g, point, radius, name,
                    current ? Theme.GOLD_SURFACE : marked ? Theme.GREEN_SURFACE : Theme.SURFACE,
                    current ? Theme.GOLD : marked ? Theme.MINT : name.equals(start) ? Theme.BLUE : Theme.DIM,
                    name.equals(start) ? 2f : 1.4f);
            String value = view.values().get(name);
            if (value != null) {
                GraphPainter.caption(g, point, radius, value, Theme.MINT);
            }
            if (queued >= 0) {
                GraphPainter.badge(g, point, radius, Integer.toString(queued + 1), Theme.BLUE, Theme.BG);
            }
        }
    }

    /** Pixelpositionen aller Knoten: eigene Positionen, Kreis (Programmgraph) oder Ebenen ab dem Startknoten. */
    private Map<String, Point2D.Double> positions(double width, double height) {
        var points = new LinkedHashMap<String, Point2D.Double>();
        List<String> nodes = view.nodes();
        if (!view.derived() && spec.positions().keySet().containsAll(spec.nodes())) {
            for (String node : nodes) {
                var pos = spec.positions().get(node);
                points.put(node, new Point2D.Double(19 + width * pos.x(), 8 + height * pos.y()));
            }
        } else if (view.derived()) {
            for (int i = 0; i < nodes.size(); i++) {
                double angle = -Math.PI / 2 + 2 * Math.PI * i / Math.max(1, nodes.size());
                double rx = nodes.size() == 1 ? 0 : 0.40;
                points.put(nodes.get(i), new Point2D.Double(19 + width * (0.5 + rx * Math.cos(angle)),
                        8 + height * (0.5 + (nodes.size() == 1 ? 0 : 0.40) * Math.sin(angle))));
            }
        } else {
            for (int row = 0; row < levels.size(); row++) {
                List<String> layer = levels.get(row);
                for (int column = 0; column < layer.size(); column++) {
                    points.put(layer.get(column), new Point2D.Double(19 + width * (column + 1) / (layer.size() + 1),
                            8 + height * (row + 1) / (levels.size() + 1)));
                }
            }
        }
        return points;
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
}
