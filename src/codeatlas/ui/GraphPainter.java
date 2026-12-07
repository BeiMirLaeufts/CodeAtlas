package codeatlas.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/** Gemeinsame Zeichenhilfen für die Graphansicht und den Graph-Editor. */
final class GraphPainter {
    private GraphPainter() {}

    static double radius(int width, int height, int nodes) {
        double side = Math.min(width, height);
        double byCount = side / (Math.sqrt(Math.max(1, nodes)) * 2.7);
        return Math.max(9, Math.min(24, byCount));
    }

    static Ellipse2D circle(Point2D point, double radius) {
        return new Ellipse2D.Double(point.getX() - radius, point.getY() - radius, radius * 2, radius * 2);
    }

    /** Zeichnet eine Kante samt Pfeil und optionalem Gewicht; offset verschiebt gegenläufige Kanten. */
    static void edge(Graphics2D g, Point2D start, Point2D end, double radius, double offset, Color color,
                     float weight, boolean arrow, String label) {
        double length = start.distance(end);
        if (length <= 2 * radius) return;
        double dx = (end.getX() - start.getX()) / length;
        double dy = (end.getY() - start.getY()) / length;
        double a = start.getX() + dx * (radius + 4) - dy * offset;
        double b = start.getY() + dy * (radius + 4) + dx * offset;
        double x = end.getX() - dx * (radius + 4) - dy * offset;
        double y = end.getY() - dy * (radius + 4) + dx * offset;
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
        if (label != null && !label.isEmpty()) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Theme.scaled(12)));
            FontMetrics metrics = g.getFontMetrics();
            double mx = (a + x) / 2 + dy * 9;
            double my = (b + y) / 2 - dx * 9;
            int w = metrics.stringWidth(label) + 8;
            int h = metrics.getHeight() - 2;
            g.setColor(Theme.PANEL);
            g.fillRoundRect((int) (mx - w / 2.0), (int) (my - h / 2.0), w, h, 7, 7);
            g.setColor(color.equals(Theme.edgeLine()) ? Theme.MUTED : color);
            g.drawString(label, (float) (mx - metrics.stringWidth(label) / 2.0),
                    (float) (my + (metrics.getAscent() - metrics.getDescent()) / 2.0));
        }
    }

    static void node(Graphics2D g, Point2D point, double radius, String name, Color fill, Color outline,
                     float outlineWidth) {
        g.setColor(fill);
        g.fill(circle(point, radius));
        g.setColor(outline);
        g.setStroke(new BasicStroke(outlineWidth));
        g.draw(circle(point, radius));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(9, (int) Math.min(19, radius * 0.8))));
        FontMetrics metrics = g.getFontMetrics();
        String label = name;
        while (metrics.stringWidth(label) > radius * 1.75 && label.length() > 2) {
            label = label.substring(0, label.endsWith("…") ? label.length() - 2 : label.length() - 1) + "…";
        }
        g.drawString(label, (float) (point.getX() - metrics.stringWidth(label) / 2.0),
                (float) (point.getY() + (metrics.getAscent() - metrics.getDescent()) / 2.0));
    }

    /** Kleine Beschriftung unter dem Knoten, z. B. die Distanz. */
    static void caption(Graphics2D g, Point2D point, double radius, String text, Color color) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Theme.scaled(12)));
        FontMetrics metrics = g.getFontMetrics();
        g.setColor(color);
        g.drawString(text, (float) (point.getX() - metrics.stringWidth(text) / 2.0),
                (float) (point.getY() + radius + metrics.getAscent() + 1));
    }

    /** Kleines Abzeichen oben rechts am Knoten, z. B. die Position in der Warteschlange. */
    static void badge(Graphics2D g, Point2D point, double radius, String text, Color fill, Color textColor) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Theme.scaled(11)));
        FontMetrics metrics = g.getFontMetrics();
        int w = Math.max(16, metrics.stringWidth(text) + 8);
        int x = (int) (point.getX() + radius * 0.55);
        int y = (int) (point.getY() - radius - 7);
        g.setColor(fill);
        g.fillRoundRect(x, y, w, 16, 9, 9);
        g.setColor(textColor);
        g.drawString(text, x + (w - metrics.stringWidth(text)) / 2f, y + 12);
    }
}
