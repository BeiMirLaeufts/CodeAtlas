package codeatlas.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * FlowLayout, das bei Platzmangel in weitere Zeilen umbricht und dabei die Höhe richtig meldet.
 * Die verfügbare Breite wird vom Elternbehälter genommen, damit die Höhe auch vor dem ersten Layout stimmt.
 */
final class WrapLayout extends FlowLayout {
    WrapLayout(int align, int hgap, int vgap) {
        super(align, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        return size(target, true);
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        Dimension minimum = size(target, false);
        minimum.width -= getHgap() + 1;
        return minimum;
    }

    /** Panel mit WrapLayout, dessen Größenwunsch nie zwischengespeichert wird (Höhe hängt von der Breite ab). */
    static javax.swing.JPanel panel(int align, int hgap, int vgap) {
        var layout = new WrapLayout(align, hgap, vgap);
        return new javax.swing.JPanel(layout) {
            @Override
            public Dimension getPreferredSize() {
                return layout.preferredLayoutSize(this);
            }
        };
    }

    private int requested = -1;

    @Override
    public void layoutContainer(Container target) {
        super.layoutContainer(target);
        askForHeight(target, size(target, true).height);
    }

    /** Stimmt die Höhe nicht zur aktuellen Breite, wird einmal neu angeordnet (Größenwunsch war veraltet). */
    void askForHeight(Container target, int need) {
        if (need != target.getHeight() && need != requested) {
            requested = need;
            target.invalidate();
            javax.swing.SwingUtilities.invokeLater(target::invalidate);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (target instanceof javax.swing.JComponent component) component.revalidate();
            });
        } else if (need == target.getHeight()) {
            requested = -1;
        }
    }

    private Dimension size(Container target, boolean preferred) {
        synchronized (target.getTreeLock()) {
            int width = availableWidth(target);
            Insets insets = target.getInsets();
            int horizontal = insets.left + insets.right + getHgap() * 2;
            int maxWidth = width - horizontal;
            var result = new Dimension(0, 0);
            int rowWidth = 0;
            int rowHeight = 0;
            for (Component component : target.getComponents()) {
                if (!component.isVisible()) continue;
                Dimension d = preferred ? component.getPreferredSize() : component.getMinimumSize();
                if (rowWidth > 0 && rowWidth + d.width > maxWidth) {
                    addRow(result, rowWidth, rowHeight);
                    rowWidth = 0;
                    rowHeight = 0;
                }
                if (rowWidth != 0) rowWidth += getHgap();
                rowWidth += d.width;
                rowHeight = Math.max(rowHeight, d.height);
            }
            addRow(result, rowWidth, rowHeight);
            result.width += horizontal;
            result.height += insets.top + insets.bottom + getVgap() * 2;
            return result;
        }
    }

    private int availableWidth(Container target) {
        int width = target.getWidth();
        Container parent = target.getParent();
        if (width <= 0 && parent != null) {
            Insets parentInsets = parent.getInsets();
            width = parent.getWidth() - parentInsets.left - parentInsets.right;
        }
        return width > 0 ? width : Integer.MAX_VALUE / 2;
    }

    private void addRow(Dimension result, int rowWidth, int rowHeight) {
        result.width = Math.max(result.width, rowWidth);
        if (result.height > 0) result.height += getVgap();
        result.height += rowHeight;
    }
}
