package codeatlas.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.UIManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.InsetsUIResource;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Farben, Schriften und Grundbausteine des Designs. Dunkel heißt „Werkstatt“ (warmes Anthrazit mit Messing und
 * Kupfer), hell heißt „Eiche/Papier“. Die Farbfelder wechseln zur Laufzeit; deshalb nie in finalen Feldern merken.
 */
final class Theme {
    static Color BG = new Color(0x1F1B18);
    static Color PANEL = new Color(0x2A2420);
    static Color SURFACE = new Color(0x342D27);
    static Color EDGE = new Color(0x4F4439);
    static Color TEXT = new Color(0xEFE6D8);
    static Color MUTED = new Color(0xC2B4A1);
    static Color DIM = new Color(0x9A8C7A);
    /** Messing: Hauptakzent, aktive und markierte Elemente. Der alte Name MINT bleibt für bestehenden Code. */
    static Color MINT = new Color(0xC8943E);
    /** Kupfer: aktuelle Stelle, Fokus, Hinweise. Der alte Name GOLD bleibt für bestehenden Code. */
    static Color GOLD = new Color(0xDD8450);
    /** Lehm/Eiche hell: Pfeile, Startknoten, Warteschlange. Der alte Name BLUE bleibt für bestehenden Code. */
    static Color BLUE = new Color(0xCF9F78);
    static Color GREEN_SURFACE = new Color(0x4A3A27);
    static Color GOLD_SURFACE = new Color(0x573322);
    static Color RED = new Color(0xE27A6A);
    static Color RED_SURFACE = new Color(0x4E2824);
    static Color WOOD = new Color(0x8A5A35);
    static Color WOOD_LIGHT = new Color(0xB07A4A);
    static Color IRON = new Color(0x15120F);
    static Color GREEN = new Color(0x7C9D57);
    static Color AMBER = new Color(0xE2A83C);
    /** Neue, sprechende Namen für dieselben Farben wie MINT und GOLD. */
    static Color BRASS = MINT;
    static Color COPPER = GOLD;
    static Font MONO = Fonts.mono(Font.PLAIN, 14);

    private static boolean light;
    private static double scale = 1.0;

    private Theme() {}

    // ---- Schriften -------------------------------------------------------------------------------------------------

    static Font sans(int style, float size) { return Fonts.sans(style, size); }

    static Font mono(int style, float size) { return Fonts.mono(style, size); }

    // ---- Farbhilfen ------------------------------------------------------------------------------------------------

