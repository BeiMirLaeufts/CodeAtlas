package codeatlas.ui;

import codeatlas.model.Trace.TreeState;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

final class TreeCanvas extends JPanel {
    private static final int SLOT = 54;
    private static final int ROW = 67;
    private static final int RADIUS = 20;

    private record Node(long id, String label, int column, int depth, boolean reference) {}
    private record Edge(Node parent, Node child, String direction) {}
    private record Layout(List<Node> nodes, List<Edge> edges, int depth) {}

    private TreeState tree = TreeState.EMPTY;
    private Layout layout = new Layout(List.of(), List.of(), 0);

    TreeCanvas() {
        setToolTipText("Binärbaum");
        getAccessibleContext().setAccessibleName("Binärbaum der aktuellen Java-Zeile");
    }

    void show(TreeState next) {
        if (!tree.nodes().equals(next.nodes()) || !Objects.equals(tree.root(), next.root())) {
            layout = build(next);
            setPreferredSize(new Dimension(Math.max(130, (layout.nodes().size() - 1) * SLOT + 64),
                    Math.max(130, layout.depth() * ROW + 70)));
            revalidate();
        }
        tree = next;
        repaint();
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        for (Node node : layout.nodes()) {
            if (Math.hypot(event.getX() - x(node), event.getY() - y(node)) <= RADIUS) {
                return node.label() + (node.reference() ? " · Verweis" : "");
            }
        }
        return null;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Theme.PANEL);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (layout.nodes().isEmpty()) {
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            g.setColor(Theme.MUTED);
            center(g, tree.rootVisible() ? "Der Baum ist leer (null)." : "Warte auf die zugeordnete Wurzelvariable.",
                    getWidth() / 2, getHeight() / 2);
        } else {
            for (Edge edge : layout.edges()) drawEdge(g, edge);
            for (Node node : layout.nodes()) drawNode(g, node);
        }
        g.dispose();
    }

    private void drawEdge(Graphics2D g, Edge edge) {
        int x1 = x(edge.parent()), y1 = y(edge.parent()), x2 = x(edge.child()), y2 = y(edge.child());
        boolean stack = onStack(edge);
        g.setStroke(new BasicStroke(stack ? 2.4f : 1.5f));
        g.setColor(stack ? Theme.MINT : Theme.EDGE.brighter());
        g.drawLine(x1, y1, x2, y2);
        int middleX = (x1 + x2) / 2;
        int middleY = (y1 + y2) / 2;
        g.setColor(Theme.PANEL);
        g.fillRoundRect(middleX - 8, middleY - 8, 16, 16, 6, 6);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        g.setColor(stack ? Theme.MINT : Theme.MUTED);
        center(g, edge.direction(), middleX, middleY);
    }

    private boolean onStack(Edge edge) {
        var path = tree.stackNodes();
        for (int i = 1; i < path.size(); i++) {
            if (path.get(i) == edge.parent().id() && path.get(i - 1) == edge.child().id()) {
                return true;
            }
        }
        return false;
    }

    private void drawNode(Graphics2D g, Node node) {
        int x = x(node), y = y(node);
        boolean active = !node.reference() && Long.valueOf(node.id()).equals(tree.active());
        boolean pending = !node.reference() && tree.stackNodes().contains(node.id());
        boolean visited = !node.reference() && tree.visited().contains(node.id());
        if (active) {
            g.setColor(Theme.GOLD_SURFACE.brighter());
            g.setStroke(new BasicStroke(1.25f));
            g.drawOval(x - RADIUS - 4, y - RADIUS - 4, 2 * RADIUS + 8, 2 * RADIUS + 8);
        }
        g.setColor(active ? Theme.GOLD_SURFACE : pending ? Theme.GREEN_SURFACE : Theme.SURFACE);
        g.fillOval(x - RADIUS, y - RADIUS, 2 * RADIUS, 2 * RADIUS);
        g.setColor(active ? Theme.GOLD : pending ? Theme.MINT : visited ? Theme.BLUE : Theme.DIM);
        g.setStroke(new BasicStroke(active || pending ? 2f : 1.4f));
        g.drawOval(x - RADIUS, y - RADIUS, 2 * RADIUS, 2 * RADIUS);
        g.setFont(Theme.MONO.deriveFont(Font.BOLD, 13f));
        String label = node.reference() ? "↗" : node.label();
        if (label.length() > 5) label = label.substring(0, 3) + "…";
        center(g, label, x, y);
    }

    private void center(Graphics2D g, String text, int x, int y) {
        var font = g.getFontMetrics();
        g.drawString(text, x - font.stringWidth(text) / 2, y + (font.getAscent() - font.getDescent()) / 2);
    }

    private int x(Node node) {
        return (getWidth() - (layout.nodes().size() - 1) * SLOT) / 2 + node.column() * SLOT;
    }

    private int y(Node node) {
        return Math.max(31, (getHeight() - layout.depth() * ROW) / 2) + node.depth() * ROW;
    }

    private static Layout build(TreeState tree) {
        var nodes = new ArrayList<Node>();
        var edges = new ArrayList<Edge>();
        if (tree.root() != null) {
            place(tree, tree.root(), 0, nodes, edges, new HashSet<>());
        }
        int depth = nodes.stream().mapToInt(Node::depth).max().orElse(0);
        return new Layout(nodes, edges, depth);
    }

    private static Node place(TreeState tree, long id, int depth, List<Node> nodes, List<Edge> edges, Set<Long> drawn) {
        var snapshot = tree.nodes().get(id);
        boolean reference = snapshot == null || !drawn.add(id);
        if (reference) {
            var node = new Node(id, snapshot == null ? "Teilbaum außerhalb der Vorschau" : snapshot.label(),
                    nodes.size(), depth, true);
            nodes.add(node);
            return node;
        }
        Node left = snapshot.left() == null ? null : place(tree, snapshot.left(), depth + 1, nodes, edges, drawn);
        var parent = new Node(id, snapshot.label(), nodes.size(), depth, false);
        nodes.add(parent);
        Node right = snapshot.right() == null ? null : place(tree, snapshot.right(), depth + 1, nodes, edges, drawn);
        if (left != null) edges.add(new Edge(parent, left, "L"));
        if (right != null) edges.add(new Edge(parent, right, "R"));
        return parent;
    }
}
