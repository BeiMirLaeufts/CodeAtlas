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
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

final class Theme {
    static final Color BG = new Color(0x121923);
    static final Color PANEL = new Color(0x1A2532);
    static final Color SURFACE = new Color(0x223141);
    static final Color EDGE = new Color(0x3B4B5B);
    static final Color TEXT = new Color(0xF2F4F1);
    static final Color MUTED = new Color(0xAEBDCB);
    static final Color DIM = new Color(0x8094A6);
    static final Color MINT = new Color(0x98E7C8);
    static final Color GOLD = new Color(0xFFD27D);
    static final Color BLUE = new Color(0xB5C9F6);
    static final Color GREEN_SURFACE = new Color(0x284339);
    static final Color GOLD_SURFACE = new Color(0x494031);
    static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 14);

    private Theme() {}

    static void apply() {
        for (String key : new String[]{"Panel", "OptionPane", "Viewport", "TabbedPane", "ScrollPane", "Slider"}) {
            UIManager.put(key + ".background", PANEL);
        }
        for (String key : new String[]{"Label", "OptionPane.message", "TabbedPane", "Button", "CheckBox"}) {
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

    static JLabel label(String title, int size, boolean bold, Color color) {
        var label = new JLabel(title);
        label.setFont(new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, size));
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
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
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
