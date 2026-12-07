package codeatlas.ui;

import codeatlas.theory.Automaton;
import codeatlas.theory.Automaton.Transition;

import javax.swing.JComponent;
import javax.swing.JOptionPane;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Zeichenfläche für Automaten: anzeigen, Zustände ziehen, Übergänge ziehen und beschriften. */
final class AutomatonCanvas extends JComponent {
    enum Tool { VERSCHIEBEN, ZUSTAND, UEBERGANG, START, ENDZUSTAND, LOESCHEN }

    private static final int R = 24;

    /** Fragt die Zeichen eines neuen Übergangs ab (in Tests ersetzbar, null = abgebrochen). */
    static java.util.function.BiFunction<java.awt.Component, String, String> symbolPrompt = (parent, question) -> {
        Object input = JOptionPane.showInputDialog(parent, question, "Übergang beschriften", JOptionPane.PLAIN_MESSAGE, null, null, "");
        return input == null ? null : input.toString();
    };

    private Automaton automaton = new Automaton();
    private Set<String> active = Set.of();
    private Set<Transition> used = Set.of();
    private boolean editable = true;
    private Tool tool = Tool.VERSCHIEBEN;
    private Runnable onChange = () -> {};
    private String dragging;
    private String linkFrom;
    private Point2D.Double mouse;
    private double scale = 1;
    private double offsetX;
    private double offsetY;
    private final List<Object[]> edgeLabels = new ArrayList<>();

