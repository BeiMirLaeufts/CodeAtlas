package codeatlas.ui;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Draws the recursion call tree: the running call is gold, waiting callers mint, finished calls dim. */
final class CallTreeView extends JComponent {
    private static final int HEIGHT = 30;
    private static final int GAP = 12;
    private static final int LEVEL = 54;
    private static final int MARGIN = 12;

    private CallTree tree = new CallTree();
    private final Map<CallTree.Node, Rectangle> bounds = new IdentityHashMap<>();
    private Dimension size = new Dimension(10, 10);
    private final Font font = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    void show(CallTree tree) {
        this.tree = tree;
        bounds.clear();
        FontMetrics metrics = getFontMetrics(font);
        int[] cursor = {MARGIN};
        int[] depth = {0};
        for (CallTree.Node root : tree.roots) {
            place(root, 0, cursor, depth, metrics);
            cursor[0] += GAP * 2;
        }
        size = new Dimension(cursor[0] + MARGIN, MARGIN * 2 + (depth[0] + 1) * LEVEL);
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return size;
    }

    /** Returns the horizontal centre of the placed subtree. */
    private int place(CallTree.Node node, int level, int[] cursor, int[] depth, FontMetrics metrics) {
        depth[0] = Math.max(depth[0], level);
        int width = metrics.stringWidth(text(node)) + 22;
        int y = MARGIN + level * LEVEL;
        if (node.children.isEmpty()) {
            bounds.put(node, new Rectangle(cursor[0], y, width, HEIGHT));
            int centre = cursor[0] + width / 2;
            cursor[0] += width + GAP;
            return centre;
        }
        int first = 0;
        int last = 0;
        for (int i = 0; i < node.children.size(); i++) {
            int centre = place(node.children.get(i), level + 1, cursor, depth, metrics);
            if (i == 0) first = centre;
            last = centre;
        }
        int centre = (first + last) / 2;
        bounds.put(node, new Rectangle(centre - width / 2, y, width, HEIGHT));
        cursor[0] = Math.max(cursor[0], centre + width / 2 + GAP);
        return centre;
    }

    private static String text(CallTree.Node node) {
        return node.label + (node.returned ? " ✓" : "");
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(font);
        g.setStroke(new BasicStroke(1.4f));
        for (var entry : bounds.entrySet()) {
            for (CallTree.Node child : entry.getKey().children) {
                Rectangle from = entry.getValue();
                Rectangle to = bounds.get(child);
                g.setColor(child.returned ? Theme.EDGE : Theme.MINT);
                g.drawLine(from.x + from.width / 2, from.y + from.height, to.x + to.width / 2, to.y);
            }
        }
        for (var entry : bounds.entrySet()) {
            CallTree.Node node = entry.getKey();
            Rectangle r = entry.getValue();
            boolean waiting = !node.returned && !node.running;
            g.setColor(node.running ? Theme.GOLD_SURFACE : node.justReturned ? Theme.GREEN_SURFACE
                    : waiting ? Theme.SURFACE : Theme.PANEL);
            g.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
            Color border = node.running ? Theme.GOLD : node.justReturned ? Theme.MINT : waiting ? Theme.MINT : Theme.EDGE;
            g.setColor(border);
            g.setStroke(new BasicStroke(node.running || node.justReturned ? 2.2f : 1.2f));
            g.drawRoundRect(r.x, r.y, r.width, r.height, 10, 10);
            g.setColor(node.returned && !node.justReturned ? Theme.DIM : Theme.TEXT);
            FontMetrics metrics = g.getFontMetrics();
            String text = text(node);
            g.drawString(text, r.x + (r.width - metrics.stringWidth(text)) / 2,
                    r.y + (r.height - metrics.getHeight()) / 2 + metrics.getAscent());
            if (node.justReturned) {
                g.setColor(Theme.MINT);
                g.drawString("↩", r.x + r.width - 12, r.y - 2);
            }
        }
        g.dispose();
    }

    List<CallTree.Node> roots() {
        return tree.roots;
    }
}
