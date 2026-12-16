package codeatlas.ui;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JProgressBar;
import javax.swing.JScrollBar;
import javax.swing.JSlider;
import javax.swing.JTabbedPane;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.plaf.basic.BasicProgressBarUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSliderUI;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;

/**
 * Eigene Bedienelemente im Werkstatt-Stil. Die Klassen sind öffentlich, weil Swing sie über den Namen
 * (UIManager) lädt. Alle Farben werden beim Zeichnen aus {@link Theme} gelesen.
 */
public final class WorkshopUi {
    private WorkshopUi() {}

    // ---- Schaltflächen ---------------------------------------------------------------------------------------------

    public static final class Buttons extends BasicButtonUI {
        public static ComponentUI createUI(JComponent c) { return new Buttons(); }

        @Override
        protected void installDefaults(AbstractButton b) {
            super.installDefaults(b);
            b.setOpaque(false);
            b.setRolloverEnabled(true);
            b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override
        public void paint(Graphics graphics, JComponent c) {
            var b = (AbstractButton) c;
            if (b.isContentAreaFilled()) {
                var g = (Graphics2D) graphics.create();
                var model = b.getModel();
                Theme.paintButton(g, c.getWidth(), c.getHeight(), false, b.isEnabled(), model.isRollover(),
                        model.isArmed() && model.isPressed(), b.isFocusOwner(), model.isSelected());
                g.dispose();
            }
            super.paint(graphics, c);
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, Rectangle textRect, String text) {
            FontMetrics metrics = g.getFontMetrics(b.getFont());
            int mnemonic = b.getDisplayedMnemonicIndex();
            Color color = !b.isEnabled() ? Theme.DIM
                    : b.isContentAreaFilled() && b.getModel().isSelected() ? Theme.buttonText(false, true, true)
                    : b.getForeground();
            g.setColor(color);
            BasicGraphicsUtils.drawStringUnderlineCharAt(g, text, mnemonic, textRect.x, textRect.y + metrics.getAscent());
        }

        @Override
        protected void paintFocus(Graphics g, AbstractButton b, Rectangle viewRect, Rectangle textRect, Rectangle iconRect) {
            // Der Fokus wird als Ring in der Schaltfläche selbst gezeichnet.
        }
    }

    // ---- Reiter („Karteireiter“ mit Messing-Unterstrich) -------------------------------------------------------------

    public static final class Tabs extends BasicTabbedPaneUI {
        private int hover = -1;
        private MouseAdapter hoverWatcher;

        public static ComponentUI createUI(JComponent c) { return new Tabs(); }

        @Override
        protected void installDefaults() {
            super.installDefaults();
            tabAreaInsets = new Insets(Theme.scaled(6), Theme.scaled(6), 0, Theme.scaled(4));
            contentBorderInsets = new Insets(Theme.scaled(3), 0, 0, 0);
            selectedTabPadInsets = new Insets(0, 0, 0, 0);
            tabPane.setOpaque(false);
        }

        @Override
        protected void installListeners() {
            super.installListeners();
            hoverWatcher = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) { setHover(tabForCoordinate(tabPane, e.getX(), e.getY())); }

                @Override
                public void mouseExited(MouseEvent e) { setHover(-1); }
            };
            tabPane.addMouseMotionListener(hoverWatcher);
            tabPane.addMouseListener(hoverWatcher);
        }

        @Override
        public void uninstallUI(JComponent c) {
            // Der Viewport der Rollreiter meldet sich sonst noch einmal beim bereits abgebauten Reiter (Swing-Fehler).
            for (Component child : c.getComponents()) {
                if (child instanceof javax.swing.JViewport viewport) {
                    for (var listener : viewport.getChangeListeners()) viewport.removeChangeListener(listener);
                }
            }
            super.uninstallUI(c);
        }

        @Override
        protected void uninstallListeners() {
            tabPane.removeMouseMotionListener(hoverWatcher);
            tabPane.removeMouseListener(hoverWatcher);
            super.uninstallListeners();
        }

        private void setHover(int index) {
            if (index != hover) {
                hover = index;
                tabPane.repaint();
            }
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            // Reiterleiste in der Farbe der Umgebung des Reiters, damit sie in Karten und im Fenster ruhig wirkt.
            if (tabPane.getTabPlacement() == JTabbedPane.TOP && tabPane.getTabCount() > 0) {
                int strip = calculateTabAreaHeight(JTabbedPane.TOP, runCount, maxTabHeight);
                Insets in = tabPane.getInsets();
                g.setColor(tabPane.getBackground());
                g.fillRect(in.left, in.top, tabPane.getWidth() - in.left - in.right, strip + Theme.scaled(3));
            }
            super.paint(g, c);
        }

