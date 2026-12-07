package codeatlas.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.UIManager;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

final class Theme {
    static Color BG = new Color(0x121923);
    static Color PANEL = new Color(0x1A2532);
    static Color SURFACE = new Color(0x223141);
    static Color EDGE = new Color(0x3B4B5B);
    static Color TEXT = new Color(0xF2F4F1);
    static Color MUTED = new Color(0xAEBDCB);
    static Color DIM = new Color(0x8094A6);
    static Color MINT = new Color(0x98E7C8);
    static Color GOLD = new Color(0xFFD27D);
    static Color BLUE = new Color(0xB5C9F6);
    static Color GREEN_SURFACE = new Color(0x284339);
    static Color GOLD_SURFACE = new Color(0x494031);
    static Color RED = new Color(0xFF8A80);
    static Color RED_SURFACE = new Color(0x4A2D33);
    static Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 14);

    private static boolean light;
    private static double scale = 1.0;

    private Theme() {}

    static void apply() {
        for (String key : new String[]{"Panel", "OptionPane", "Viewport", "TabbedPane", "ScrollPane", "Slider"}) {
            UIManager.put(key + ".background", PANEL);
        }
        for (String key : new String[]{"Label", "OptionPane.message", "TabbedPane", "Button", "CheckBox", "ToggleButton",
                "RadioButton", "RadioButtonMenuItem", "CheckBoxMenuItem", "MenuItem", "Menu", "List", "Table"}) {
            UIManager.put(key + ".foreground", TEXT);
        }
        UIManager.put("TextField.background", SURFACE);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("CheckBox.background", PANEL);
        UIManager.put("ComboBox.background", SURFACE);
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", GREEN_SURFACE);
        UIManager.put("ComboBox.selectionForeground", TEXT);
        UIManager.put("TabbedPane.tabInsets", new java.awt.Insets(3, 5, 3, 5));
        UIManager.put("TabbedPane.selected", SURFACE);
        UIManager.put("TabbedPane.contentAreaColor", PANEL);
        UIManager.put("TabbedPane.highlight", EDGE);
        UIManager.put("TabbedPane.light", EDGE);
        UIManager.put("TabbedPane.darkShadow", EDGE);
        UIManager.put("TabbedPane.shadow", EDGE);
        UIManager.put("ScrollBar.background", PANEL);
        UIManager.put("ScrollBar.thumb", EDGE);
        UIManager.put("ScrollBar.track", SURFACE);
        UIManager.put("ToolTip.background", SURFACE);
        UIManager.put("ToolTip.foreground", TEXT);
    }

    static boolean isLight() { return light; }

    /**
     * Umbrechender Inhalt (Text, WrapLayout) hängt mit seiner Höhe von der Breite ab. Ändert sich die Breite,
     * wird der zwischengespeicherte Größenwunsch verworfen und neu angeordnet.
     */
    static <T extends JComponent> T relayoutOnWidth(T component) {
        component.addComponentListener(new java.awt.event.ComponentAdapter() {
            private int width = -1;

            @Override
            public void componentResized(java.awt.event.ComponentEvent event) {
                if (component.getWidth() != width) {
                    width = component.getWidth();
                    component.revalidate();
                }
            }
        });
        return component;
    }

    /** Linienfarbe für Graphkanten: in beiden Designs gut sichtbar auf PANEL. */
    static Color edgeLine() {
        return light ? new Color(0x5A6C80) : new Color(0x8DA2B7);
    }

    /**
     * Übernimmt für eine nachträglich eingebaute Komponente (z. B. das Schulmodus-Panel, das im dunklen
     * Standarddesign gebaut wird) das aktuelle Design und die aktuelle Skalierung.
     */
    static void adopt(Container component) {
        if (light) recolor(component, dark(), palette());
        if (scale != 1.0) resize(component, scale);
        component.revalidate();
        component.repaint();
    }

    static double scale() { return scale; }

    static int scaled(int size) { return (int) Math.round(size * scale); }

    static Color[] palette() {
        return new Color[]{BG, PANEL, SURFACE, EDGE, TEXT, MUTED, DIM, MINT, GOLD, BLUE,
                GREEN_SURFACE, GOLD_SURFACE, RED, RED_SURFACE};
    }

    private static void assign(Color[] colors) {
        BG = colors[0]; PANEL = colors[1]; SURFACE = colors[2]; EDGE = colors[3]; TEXT = colors[4];
        MUTED = colors[5]; DIM = colors[6]; MINT = colors[7]; GOLD = colors[8]; BLUE = colors[9];
        GREEN_SURFACE = colors[10]; GOLD_SURFACE = colors[11]; RED = colors[12]; RED_SURFACE = colors[13];
    }

    static Color[] dark() {
        return new Color[]{new Color(0x121923), new Color(0x1A2532), new Color(0x223141), new Color(0x3B4B5B),
                new Color(0xF2F4F1), new Color(0xAEBDCB), new Color(0x8094A6), new Color(0x98E7C8),
                new Color(0xFFD27D), new Color(0xB5C9F6), new Color(0x284339), new Color(0x494031),
                new Color(0xFF8A80), new Color(0x4A2D33)};
    }

    private static Color[] bright() {
        return new Color[]{new Color(0xEEF2F6), new Color(0xFFFFFF), new Color(0xE3E9EF), new Color(0xAEBBC8),
                new Color(0x17212B), new Color(0x44556A), new Color(0x66788A), new Color(0x0B6E4F),
                new Color(0x8A5200), new Color(0x1B4DB1), new Color(0xCDEEDD), new Color(0xFBE6B8),
                new Color(0xB3261E), new Color(0xFBD9D6)};
    }

    /** Wechselt zwischen Hell und Dunkel und färbt bereits vorhandene Komponenten um. */
    static void useLight(boolean wantLight, Container root) {
        if (wantLight == light) return;
        Color[] before = palette();
        light = wantLight;
        assign(wantLight ? bright() : dark());
        apply();
        if (root != null) {
            javax.swing.SwingUtilities.updateComponentTreeUI(root);
            recolor(root, before, palette());
            root.repaint();
        }
    }

    private static Color mapped(Color color, Color[] before, Color[] after) {
        if (color == null) return null;
        for (int i = 0; i < before.length; i++) {
            if (before[i].getRGB() == color.getRGB()) return after[i];
        }
        return color;
    }

    private static void recolor(Component component, Color[] before, Color[] after) {
        component.setBackground(mapped(component.getBackground(), before, after));
        component.setForeground(mapped(component.getForeground(), before, after));
        if (component instanceof JComponent jc) {
            jc.setBorder(remap(jc.getBorder(), before, after));
            if (jc instanceof javax.swing.text.JTextComponent text) {
                text.setCaretColor(mapped(text.getCaretColor(), before, after));
                text.setSelectionColor(mapped(text.getSelectionColor(), before, after));
            }
            if (jc instanceof javax.swing.JTable table) {
                table.setGridColor(mapped(table.getGridColor(), before, after));
                table.getTableHeader().setBackground(mapped(table.getTableHeader().getBackground(), before, after));
                table.getTableHeader().setForeground(mapped(table.getTableHeader().getForeground(), before, after));
            }
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) recolor(child, before, after);
        }
    }

    private static Border remap(Border border, Color[] before, Color[] after) {
        if (border instanceof javax.swing.border.LineBorder line) {
            return BorderFactory.createLineBorder(mapped(line.getLineColor(), before, after), line.getThickness());
        }
        if (border instanceof javax.swing.border.CompoundBorder compound) {
            return BorderFactory.createCompoundBorder(remap(compound.getOutsideBorder(), before, after),
                    remap(compound.getInsideBorder(), before, after));
        }
        return border;
    }

    /** Skaliert die gesamte Oberfläche (z. B. für den Beamer); factor 1.0 ist die Normalgröße. */
    static void scaleUi(double factor, Container root) {
        double ratio = factor / scale;
        if (Math.abs(ratio - 1) < 0.001) return;
        scale = factor;
        MONO = MONO.deriveFont((float) Math.round(14 * scale));
        var defaults = UIManager.getDefaults();
        for (Object key : java.util.Collections.list(defaults.keys())) {
            if (defaults.get(key) instanceof Font font && !(font instanceof javax.swing.plaf.FontUIResource)) continue;
            if (defaults.get(key) instanceof Font font) {
                UIManager.put(key, new javax.swing.plaf.FontUIResource(font.deriveFont((float) (font.getSize2D() * ratio))));
            }
        }
        if (root != null) {
            resize(root, ratio);
            root.revalidate();
            root.repaint();
        }
    }

    private static void resize(Component component, double ratio) {
        Font font = component.getFont();
        if (font != null) component.setFont(font.deriveFont((float) (font.getSize2D() * ratio)));
        if (component instanceof javax.swing.JTable table) {
            table.setRowHeight((int) Math.round(table.getRowHeight() * ratio));
            table.getTableHeader().setFont(table.getFont());
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) resize(child, ratio);
        }
    }

    static JLabel label(String title, int size, boolean bold, Color color) {
        var label = new JLabel(title);
        label.setFont(new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, scaled(size)));
        label.setForeground(color);
        return label;
    }

    static JButton button(String name, boolean primary) {
        return new FlatButton(name, primary);
    }

    static Border padding(int top, int horizontal, int bottom) {
        return BorderFactory.createEmptyBorder(top, horizontal, bottom, horizontal);
    }

    static JPanel card() {
        var panel = new JPanel(new java.awt.BorderLayout());
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createLineBorder(EDGE));
        return panel;
    }

    static JScrollPane scroll(JComponent component) {
        var pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getVerticalScrollBar().setUnitIncrement(18);
        return pane;
    }

    private static final class FlatButton extends JButton {
        private final boolean primary;

        FlatButton(String name, boolean primary) {
            super(name);
            this.primary = primary;
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, scaled(13)));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorder(padding(8, 13, 8));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setForeground(primary ? BG : TEXT);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = isEnabled() && primary ? MINT : SURFACE;
            g.setColor(getModel().isRollover() && isEnabled() ? fill.brighter() : fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g.setColor(isFocusOwner() ? GOLD : EDGE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
