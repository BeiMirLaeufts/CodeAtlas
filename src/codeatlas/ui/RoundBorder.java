package codeatlas.ui;

import javax.swing.border.AbstractBorder;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.geom.Area;

/** Linie mit runden Ecken. Farben werden beim Zeichnen gelesen, damit der Designwechsel ohne Umbau wirkt. */
public final class RoundBorder extends AbstractBorder {
    private final int arc;
    private final boolean raised;

    public RoundBorder(int arc, boolean raised) {
        this.arc = arc;
        this.raised = raised;
    }

    @Override
    public void paintBorder(Component c, Graphics graphics, int x, int y, int w, int h) {
        var g = (Graphics2D) graphics.create();
        Theme.smooth(g);
        Color outside = c.getParent() != null && c.getParent().getBackground() != null
                ? c.getParent().getBackground() : Theme.BG;
        var whole = new Area(new java.awt.geom.Rectangle2D.Float(x, y, w, h));
        whole.subtract(new Area(Theme.roundRect(x + 0.5f, y + 0.5f, w - 1f, h - 1f, arc)));
        g.setColor(outside);
        g.fill(whole);
        boolean focus = c.hasFocus() || (c instanceof javax.swing.JComponent jc && jc.isFocusOwner());
        g.setColor(focus ? Theme.mix(Theme.EDGE, Theme.MINT, 0.85) : raised ? Theme.mix(Theme.EDGE, Theme.TEXT, 0.12) : Theme.EDGE);
        g.setStroke(new BasicStroke(1f));
        g.draw(Theme.roundRect(x + 0.5f, y + 0.5f, w - 1f, h - 1f, arc));
        g.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) { return new Insets(1, 1, 1, 1); }

    @Override
    public Insets getBorderInsets(Component c, Insets insets) {
        insets.set(1, 1, 1, 1);
        return insets;
    }
}