    static Color mix(Color a, Color b, double part) {
        double p = Math.max(0, Math.min(1, part));
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * p),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * p),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * p));
    }

    static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    static double contrastRatio(Color a, Color b) {
        double x = luminance(a);
        double y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(Color color) {
        double[] channel = {color.getRed() / 255.0, color.getGreen() / 255.0, color.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            channel[i] = channel[i] <= 0.03928 ? channel[i] / 12.92 : Math.pow((channel[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channel[0] + 0.7152 * channel[1] + 0.0722 * channel[2];
    }

    // ---- Standardwerte der Oberfläche -----------------------------------------------------------------------------

    static void apply() {
        var d = UIManager.getDefaults();
        // Eigene Bedienelemente (Reiter, Schieber, Scrollbalken, Schaltflächen, Auswahlfelder, Teiler).
        UIManager.put("TabbedPaneUI", "codeatlas.ui.WorkshopUi$Tabs");
        UIManager.put("ScrollBarUI", "codeatlas.ui.WorkshopUi$Scroll");
        UIManager.put("SliderUI", "codeatlas.ui.WorkshopUi$SliderLook");
        UIManager.put("ButtonUI", "codeatlas.ui.WorkshopUi$Buttons");
        UIManager.put("ToggleButtonUI", "codeatlas.ui.WorkshopUi$Buttons");
        UIManager.put("ComboBoxUI", "codeatlas.ui.WorkshopUi$Combo");
        UIManager.put("SplitPaneUI", "codeatlas.ui.WorkshopUi$Split");
        UIManager.put("ProgressBarUI", "codeatlas.ui.WorkshopUi$Progress");
        UIManager.put("CheckBox.icon", new WorkshopUi.CheckIcon(false));
        UIManager.put("RadioButton.icon", new WorkshopUi.CheckIcon(true));
        UIManager.put("CheckBoxMenuItem.checkIcon", new WorkshopUi.CheckIcon(false));
        UIManager.put("RadioButtonMenuItem.checkIcon", new WorkshopUi.CheckIcon(true));
        UIManager.put("Tree.expandedIcon", new WorkshopUi.ArrowIcon(true));
        UIManager.put("Tree.collapsedIcon", new WorkshopUi.ArrowIcon(false));
        UIManager.put("OptionPane.informationIcon", new WorkshopUi.GlyphIcon("i", 0));
        UIManager.put("OptionPane.questionIcon", new WorkshopUi.GlyphIcon("?", 0));
        UIManager.put("OptionPane.warningIcon", new WorkshopUi.GlyphIcon("!", 1));
        UIManager.put("OptionPane.errorIcon", new WorkshopUi.GlyphIcon("×", 2));

        for (String key : new String[]{"Panel", "OptionPane", "Viewport", "TabbedPane", "ScrollPane", "Slider",
                "FileChooser", "SplitPane", "ColorChooser", "RootPane"}) {
            UIManager.put(key + ".background", PANEL);
        }
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.foreground", TEXT);
        UIManager.put("OptionPane.yesButtonText", "Ja");
        UIManager.put("OptionPane.noButtonText", "Nein");
        UIManager.put("OptionPane.cancelButtonText", "Abbrechen");
        UIManager.put("OptionPane.okButtonText", "OK");
        UIManager.put("FileChooser.openButtonText", "Öffnen");
        UIManager.put("FileChooser.saveButtonText", "Speichern");
        UIManager.put("FileChooser.cancelButtonText", "Abbrechen");
        UIManager.put("FileChooser.lookInLabelText", "Suchen in:");
        UIManager.put("FileChooser.saveInLabelText", "Speichern in:");
        UIManager.put("FileChooser.fileNameLabelText", "Dateiname:");
        UIManager.put("FileChooser.filesOfTypeLabelText", "Dateityp:");
        UIManager.put("FileChooser.upFolderToolTipText", "Eine Ebene höher");
        UIManager.put("FileChooser.homeFolderToolTipText", "Persönlicher Ordner");
        UIManager.put("FileChooser.newFolderToolTipText", "Neuer Ordner");
        for (String key : new String[]{"Label", "OptionPane.message", "TabbedPane",
                "Button", "CheckBox", "ToggleButton", "RadioButton", "RadioButtonMenuItem", "CheckBoxMenuItem",
                "MenuItem", "Menu", "List", "Table", "Tree", "TableHeader", "PopupMenu", "TitledBorder",
                "ProgressBar", "Spinner", "FormattedTextField", "PasswordField", "TextArea", "TextPane",
                "EditorPane", "TextField"}) {
            UIManager.put(key + ".foreground", TEXT);
        }
        UIManager.put("TitledBorder.titleColor", MUTED);
        UIManager.put("Button.background", SURFACE);
        UIManager.put("ToggleButton.background", SURFACE);
        UIManager.put("OptionPane.buttonAreaBorder", new BorderUIResource(BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        UIManager.put("CheckBox.background", PANEL);
        UIManager.put("RadioButton.background", PANEL);
        UIManager.put("CheckBox.focus", MINT);
        UIManager.put("RadioButton.focus", MINT);
        UIManager.put("Button.border", new BorderUIResource(padding(scaled(6), scaled(12), scaled(6))));
        UIManager.put("ToggleButton.border", new BorderUIResource(padding(scaled(6), scaled(12), scaled(6))));
        UIManager.put("ComboBox.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                new RoundBorder(6, false), BorderFactory.createEmptyBorder(2, 4, 2, 2))));
        UIManager.put("Button.focus", MINT);
        UIManager.put("ToggleButton.focus", MINT);

        for (String key : new String[]{"TextField", "FormattedTextField", "PasswordField", "TextArea", "TextPane",
                "EditorPane", "Spinner", "Spinner.arrowButton"}) {
            UIManager.put(key + ".background", SURFACE);
        }
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextArea.caretForeground", TEXT);
        UIManager.put("TextField.inactiveForeground", DIM);
        UIManager.put("TextField.inactiveBackground", PANEL);
        UIManager.put("TextField.selectionBackground", WOOD);
        UIManager.put("TextField.selectionForeground", light ? PANEL : TEXT);
        UIManager.put("TextArea.selectionBackground", WOOD);
        UIManager.put("TextArea.selectionForeground", light ? PANEL : TEXT);
        UIManager.put("TextField.border", new BorderUIResource(fieldBorder()));
        UIManager.put("FormattedTextField.border", new BorderUIResource(fieldBorder()));
        UIManager.put("PasswordField.border", new BorderUIResource(fieldBorder()));
        UIManager.put("Spinner.border", new BorderUIResource(fieldBorder()));
        UIManager.put("ComboBox.background", SURFACE);
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", WOOD);
        UIManager.put("ComboBox.selectionForeground", light ? PANEL : TEXT);
        UIManager.put("ComboBox.buttonBackground", SURFACE);
        UIManager.put("ComboBox.disabledBackground", PANEL);
        UIManager.put("ComboBox.disabledForeground", DIM);

        UIManager.put("List.background", PANEL);
        UIManager.put("List.selectionBackground", WOOD);
        UIManager.put("List.selectionForeground", light ? PANEL : TEXT);
        UIManager.put("Table.background", PANEL);
        UIManager.put("Table.gridColor", EDGE);
        UIManager.put("Table.selectionBackground", GREEN_SURFACE);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("TableHeader.background", SURFACE);
        UIManager.put("TableHeader.cellBorder", new BorderUIResource(new HeaderCellBorder()));
        UIManager.put("Tree.background", PANEL);
        UIManager.put("Tree.textBackground", PANEL);
        UIManager.put("Tree.textForeground", TEXT);
        UIManager.put("Tree.selectionBackground", GREEN_SURFACE);
        UIManager.put("Tree.selectionForeground", TEXT);
        UIManager.put("Tree.selectionBorderColor", GREEN_SURFACE);
        UIManager.put("Tree.hash", EDGE);
        UIManager.put("Tree.line", EDGE);

        UIManager.put("TabbedPane.tabInsets", new InsetsUIResource(scaled(6), scaled(10), scaled(6), scaled(10)));
        UIManager.put("TabbedPane.selected", PANEL);
        UIManager.put("TabbedPane.contentAreaColor", PANEL);
        UIManager.put("TabbedPane.highlight", EDGE);
        UIManager.put("TabbedPane.light", EDGE);
        UIManager.put("TabbedPane.darkShadow", EDGE);
        UIManager.put("TabbedPane.shadow", EDGE);
        UIManager.put("TabbedPane.focus", MINT);

        UIManager.put("ScrollBar.background", PANEL);
        UIManager.put("ScrollBar.thumb", EDGE);
        UIManager.put("ScrollBar.track", PANEL);
        UIManager.put("ScrollPane.border", new BorderUIResource(BorderFactory.createEmptyBorder()));
        UIManager.put("SplitPane.border", new BorderUIResource(BorderFactory.createEmptyBorder()));
        UIManager.put("SplitPane.dividerSize", scaled(8));
        UIManager.put("Slider.foreground", COPPER);
        UIManager.put("Slider.focus", PANEL);

        UIManager.put("ToolTip.background", SURFACE);
        UIManager.put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                new RoundBorder(6, true), BorderFactory.createEmptyBorder(3, 7, 3, 7))));

        UIManager.put("ProgressBar.foreground", MINT);
        UIManager.put("ProgressBar.background", SURFACE);
        UIManager.put("ProgressBar.selectionForeground", BG);
        UIManager.put("ProgressBar.selectionBackground", TEXT);
        UIManager.put("ProgressBar.border", new BorderUIResource(new RoundBorder(6, false)));

        for (String key : new String[]{"MenuBar", "Menu", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem",
                "PopupMenu"}) {
            UIManager.put(key + ".background", SURFACE);
        }
        for (String key : new String[]{"Menu", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem"}) {
            UIManager.put(key + ".selectionBackground", WOOD);
            UIManager.put(key + ".selectionForeground", light ? PANEL : TEXT);
            UIManager.put(key + ".acceleratorForeground", MUTED);
            UIManager.put(key + ".acceleratorSelectionForeground", light ? PANEL : TEXT);
            UIManager.put(key + ".disabledForeground", DIM);
            UIManager.put(key + ".border", new BorderUIResource(BorderFactory.createEmptyBorder(
                    scaled(5), scaled(10), scaled(5), scaled(10))));
        }
        UIManager.put("PopupMenu.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                new RoundBorder(6, true), BorderFactory.createEmptyBorder(4, 2, 4, 2))));
        UIManager.put("Separator.foreground", EDGE);
        UIManager.put("Separator.background", SURFACE);
        UIManager.put("OptionPane.border", new BorderUIResource(BorderFactory.createEmptyBorder(
                scaled(14), scaled(16), scaled(8), scaled(16))));

        // Metal-Farbtöne, die manche Bausteine (Dateiauswahl, Dialoge) direkt abfragen.
        for (String key : new String[]{"control", "menu", "window", "desktop"}) UIManager.put(key, new ColorUIResource(PANEL));
        UIManager.put("text", new ColorUIResource(TEXT));
        UIManager.put("textText", new ColorUIResource(TEXT));
        UIManager.put("controlText", new ColorUIResource(TEXT));
        UIManager.put("menuText", new ColorUIResource(TEXT));
        UIManager.put("infoText", new ColorUIResource(TEXT));
        UIManager.put("info", new ColorUIResource(SURFACE));
        UIManager.put("textHighlight", new ColorUIResource(WOOD));
        UIManager.put("textHighlightText", new ColorUIResource(light ? PANEL : TEXT));
        UIManager.put("controlShadow", new ColorUIResource(EDGE));
        UIManager.put("controlDkShadow", new ColorUIResource(EDGE));
        UIManager.put("controlHighlight", new ColorUIResource(EDGE));
        UIManager.put("controlLtHighlight", new ColorUIResource(EDGE));

        // Schriften der Standardbausteine; skaliert mit der aktuellen Oberflächengröße.
        float base = (float) scaled(13);
        FontUIResource regular = new FontUIResource(sans(Font.PLAIN, base));
        FontUIResource bold = new FontUIResource(sans(Font.BOLD, base));
        for (String key : new String[]{"Label", "CheckBox", "RadioButton", "ComboBox", "TextField", "FormattedTextField",
                "PasswordField", "TextArea", "TextPane", "EditorPane", "Table", "List", "Tree", "Menu", "MenuItem",
                "CheckBoxMenuItem", "RadioButtonMenuItem", "PopupMenu", "ToolTip", "ProgressBar", "Spinner",
                "TitledBorder", "TabbedPane", "TableHeader", "OptionPane.messageFont", "OptionPane.buttonFont",
                "Button", "ToggleButton", "MenuBar"}) {
            String name = key.contains(".") ? key : key + ".font";
            if (key.contains(".")) {
                d.put(name, key.endsWith("buttonFont") ? bold : regular);
            } else {
                d.put(name, key.equals("Button") || key.equals("ToggleButton") || key.equals("TableHeader") ? bold : regular);
            }
        }
        UIManager.put("ToolTip.font", new FontUIResource(sans(Font.PLAIN, (float) scaled(12))));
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
        return light ? new Color(0x6B5844) : new Color(0xB4A48E);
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
                GREEN_SURFACE, GOLD_SURFACE, RED, RED_SURFACE, WOOD, WOOD_LIGHT, IRON, GREEN, AMBER};
    }

    private static void assign(Color[] colors) {
        BG = colors[0]; PANEL = colors[1]; SURFACE = colors[2]; EDGE = colors[3]; TEXT = colors[4];
        MUTED = colors[5]; DIM = colors[6]; MINT = colors[7]; GOLD = colors[8]; BLUE = colors[9];
        GREEN_SURFACE = colors[10]; GOLD_SURFACE = colors[11]; RED = colors[12]; RED_SURFACE = colors[13];
        WOOD = colors[14]; WOOD_LIGHT = colors[15]; IRON = colors[16]; GREEN = colors[17]; AMBER = colors[18];
        BRASS = MINT;
        COPPER = GOLD;
    }

    static Color[] dark() {
        return new Color[]{new Color(0x1F1B18), new Color(0x2A2420), new Color(0x342D27), new Color(0x4F4439),
                new Color(0xEFE6D8), new Color(0xC2B4A1), new Color(0x9A8C7A), new Color(0xC8943E),
                new Color(0xDD8450), new Color(0xCF9F78), new Color(0x4A3A27), new Color(0x573322),
                new Color(0xE27A6A), new Color(0x4E2824), new Color(0x8A5A35), new Color(0xB07A4A),
                new Color(0x15120F), new Color(0x7C9D57), new Color(0xE2A83C)};
    }

    private static Color[] bright() {
        return new Color[]{new Color(0xE3D4B8), new Color(0xF4EDE1), new Color(0xEBDCC3), new Color(0xB09A78),
                new Color(0x2B2118), new Color(0x5A4A3A), new Color(0x745F49), new Color(0x84570D),
                new Color(0xA2491F), new Color(0x7A4A2A), new Color(0xECD9A8), new Color(0xF0CFB0),
                new Color(0xA63A2E), new Color(0xF1CDC4), new Color(0x8F5A2F), new Color(0xB88555),
                new Color(0x4A3D33), new Color(0x4C6B30), new Color(0x8A5A00)};
    }

    /** Wechselt zwischen Hell und Dunkel und färbt bereits vorhandene Komponenten um. */
    static void useLight(boolean wantLight, Container root) {
        if (wantLight == light) return;
        Color[] before = palette();
        light = wantLight;
        assign(wantLight ? bright() : dark());
        headerCache = null;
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
                text.setSelectedTextColor(mapped(text.getSelectedTextColor(), before, after));
            }
            if (jc instanceof javax.swing.JTable table) {
                table.setGridColor(mapped(table.getGridColor(), before, after));
                table.setSelectionBackground(mapped(table.getSelectionBackground(), before, after));
                table.setSelectionForeground(mapped(table.getSelectionForeground(), before, after));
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
        if (border instanceof javax.swing.border.MatteBorder matte && matte.getMatteColor() != null) {
            Insets in = matte.getBorderInsets();
            return BorderFactory.createMatteBorder(in.top, in.left, in.bottom, in.right,
                    mapped(matte.getMatteColor(), before, after));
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
        UIManager.put("SplitPane.dividerSize", scaled(8));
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

    // ---- Bausteine -------------------------------------------------------------------------------------------------

    /** Überschrift (bold) oder Beschriftung; Größen sind Grundgrößen und werden mit der Oberfläche skaliert. */
    static JLabel label(String title, int size, boolean bold, Color color) {
        var label = new JLabel(title) {
            @Override
            public Font getFont() {
                return Fonts.safe(super.getFont(), getText());
            }
        };
        label.setFont(sans(bold ? Font.BOLD : Font.PLAIN, scaled(size)));
        label.setForeground(color);
        return label;
    }

    /** Das Symbol der App als Marke neben dem Titel (statt eines Schriftzeichens, das nicht jede Schrift hat). */
    static JLabel brandMark() {
        var label = new JLabel("", new javax.swing.ImageIcon(AppIcon.render(scaled(40))), JLabel.LEADING);
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 2));
        return label;
    }

    static JButton button(String name, boolean primary) {
        return new FlatButton(name, primary, false);
    }

    /** Kleinere Schaltfläche für schmale Bereiche (Schulmodus); sonst gleich. */
    static JButton compactButton(String name, boolean primary) {
        return new FlatButton(name, primary, true);
    }

    static Border padding(int top, int horizontal, int bottom) {
        return BorderFactory.createEmptyBorder(top, horizontal, bottom, horizontal);
    }

    /** Eingabefeld: 1-px-Linie mit runden Ecken und Innenabstand; Farben werden beim Zeichnen gelesen. */
    static Border fieldBorder() {
        return BorderFactory.createCompoundBorder(new RoundBorder(6, false), BorderFactory.createEmptyBorder(4, 8, 4, 8));
    }

    /** Hauptkarte: abgerundet, feine Linie, weicher Schatten und vier Nietpunkte in den Ecken. */
    static JPanel card() {
        return new Card();
    }

    static JScrollPane scroll(JComponent component) {
        var pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getVerticalScrollBar().setUnitIncrement(18);
        return pane;
    }

    static RoundRectangle2D.Float roundRect(float x, float y, float w, float h, float arc) {
        return new RoundRectangle2D.Float(x, y, w, h, arc, arc);
    }

    static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /**
     * Zeichnet eine Schaltfläche in allen Zuständen: Ruhe, Hover, Gedrückt, Fokus, Gesperrt, Eingeschaltet.
     * Messing füllt Hauptaktionen und eingeschaltete Umschalter, sonst liegt dunkles Holz unter dem Text.
     */
    static void paintButton(Graphics2D g, int width, int height, boolean primary, boolean enabled, boolean hover,
                            boolean pressed, boolean focus, boolean on) {
        smooth(g);
        float arc = scaled(8);
        boolean accent = (primary || on) && enabled;
        Color fill = accent ? MINT : SURFACE;
        if (!enabled) fill = mix(SURFACE, PANEL, 0.45);
        else if (pressed) fill = mix(fill, IRON, accent ? 0.20 : 0.30);
        else if (hover) fill = accent ? mix(fill, light ? PANEL : TEXT, 0.16) : mix(fill, WOOD_LIGHT, light ? 0.30 : 0.28);
        Color line = !enabled ? mix(EDGE, PANEL, 0.4)
                : accent ? mix(fill, IRON, 0.35)
                : hover || pressed ? mix(EDGE, WOOD_LIGHT, 0.7) : EDGE;
        var shape = roundRect(0.5f, 0.5f, width - 1f, height - 1f, arc);
        g.setColor(fill);
        g.fill(shape);
        if (enabled && !pressed) {
            // feine Innenkante oben: wirkt wie ein leicht gewölbtes Blech
            var clip = g.getClip();
            g.clip(shape);
            g.setColor(alpha(light ? PANEL : TEXT, accent ? 60 : 22));
            g.drawLine(Math.round(arc / 2), 1, width - Math.round(arc / 2) - 1, 1);
            g.setClip(clip);
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(line);
        g.draw(shape);
        if (focus && enabled) {
            g.setStroke(new BasicStroke(1.6f));
            g.setColor(accent ? (light ? PANEL : TEXT) : COPPER);
            g.draw(roundRect(2.2f, 2.2f, width - 4.4f, height - 4.4f, Math.max(2, arc - 2)));
        }
    }

    static Color buttonText(boolean primary, boolean enabled, boolean on) {
        if (!enabled) return DIM;
        return primary || on ? (light ? PANEL : BG) : TEXT;
    }

    private static final class FlatButton extends JButton {
        private final boolean primary;

        FlatButton(String name, boolean primary, boolean compact) {
            super(name);
            this.primary = primary;
            setFont(sans(Font.BOLD, scaled(compact ? 12 : 13)));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(compact ? padding(scaled(6), scaled(12), scaled(6)) : padding(scaled(8), scaled(14), scaled(8)));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setForeground(primary ? BG : TEXT);
        }

        @Override
        public Font getFont() {
            return Fonts.safe(super.getFont(), getText());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            var model = getModel();
            paintButton(g, getWidth(), getHeight(), primary, isEnabled(), model.isRollover(),
                    model.isArmed() && model.isPressed(), isFocusOwner(), false);
            g.dispose();
            setForeground(buttonText(primary, isEnabled(), false));
            super.paintComponent(graphics);
        }
    }

    /** Kopfzelle von Tabellen: feine Linie unten statt grauem Relief. */
    static final class HeaderCellBorder extends AbstractBorder {
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            g.setColor(EDGE);
            g.drawLine(x, y + h - 1, x + w - 1, y + h - 1);
        }

        @Override
        public Insets getBorderInsets(Component c) { return new Insets(4, 8, 5, 8); }
    }

    private static final class Card extends JPanel {
        private static final int ARC = 8;

        Card() {
            super(new java.awt.BorderLayout());
            setOpaque(false);
            setBackground(PANEL);
            setBorder(BorderFactory.createEmptyBorder(scaled(6), scaled(6), scaled(9), scaled(6)));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            smooth(g);
            int w = getWidth();
            int h = getHeight() - 3;
            float arc = scaled(ARC);
            // weicher Schatten: drei versetzte, sehr durchsichtige Flächen
            for (int i = 3; i >= 1; i--) {
                g.setColor(alpha(IRON, light ? 16 : 34));
                g.fill(roundRect(0.5f, i + 0.5f, w - 1f, h - 1f, arc));
            }
            g.setColor(getBackground());
            g.fill(roundRect(0.5f, 0.5f, w - 1f, h - 1f, arc));
            g.setColor(EDGE);
            g.setStroke(new BasicStroke(1f));
            g.draw(roundRect(0.5f, 0.5f, w - 1f, h - 1f, arc));
            // Nietpunkte in den vier Ecken
            int inset = scaled(5);
            float r = Math.max(1.5f, scaled(2) * 0.8f);
            int[][] spots = {{inset, inset}, {w - 1 - inset, inset}, {inset, h - 1 - inset}, {w - 1 - inset, h - 1 - inset}};
            for (int[] spot : spots) rivet(g, spot[0], spot[1], r);
            g.dispose();
        }
    }

    private static void rivet(Graphics2D g, float cx, float cy, float r) {
        g.setColor(alpha(IRON, light ? 50 : 150));
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r + 0.8f, r * 2, r * 2));
        g.setColor(mix(EDGE, light ? IRON : TEXT, 0.22));
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
        g.setColor(alpha(light ? PANEL : TEXT, 110));
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - r * 0.55f, cy - r * 0.6f, r * 0.7f, r * 0.7f));
    }

    // ---- Kopfbereich: Holzton mit Maserung und Messingleiste ----------------------------------------------------

    private static BufferedImage headerCache;

    /** Malt den Kopfbereich eines Arbeitsbereichs hinter seine erste Komponente (die Werkzeugleiste). */
    static void paintHeaderFor(Graphics graphics, Container root) {
        if (root.getComponentCount() == 0) return;
        Component band = root.getComponent(0);
        int height = band.getY() + band.getHeight() + scaled(8);
        var g = (Graphics2D) graphics.create();
        paintHeader(g, root.getWidth(), Math.min(height, root.getHeight()));
        g.dispose();
    }

    /**
     * Malt den Kopfbereich (Titelzeile): sehr dezente Holzmaserung als Verlauf und feine Linien, darunter eine dünne
     * Messing-Zierleiste. Nur im Kopf, nie auf Leseflächen.
     */
    static void paintHeader(Graphics2D g, int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (headerCache == null || headerCache.getWidth() != width || headerCache.getHeight() != height) {
            headerCache = renderHeader(width, height);
        }
        g.drawImage(headerCache, 0, 0, null);
    }

    private static BufferedImage renderHeader(int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        smooth(g);
        Color top = light ? new Color(0xDCC9A5) : new Color(0x30271F);
        Color bottom = light ? new Color(0xE7D8BB) : new Color(0x241E19);
        g.setPaint(new GradientPaint(0, 0, top, 0, height, bottom));
        g.fillRect(0, 0, width, height);
        var random = new Random(7);
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < Math.max(6, height / 3); i++) {
            float y0 = random.nextFloat() * height;
            float amplitude = 1.5f + random.nextFloat() * 5f;
            float wave = 140 + random.nextFloat() * 340;
            float phase = random.nextFloat() * 6.28f;
            boolean dark = random.nextBoolean();
            Color tone = light ? (dark ? new Color(0x7A5530) : new Color(0xFFF4DD)) : (dark ? IRON : new Color(0x9A6A3C));
            g.setColor(alpha(tone, light ? (dark ? 20 : 34) : (dark ? 44 : 18)));
            var path = new Path2D.Float();
            for (int x = 0; x <= width; x += 8) {
                float y = y0 + (float) Math.sin(x / wave + phase) * amplitude + (float) Math.sin(x / (wave * 0.31) + phase) * 0.8f;
                if (x == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            g.draw(path);
        }
        // Messing-Zierleiste und feine Schattenkante darunter
        Color brass = light ? new Color(0xB98A3E) : new Color(0xC8943E);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(mix(brass, light ? new Color(0xF4EDE1) : new Color(0xEFE6D8), 0.0));
        g.fillRect(0, height - 3, width, 2);
        g.setColor(alpha(light ? new Color(0xFFF4DD) : new Color(0xEFE6D8), 90));
        g.drawLine(0, height - 3, width, height - 3);
        g.setColor(alpha(IRON, light ? 70 : 170));
        g.fillRect(0, height - 1, width, 1);
        g.dispose();
        return image;
    }
}