    AutomatonCanvas() {
        setPreferredSize(new java.awt.Dimension(520, 320));
        setToolTipText("Zustände mit der Maus ziehen. Werkzeuge oben wählen, um Zustände und Übergänge zu bauen.");
        var mouseHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { press(e.getPoint()); }

            @Override
            public void mouseDragged(MouseEvent e) { drag(e.getPoint()); }

            @Override
            public void mouseReleased(MouseEvent e) { release(e.getPoint()); }
        };
        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);
    }

    void setAutomaton(Automaton automaton) {
        this.automaton = automaton;
        this.active = Set.of();
        this.used = Set.of();
        repaint();
    }

    void setHighlight(Set<String> active, Set<Transition> used) {
        this.active = active;
        this.used = used;
        repaint();
    }

    void setEditable(boolean editable) { this.editable = editable; }

    void setTool(Tool tool) {
        this.tool = tool;
        linkFrom = null;
    }

    void onChange(Runnable onChange) { this.onChange = onChange; }

    // ---------- Koordinaten ----------
    private void fit() {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (String s : automaton.states()) {
            int[] p = automaton.position(s);
            if (p == null) continue;
            minX = Math.min(minX, p[0]);
            minY = Math.min(minY, p[1]);
            maxX = Math.max(maxX, p[0]);
            maxY = Math.max(maxY, p[1]);
        }
        if (minX > maxX) {
            scale = 1;
            offsetX = 0;
            offsetY = 0;
            return;
        }
        double w = maxX - minX + 2 * (R + 60);
        double h = maxY - minY + 2 * (R + 50);
        scale = Math.min(1, Math.min(getWidth() / w, getHeight() / h));
        if (editable) {
            offsetX = Math.min(0, getWidth() - (maxX + R + 60) * scale);
            offsetY = Math.min(0, getHeight() - (maxY + R + 50) * scale);
            if (minX < 0) offsetX = -minX * scale + R;
            if (minY < 0) offsetY = -minY * scale + R;
        } else {
            offsetX = (getWidth() - (maxX - minX) * scale) / 2 - minX * scale;
            offsetY = (getHeight() - (maxY - minY) * scale) / 2 - minY * scale;
        }
    }

    private Point2D.Double toView(int[] p) {
        return new Point2D.Double(p[0] * scale + offsetX, p[1] * scale + offsetY);
    }

    private Point2D.Double toModel(Point p) {
        return new Point2D.Double((p.x - offsetX) / scale, (p.y - offsetY) / scale);
    }

    private String stateAt(Point p) {
        fit();
        String found = null;
        for (String s : automaton.states()) {
            int[] pos = automaton.position(s);
            if (pos != null && toView(pos).distance(p) <= R * scale + 2) found = s;
        }
        return found;
    }

    // ---------- Maus ----------
    private void press(Point p) {
        if (!editable) return;
        String hit = stateAt(p);
        switch (tool) {
            case VERSCHIEBEN -> dragging = hit;
            case ZUSTAND -> {
                if (hit == null) {
                    var m = toModel(p);
                    String name = freshName();
                    automaton.addState(name);
                    automaton.setPosition(name, (int) m.x, (int) m.y);
                    changed();
                }
            }
            case UEBERGANG -> {
                linkFrom = hit;
                mouse = new Point2D.Double(p.x, p.y);
            }
            case START -> {
                if (hit != null) {
                    automaton.setStart(hit);
                    changed();
                }
            }
            case ENDZUSTAND -> {
                if (hit != null) {
                    automaton.setAccepting(hit, !automaton.accepting().contains(hit));
                    changed();
                }
            }
            case LOESCHEN -> {
                if (hit != null) {
                    automaton.removeState(hit);
                    changed();
                } else {
                    for (Object[] label : edgeLabels) {
                        if (((Point2D) label[2]).distance(p) < 16) {
                            automaton.removeTransitions((String) label[0], (String) label[1]);
                            changed();
                            break;
                        }
                    }
                }
            }
        }
    }

    private void drag(Point p) {
        if (!editable) return;
        if (tool == Tool.VERSCHIEBEN && dragging != null) {
            var m = toModel(p);
            automaton.setPosition(dragging, (int) m.x, (int) m.y);
            repaint();
        } else if (tool == Tool.UEBERGANG && linkFrom != null) {
            mouse = new Point2D.Double(p.x, p.y);
            repaint();
        }
    }

    private void release(Point p) {
        if (!editable) return;
        if (tool == Tool.VERSCHIEBEN && dragging != null) {
            dragging = null;
            onChange.run();
        } else if (tool == Tool.UEBERGANG && linkFrom != null) {
            String target = stateAt(p);
            String from = linkFrom;
            linkFrom = null;
            mouse = null;
            if (target != null) {
                String input = symbolPrompt.apply(this, "Zeichen für den Übergang " + Automaton.display(from) + " → "
                        + Automaton.display(target) + "\n(mehrere durch Komma trennen, ε für Leerübergang):");
                if (input != null) {
                    for (String part : input.split(",")) {
                        String symbol = part.strip();
                        if (symbol.equals("eps")) symbol = "ε";
                        if (symbol.length() == 1) automaton.addTransition(from, symbol.charAt(0), target);
                    }
                    changed();
                }
            }
            repaint();
        }
    }

    private void changed() {
        repaint();
        onChange.run();
    }

    private String freshName() {
        for (int i = 0; ; i++) {
            if (!automaton.states().contains("q" + i)) return "q" + i;
        }
    }

    // ---------- Zeichnen ----------
    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Theme.PANEL);
        g.fillRect(0, 0, getWidth(), getHeight());
        fit();
        edgeLabels.clear();
        if (automaton.states().isEmpty()) {
            g.setColor(Theme.DIM);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            g.drawString("Noch leer: Werkzeug »Zustand« wählen und in die Fläche klicken, oder ein Beispiel laden.", 18, 30);
            g.dispose();
            return;
        }
        // Übergänge gruppieren
        var groups = new LinkedHashMap<String, TreeSet<Character>>();
        var usedGroups = new java.util.HashSet<String>();
        for (Transition t : automaton.transitions()) {
            String key = t.from() + "\0" + t.to();
            groups.computeIfAbsent(key, k -> new TreeSet<>()).add(t.symbol());
            if (used.contains(t)) usedGroups.add(key);
        }
        for (var e : groups.entrySet()) {
            String[] ends = e.getKey().split("\0");
            drawEdge(g, ends[0], ends[1], e.getValue(), usedGroups.contains(e.getKey()), groups.containsKey(ends[1] + "\0" + ends[0]));
        }
        if (linkFrom != null && mouse != null) {
            int[] p = automaton.position(linkFrom);
            if (p != null) {
                var a = toView(p);
                g.setColor(Theme.GOLD);
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{5, 5}, 0));
                g.drawLine((int) a.x, (int) a.y, (int) mouse.x, (int) mouse.y);
            }
        }
        for (String s : automaton.states()) drawState(g, s);
        g.dispose();
    }

    private void drawState(Graphics2D g, String name) {
        int[] pos = automaton.position(name);
        if (pos == null) return;
        var c = toView(pos);
        double r = R * scale;
        boolean on = active.contains(name);
        g.setStroke(new BasicStroke(on ? 3f : 2f));
        var circle = new Ellipse2D.Double(c.x - r, c.y - r, 2 * r, 2 * r);
        g.setColor(on ? Theme.GOLD_SURFACE : Theme.SURFACE);
        g.fill(circle);
        g.setColor(on ? Theme.GOLD : automaton.accepting().contains(name) ? Theme.MINT : Theme.BLUE);
        g.draw(circle);
        if (automaton.accepting().contains(name)) {
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(c.x - r + 5, c.y - r + 5, 2 * r - 10, 2 * r - 10));
        }
        if (name.equals(automaton.start())) {
            g.setColor(Theme.MINT);
            g.setStroke(new BasicStroke(2f));
            arrow(g, new Point2D.Double(c.x - r - 34, c.y), new Point2D.Double(c.x - r, c.y));
        }
        g.setColor(Theme.TEXT);
        String label = Automaton.display(name);
        int size = label.length() > 6 ? 10 : label.length() > 3 ? 12 : 14;
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, (int) (size * Math.max(scale, 0.75)))));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, (float) (c.x - fm.stringWidth(label) / 2.0), (float) (c.y + fm.getAscent() / 2.0 - 2));
    }

    private void drawEdge(Graphics2D g, String from, String to, Set<Character> symbols, boolean highlighted, boolean hasReverse) {
        int[] pf = automaton.position(from);
        int[] pt = automaton.position(to);
        if (pf == null || pt == null) return;
        var a = toView(pf);
        var b = toView(pt);
        double r = R * scale;
        var text = new StringBuilder();
        for (char s : symbols) text.append(text.length() > 0 ? "," : "").append(s);
        g.setColor(highlighted ? Theme.GOLD : Theme.MUTED);
        g.setStroke(new BasicStroke(highlighted ? 3f : 1.8f));
        Point2D.Double labelAt;
        if (from.equals(to)) {
            double top = a.y - r;
            var path = new Path2D.Double();
            path.moveTo(a.x - r * 0.45, top + 3);
            path.curveTo(a.x - r * 1.5, top - r * 2.2, a.x + r * 1.5, top - r * 2.2, a.x + r * 0.45, top + 3);
            g.draw(path);
            head(g, new Point2D.Double(a.x + r * 0.9, top - r * 0.9), new Point2D.Double(a.x + r * 0.45, top + 3));
            labelAt = new Point2D.Double(a.x, top - r * 1.55 - 4);
        } else {
            double dx = b.x - a.x;
            double dy = b.y - a.y;
            double len = Math.hypot(dx, dy);
            double nx = -dy / len;
            double ny = dx / len;
            double bend = hasReverse ? 34 * scale : 0;
            var control = new Point2D.Double((a.x + b.x) / 2 + nx * bend * 2, (a.y + b.y) / 2 + ny * bend * 2);
            var s = along(a, control, r);
            var t = along(b, control, r);
            var path = new Path2D.Double();
            path.moveTo(s.x, s.y);
            path.quadTo(control.x, control.y, t.x, t.y);
            g.draw(path);
            head(g, control, t);
            double mx = 0.25 * s.x + 0.5 * control.x + 0.25 * t.x;
            double my = 0.25 * s.y + 0.5 * control.y + 0.25 * t.y;
            double side = hasReverse ? 1 : 1;
            labelAt = new Point2D.Double(mx + nx * 13 * side, my + ny * 13 * side);
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        FontMetrics fm = g.getFontMetrics();
        String label = text.toString();
        g.setColor(Theme.PANEL);
        g.fillRoundRect((int) (labelAt.x - fm.stringWidth(label) / 2.0 - 3), (int) (labelAt.y - fm.getAscent() / 2.0 - 3),
                fm.stringWidth(label) + 6, fm.getHeight(), 6, 6);
        g.setColor(highlighted ? Theme.GOLD : Theme.TEXT);
        g.drawString(label, (float) (labelAt.x - fm.stringWidth(label) / 2.0), (float) (labelAt.y + fm.getAscent() / 2.0 - 1));
        edgeLabels.add(new Object[]{from, to, new Point2D.Double(labelAt.x, labelAt.y)});
    }

    private static Point2D.Double along(Point2D.Double from, Point2D.Double toward, double distance) {
        double dx = toward.x - from.x;
        double dy = toward.y - from.y;
        double len = Math.max(1e-6, Math.hypot(dx, dy));
        return new Point2D.Double(from.x + dx / len * distance, from.y + dy / len * distance);
    }

    private static void arrow(Graphics2D g, Point2D.Double from, Point2D.Double to) {
        g.draw(new java.awt.geom.Line2D.Double(from, to));
        head(g, from, to);
    }

    private static void head(Graphics2D g, Point2D.Double from, Point2D.Double to) {
        double angle = Math.atan2(to.y - from.y, to.x - from.x);
        var head = new Path2D.Double();
        head.moveTo(0, 0);
        head.lineTo(-11, -5);
        head.lineTo(-11, 5);
        head.closePath();
        var transform = AffineTransform.getTranslateInstance(to.x, to.y);
        transform.rotate(angle);
        g.fill(transform.createTransformedShape(head));
    }
}
