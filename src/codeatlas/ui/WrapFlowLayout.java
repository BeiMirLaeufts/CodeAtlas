package codeatlas.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * Wie FlowLayout, bricht aber in eine neue Zeile um, wenn die Breite nicht reicht, und meldet dann auch die passende
 * Höhe. Wichtig für Werkzeugleisten bei kleinen Fenstern oder großer Schrift (Beamer-Skalierung).
 */
final class WrapFlowLayout extends FlowLayout {
    WrapFlowLayout(int align, int hgap, int vgap) {
        super(align, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        return size(target, true);
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        Dimension min = size(target, false);
        min.width = 0;
        return min;
    }

    private Dimension size(Container target, boolean preferred) {
        synchronized (target.getTreeLock()) {
            int available = target.getWidth();
            Container parent = target.getParent();
            if (parent != null && parent.getWidth() > 0) {
                Insets p = parent.getInsets();
                available = parent.getWidth() - p.left - p.right;
            }
            if (available <= 0) available = Integer.MAX_VALUE / 2;
            Insets in = target.getInsets();
            int maxWidth = available - in.left - in.right - 2 * getHgap();
            int rowWidth = 0;
            int rowHeight = 0;
            int width = 0;
            int height = in.top + in.bottom + getVgap();
            boolean any = false;
            for (Component c : target.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = preferred ? c.getPreferredSize() : c.getMinimumSize();
                if (rowWidth > 0 && rowWidth + getHgap() + d.width > maxWidth) {
                    width = Math.max(width, rowWidth);
                    height += rowHeight + getVgap();
                    rowWidth = 0;
                    rowHeight = 0;
                }
                rowWidth += (rowWidth > 0 ? getHgap() : 0) + d.width;
                rowHeight = Math.max(rowHeight, d.height);
                any = true;
            }
            if (any) {
                width = Math.max(width, rowWidth);
                height += rowHeight;
            }
            return new Dimension(width + in.left + in.right + 2 * getHgap(), height);
        }
    }
}