        @Override
        protected void paintTabBackground(Graphics graphics, int placement, int index, int x, int y, int w, int h,
                                          boolean selected) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            float arc = Theme.scaled(8);
            if (selected) {
                g.setColor(Theme.SURFACE);
                g.fill(Theme.roundRect(x, y, w, h + arc, arc));
            } else if (index == hover && tabPane.isEnabledAt(index)) {
                g.setColor(Theme.alpha(Theme.WOOD_LIGHT, Theme.isLight() ? 38 : 44));
                g.fill(Theme.roundRect(x + 1, y + 2, w - 2, h - 2 + arc, arc));
            }
            g.dispose();
        }

        @Override
        protected void paintTabBorder(Graphics graphics, int placement, int index, int x, int y, int w, int h,
                                      boolean selected) {
            if (!selected) return;
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            g.setStroke(new BasicStroke(1f));
            g.setColor(Theme.EDGE);
            float arc = Theme.scaled(8);
            var path = new Path2D.Float();
            path.moveTo(x + 0.5f, y + h);
            path.lineTo(x + 0.5f, y + arc / 2);
            path.quadTo(x + 0.5f, y + 0.5f, x + arc / 2, y + 0.5f);
            path.lineTo(x + w - arc / 2, y + 0.5f);
            path.quadTo(x + w - 0.5f, y + 0.5f, x + w - 0.5f, y + arc / 2);
            path.lineTo(x + w - 0.5f, y + h);
            g.draw(path);
            g.dispose();
        }

        @Override
        protected void paintText(Graphics g, int placement, java.awt.Font font, FontMetrics metrics, int index,
                                 String title, Rectangle textRect, boolean selected) {
            g.setFont(font);
            Color color = !tabPane.isEnabledAt(index) ? Theme.DIM
                    : selected ? Theme.TEXT : index == hover ? Theme.TEXT : Theme.MUTED;
            g.setColor(color);
            BasicGraphicsUtils.drawStringUnderlineCharAt(g, title, tabPane.getDisplayedMnemonicIndexAt(index),
                    textRect.x, textRect.y + metrics.getAscent());
        }

        @Override
        protected void paintFocusIndicator(Graphics graphics, int placement, Rectangle[] rects, int index,
                                           Rectangle iconRect, Rectangle textRect, boolean selected) {
            if (!tabPane.hasFocus() || !selected) return;
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            g.setColor(Theme.alpha(Theme.COPPER, 150));
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{2f, 2f}, 0f));
            Rectangle r = rects[index];
            g.draw(Theme.roundRect(r.x + 3, r.y + 3, r.width - 6, r.height - 6, 6));
            g.dispose();
        }

        @Override
        protected void paintContentBorder(Graphics g, int placement, int selectedIndex) {
            if (tabPane.getTabCount() == 0) return;
            Insets in = tabPane.getInsets();
            int x = in.left;
            int w = tabPane.getWidth() - in.left - in.right;
            Rectangle selected = selectedIndex >= 0 && selectedIndex < rects.length ? rects[selectedIndex] : null;
            if (placement != JTabbedPane.TOP || selected == null) {
                super.paintContentBorder(g, placement, selectedIndex);
                return;
            }
            int y = selected.y + selected.height;
            // Dünne Linie unter der ganzen Leiste, darauf der Messing-Unterstrich des gewählten Reiters.
            g.setColor(Theme.EDGE);
            g.fillRect(x, y, w, 1);
            g.setColor(Theme.BRASS);
            int inset = Theme.scaled(4);
            g.fillRect(selected.x + inset, y - 1, Math.max(2, selected.width - 2 * inset), Math.max(2, Theme.scaled(2)) + 1);
        }

        @Override
        protected int getTabLabelShiftX(int placement, int index, boolean selected) { return 0; }

        @Override
        protected int getTabLabelShiftY(int placement, int index, boolean selected) { return 0; }

        @Override
        protected int calculateTabHeight(int placement, int index, int fontHeight) {
            return super.calculateTabHeight(placement, index, fontHeight);
        }
    }

    // ---- Scrollbalken ----------------------------------------------------------------------------------------------

    public static final class Scroll extends BasicScrollBarUI {
        public static ComponentUI createUI(JComponent c) { return new Scroll(); }

        @Override
        protected JButton createDecreaseButton(int orientation) { return zeroButton(); }

        @Override
        protected JButton createIncreaseButton(int orientation) { return zeroButton(); }

        private static JButton zeroButton() {
            var button = new JButton();
            button.setPreferredSize(new Dimension(0, 0));
            button.setMinimumSize(new Dimension(0, 0));
            button.setMaximumSize(new Dimension(0, 0));
            button.setFocusable(false);
            return button;
        }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            int size = Theme.scaled(12);
            return ((JScrollBar) c).getOrientation() == JScrollBar.VERTICAL ? new Dimension(size, 48) : new Dimension(48, size);
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) {
            g.setColor(c.getBackground());
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }

        @Override
        protected void paintThumb(Graphics graphics, JComponent c, Rectangle bounds) {
            if (bounds.isEmpty() || !scrollbar.isEnabled()) return;
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            Color base = Theme.mix(Theme.EDGE, Theme.DIM, 0.35);
            g.setColor(isDragging ? Theme.WOOD_LIGHT : isThumbRollover() ? Theme.mix(base, Theme.WOOD_LIGHT, 0.7) : base);
            int pad = Theme.scaled(2);
            float arc = Math.min(bounds.width, bounds.height) - 2 * pad;
            g.fill(Theme.roundRect(bounds.x + pad, bounds.y + pad, bounds.width - 2f * pad, bounds.height - 2f * pad, arc));
            g.dispose();
        }
    }

    // ---- Schieber / Zeitleiste -----------------------------------------------------------------------------------------

    public static final class SliderLook extends BasicSliderUI {
        public SliderLook(JSlider slider) { super(slider); }

        public static ComponentUI createUI(JComponent c) { return new SliderLook((JSlider) c); }

        @Override
        protected Dimension getThumbSize() {
            int size = Theme.scaled(18);
            return new Dimension(size, size);
        }

        @Override
        public void paintFocus(Graphics g) { }

        @Override
        public void paintTrack(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            boolean horizontal = slider.getOrientation() == JSlider.HORIZONTAL;
            int thick = Theme.scaled(5);
            Rectangle t = trackRect;
            float x = horizontal ? t.x : t.x + (t.width - thick) / 2f;
            float y = horizontal ? t.y + (t.height - thick) / 2f : t.y;
            float w = horizontal ? t.width : thick;
            float h = horizontal ? thick : t.height;
            g.setColor(Theme.mix(Theme.EDGE, Theme.IRON, Theme.isLight() ? 0.0 : 0.35));
            g.fill(Theme.roundRect(x, y, w, h, thick));
            Rectangle thumb = thumbRect;
            g.setColor(slider.isEnabled() ? Theme.COPPER : Theme.DIM);
            if (horizontal) {
                float filled = thumb.x + thumb.width / 2f - x;
                g.fill(Theme.roundRect(x, y, Math.max(thick, filled), h, thick));
            } else {
                float from = thumb.y + thumb.height / 2f;
                g.fill(Theme.roundRect(x, from, w, y + h - from, thick));
            }
            g.dispose();
        }

        @Override
        public void paintThumb(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            Rectangle r = thumbRect;
            float d = Math.min(r.width, r.height) - 2;
            float x = r.x + (r.width - d) / 2f;
            float y = r.y + (r.height - d) / 2f;
            g.setColor(Theme.alpha(Theme.IRON, Theme.isLight() ? 60 : 130));
            g.fill(new Ellipse2D.Float(x, y + 1.5f, d, d));
            Color copper = slider.isEnabled() ? Theme.COPPER : Theme.DIM;
            g.setPaint(new java.awt.GradientPaint(x, y, Theme.mix(copper, Theme.TEXT, 0.25), x, y + d, Theme.mix(copper, Theme.IRON, 0.18)));
            g.fill(new Ellipse2D.Float(x, y, d, d));
            g.setColor(Theme.mix(copper, Theme.IRON, 0.5));
            g.setStroke(new BasicStroke(1f));
            g.draw(new Ellipse2D.Float(x + 0.5f, y + 0.5f, d - 1, d - 1));
            g.setColor(Theme.alpha(Theme.TEXT, 120));
            float dot = d * 0.22f;
            g.fill(new Ellipse2D.Float(x + d / 2 - dot / 2, y + d / 2 - dot / 2, dot, dot));
            if (slider.isFocusOwner()) {
                g.setColor(Theme.alpha(Theme.COPPER, 150));
                g.draw(new Ellipse2D.Float(x - 2, y - 2, d + 4, d + 4));
            }
            g.dispose();
        }
    }

    // ---- Fortschrittsbalken ---------------------------------------------------------------------------------------

    public static final class Progress extends BasicProgressBarUI {
        public static ComponentUI createUI(JComponent c) { return new Progress(); }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            Dimension size = super.getPreferredSize(c);
            JProgressBar bar = (JProgressBar) c;
            if (bar.getOrientation() == JProgressBar.HORIZONTAL) size.height = Math.max(size.height, Theme.scaled(18));
            return size;
        }

        @Override
        protected void paintDeterminate(Graphics graphics, JComponent c) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            int w = c.getWidth();
            int h = c.getHeight();
            float arc = Math.min(h, Theme.scaled(10));
            var track = Theme.roundRect(0.5f, 0.5f, w - 1f, h - 1f, arc);
            g.setColor(Theme.SURFACE);
            g.fill(track);
            int filled = (int) Math.round((w - 2) * progressBar.getPercentComplete());
            if (filled > 0) {
                var clip = g.getClip();
                g.clip(track);
                g.setColor(progressBar.getForeground());
                g.fillRect(1, 1, filled, h - 2);
                g.setClip(clip);
            }
            g.setColor(Theme.EDGE);
            g.draw(track);
            if (progressBar.isStringPainted()) {
                String text = progressBar.getString();
                g.setFont(progressBar.getFont());
                FontMetrics metrics = g.getFontMetrics();
                int x = (w - metrics.stringWidth(text)) / 2;
                int y = (h - metrics.getHeight()) / 2 + metrics.getAscent();
                g.setColor(Theme.TEXT);
                g.drawString(text, x, y);
                if (filled > 0) {
                    g.clipRect(1, 1, filled, h - 2);
                    g.setColor(Theme.isLight() ? Theme.PANEL : Theme.BG);
                    g.drawString(text, x, y);
                }
            }
            g.dispose();
        }
    }

    // ---- Auswahlfeld -------------------------------------------------------------------------------------------------

    public static final class Combo extends BasicComboBoxUI {
        public static ComponentUI createUI(JComponent c) { return new Combo(); }

        @Override
        protected JButton createArrowButton() {
            var button = new JButton() {
                @Override
                public void paint(Graphics graphics) {
                    var g = (Graphics2D) graphics.create();
                    Theme.smooth(g);
                    g.setColor(isEnabled() ? Theme.MUTED : Theme.DIM);
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    float s = Theme.scaled(4);
                    var arrow = new Path2D.Float();
                    arrow.moveTo(cx - s, cy - s / 2);
                    arrow.lineTo(cx + s, cy - s / 2);
                    arrow.lineTo(cx, cy + s / 2 + 1);
                    arrow.closePath();
                    g.fill(arrow);
                    g.dispose();
                }

                @Override
                public Dimension getPreferredSize() { return new Dimension(Theme.scaled(22), Theme.scaled(20)); }
            };
            button.setBorder(BorderFactory.createEmptyBorder());
            button.setContentAreaFilled(false);
            button.setFocusable(false);
            button.setOpaque(false);
            return button;
        }

        @Override
        protected ComboPopup createPopup() {
            return new BasicComboPopup(comboBox) {
                @Override
                protected void configurePopup() {
                    super.configurePopup();
                    setBorder(BorderFactory.createLineBorder(Theme.EDGE));
                }
            };
        }

        @Override
        public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
            g.setColor(comboBox.isEnabled() ? comboBox.getBackground() : Theme.PANEL);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }
    }

    // ---- Teiler -------------------------------------------------------------------------------------------------------

    public static final class Split extends BasicSplitPaneUI {
        public static ComponentUI createUI(JComponent c) { return new Split(); }

        @Override
        public BasicSplitPaneDivider createDefaultDivider() {
            return new BasicSplitPaneDivider(this) {
                @Override
                public void paint(Graphics graphics) {
                    var g = (Graphics2D) graphics.create();
                    Theme.smooth(g);
                    g.setColor(splitPane.getBackground());
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.setColor(Theme.mix(Theme.EDGE, Theme.DIM, 0.4));
                    float r = Math.max(1.2f, Theme.scaled(2) * 0.7f);
                    boolean horizontal = splitPane.getOrientation() == javax.swing.JSplitPane.HORIZONTAL_SPLIT;
                    for (int i = -1; i <= 1; i++) {
                        float cx = getWidth() / 2f + (horizontal ? 0 : i * r * 4);
                        float cy = getHeight() / 2f + (horizontal ? i * r * 4 : 0);
                        g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
                    }
                    g.dispose();
                }
            };
        }
    }

    // ---- Symbole ------------------------------------------------------------------------------------------------------

    /** Kästchen oder Auswahlkreis; ausgewählt in Messing mit Haken, sonst mit kontrastreichem Rand. */
    public static final class CheckIcon implements Icon {
        private final boolean round;

        public CheckIcon(boolean round) { this.round = round; }

        @Override
        public int getIconWidth() { return Theme.scaled(17); }

        @Override
        public int getIconHeight() { return Theme.scaled(17); }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var b = c instanceof AbstractButton button ? button : null;
            boolean on = b != null && b.getModel().isSelected();
            boolean hover = b != null && b.getModel().isRollover();
            boolean enabled = b == null || b.isEnabled();
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            float s = getIconWidth() - 2f;
            float x0 = x + 1f;
            float y0 = y + 1f;
            Color border = !enabled ? Theme.EDGE : on ? Theme.mix(Theme.BRASS, Theme.IRON, 0.3) : hover ? Theme.BRASS : Theme.DIM;
            Color fill = !enabled ? Theme.PANEL : on ? Theme.BRASS : Theme.SURFACE;
            var shape = round ? new Ellipse2D.Float(x0, y0, s, s) : Theme.roundRect(x0, y0, s, s, Theme.scaled(5));
            g.setColor(fill);
            g.fill(shape);
            g.setStroke(new BasicStroke(1.2f));
            g.setColor(border);
            g.draw(round ? new Ellipse2D.Float(x0 + 0.5f, y0 + 0.5f, s - 1, s - 1)
                    : Theme.roundRect(x0 + 0.5f, y0 + 0.5f, s - 1, s - 1, Theme.scaled(5)));
            if (on) {
                g.setColor(enabled ? (Theme.isLight() ? Theme.PANEL : Theme.BG) : Theme.DIM);
                if (round) {
                    float d = s * 0.38f;
                    g.fill(new Ellipse2D.Float(x0 + (s - d) / 2, y0 + (s - d) / 2, d, d));
                } else {
                    g.setStroke(new BasicStroke(Math.max(1.8f, s * 0.13f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    var tick = new Path2D.Float();
                    tick.moveTo(x0 + s * 0.26f, y0 + s * 0.52f);
                    tick.lineTo(x0 + s * 0.44f, y0 + s * 0.70f);
                    tick.lineTo(x0 + s * 0.76f, y0 + s * 0.30f);
                    g.draw(tick);
                }
            }
            g.dispose();
        }
    }

    /** Aufklapp-Dreieck der Bäume. */
    public static final class ArrowIcon implements Icon {
        private final boolean down;

        public ArrowIcon(boolean down) { this.down = down; }

        @Override
        public int getIconWidth() { return Theme.scaled(12); }

        @Override
        public int getIconHeight() { return Theme.scaled(12); }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            g.setColor(Theme.MUTED);
            float s = Theme.scaled(4);
            float cx = x + getIconWidth() / 2f;
            float cy = y + getIconHeight() / 2f;
            var path = new Path2D.Float();
            if (down) {
                path.moveTo(cx - s, cy - s / 2);
                path.lineTo(cx + s, cy - s / 2);
                path.lineTo(cx, cy + s / 2 + 1);
            } else {
                path.moveTo(cx - s / 2, cy - s);
                path.lineTo(cx - s / 2, cy + s);
                path.lineTo(cx + s / 2 + 1, cy);
            }
            path.closePath();
            g.fill(path);
            g.dispose();
        }
    }

    /** Rundes Symbol für Meldungsdialoge: Messing (Information), Bernstein (Warnung), Backsteinrot (Fehler). */
    public static final class GlyphIcon implements Icon {
        private final String glyph;
        private final int kind;

        public GlyphIcon(String glyph, int kind) {
            this.glyph = glyph;
            this.kind = kind;
        }

        @Override
        public int getIconWidth() { return Theme.scaled(38); }

        @Override
        public int getIconHeight() { return Theme.scaled(38); }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var g = (Graphics2D) graphics.create();
            Theme.smooth(g);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color color = kind == 0 ? Theme.BRASS : kind == 1 ? Theme.AMBER : Theme.RED;
            int s = getIconWidth();
            g.setColor(Theme.alpha(color, 46));
            g.fill(new Ellipse2D.Float(x, y, s, s));
            g.setColor(color);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new Ellipse2D.Float(x + 1, y + 1, s - 2, s - 2));
            g.setFont(Theme.sans(java.awt.Font.BOLD, s * 0.55f));
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(glyph, x + (s - metrics.stringWidth(glyph)) / 2f,
                    y + (s - metrics.getHeight()) / 2f + metrics.getAscent());
            g.dispose();
        }
    }
}
