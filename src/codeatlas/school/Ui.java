package codeatlas.school;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Font;
import codeatlas.ui.Fonts;

/** Gemeinsames Aussehen der Schulmodus-Oberfläche (passend zum dunklen CodeAtlas-Thema). */
final class Ui {
    // Entsprechen den dunklen Werten von codeatlas.ui.Theme; Theme.adopt färbt sie im hellen Design um.
    static final Color BG = new Color(0x1F1B18);
    static final Color PANEL = new Color(0x2A2420);
    static final Color SURFACE = new Color(0x342D27);
    static final Color EDGE = new Color(0x4F4439);
    static final Color TEXT = new Color(0xEFE6D8);
    static final Color MUTED = new Color(0xC2B4A1);
    static final Color MINT = new Color(0xC8943E);
    static final Color GOLD = new Color(0xDD8450);
    static final Color RED = new Color(0xE27A6A);
    static final Color GREEN = new Color(0x7C9D57);

    private Ui() {}

    static JLabel label(String text, int size, boolean bold, Color color) {
        var label = new JLabel(text);
        label.setFont(Fonts.safe(Fonts.sans(bold ? Font.BOLD : Font.PLAIN, size), text));
        label.setForeground(color);
        return label;
    }

    static JButton button(String text) {
        return codeatlas.ui.Look.button(text, false);
    }

    static JButton primary(String text) {
        return codeatlas.ui.Look.button(text, true);
    }

    static JTextArea area(int rows, boolean editable) {
        var area = new JTextArea(rows, 20);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(editable);
        area.setBackground(SURFACE);
        area.setForeground(TEXT);
        area.setCaretColor(TEXT);
        // Logische Schrift: Ergebnistexte enthalten Symbole (✔ ✘), die nicht jede Schrift hat.
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        area.setSelectionColor(new Color(0x4A3A27));
        area.setSelectedTextColor(TEXT);
        return area;
    }

    static JTextArea code(int rows) {
        JTextArea area = area(rows, true);
        area.setFont(Fonts.mono(Font.PLAIN, 13));
        area.setLineWrap(false);
        return area;
    }

    static JTextField field(int columns) {
        var field = new JTextField(columns);
        field.setBackground(SURFACE);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(new codeatlas.ui.RoundBorder(6, false),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        return field;
    }

    static JScrollPane scroll(JComponent component) {
        var pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createLineBorder(EDGE));
        pane.getVerticalScrollBar().setUnitIncrement(16);
        return pane;
    }

    static JPanel column() {
        var panel = new JPanel();
        panel.setLayout(new javax.swing.BoxLayout(panel, javax.swing.BoxLayout.Y_AXIS));
        panel.setBackground(PANEL);
        return panel;
    }

    static Border padding(int top, int horizontal, int bottom) {
        return BorderFactory.createEmptyBorder(top, horizontal, bottom, horizontal);
    }

    /** Dateiauswahl; gibt null zurück, wenn abgebrochen wurde. {@code folders} erlaubt zusätzlich Ordner. */
    static java.nio.file.Path choose(java.awt.Component parent, boolean save, String description, String suggested,
                                     boolean folders, String... extensions) {
        var chooser = new javax.swing.JFileChooser();
        if (extensions.length > 0) {
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(description, extensions));
        }
        if (folders) chooser.setFileSelectionMode(javax.swing.JFileChooser.FILES_AND_DIRECTORIES);
        if (save && suggested != null) chooser.setSelectedFile(new java.io.File(suggested));
        int answer = save ? chooser.showSaveDialog(parent) : chooser.showOpenDialog(parent);
        if (answer != javax.swing.JFileChooser.APPROVE_OPTION) return null;
        java.nio.file.Path path = chooser.getSelectedFile().toPath();
        if (save && extensions.length > 0 && !path.getFileName().toString().contains(".")) {
            path = path.resolveSibling(path.getFileName() + "." + extensions[0]);
        }
        if (save && java.nio.file.Files.exists(path) && javax.swing.JOptionPane.showConfirmDialog(parent,
                "Vorhandene Datei ersetzen?", "Datei speichern", javax.swing.JOptionPane.YES_NO_OPTION)
                != javax.swing.JOptionPane.YES_OPTION) return null;
        return path;
    }

    /** Ohne Bildschirm (Abnahmetests) werden Meldungen nur auf die Konsole geschrieben. */
    static void error(java.awt.Component parent, String title, String message) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            System.err.println("[" + title + "] " + message);
            return;
        }
        javax.swing.JOptionPane.showMessageDialog(parent, message, title, javax.swing.JOptionPane.ERROR_MESSAGE);
    }

    static void info(java.awt.Component parent, String title, String message) {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        javax.swing.JOptionPane.showMessageDialog(parent, message, title, javax.swing.JOptionPane.INFORMATION_MESSAGE);
    }

    /** Lesbare Darstellung der Testergebnisse für Schüler und Lehrkräfte. */
    static String describe(TestRunner.Outcome outcome) {
        if (!outcome.compiled()) {
            return "Der Code lässt sich noch nicht übersetzen. Behebe zuerst diese Fehler:\n\n" + outcome.compileError();
        }
        var text = new StringBuilder();
        int number = 1;
        for (TestResult result : outcome.results()) {
            text.append(result.passed() ? "✔ " : result.status() == TestResult.Status.UNGEPRUEFT ? "• " : "✘ ").append("Test ").append(number++).append(": ")
                    .append(result.name()).append(" – ").append(result.status()).append('\n');
            if (!result.passed()) {
                for (String line : result.message().split("\n")) text.append("    ").append(line).append('\n');
            }
        }
        if (outcome.results().isEmpty()) text.append("Diese Aufgabe hat keine automatischen Tests.\n");
        if (!outcome.sandboxActive()) {
            text.append("\nHinweis: Der Schutz vor Datei- und Netzwerkzugriffen ist in diesem JDK nicht verfügbar.\n");
        }
        return text.toString();
    }

    static void style(JComponent component) {
        component.setBackground(SURFACE);
        component.setForeground(TEXT);
    }

    /** Mehrzeiliger, umbrechender Hinweistext ohne Rahmen (passt sich der Breite an). */
    static JTextArea note(String text) {
        // Hinweistexte nehmen nicht am Scrollen teil: Sonst schiebt jedes setText (Schreibmarke ans Ende) die
        // umgebende Seite nach unten, und der Anfang der Ansicht verschwindet.
        var area = new JTextArea(text) {
            @Override
            public void scrollRectToVisible(java.awt.Rectangle rect) {}
        };
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setForeground(MUTED);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        area.setBorder(BorderFactory.createEmptyBorder());
        return area;
    }

    static javax.swing.JPasswordField password(int columns) {
        var field = new javax.swing.JPasswordField(columns);
        field.setBackground(SURFACE);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(new codeatlas.ui.RoundBorder(6, false),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        return field;
    }

    static javax.swing.JCheckBox check(String text) {
        var box = new javax.swing.JCheckBox(text);
        box.setOpaque(false);
        box.setForeground(MUTED);
        return box;
    }

    static javax.swing.JRadioButton radio(String text) {
        var button = new javax.swing.JRadioButton(text);
        button.setOpaque(false);
        button.setForeground(TEXT);
        return button;
    }

    /** Dialog im aktuellen Design und passend zur Bildschirmgröße (nie größer als der Bildschirm). */
    static javax.swing.JDialog dialog(java.awt.Component parent, String title, int width, int height) {
        java.awt.Window owner = parent == null ? null : javax.swing.SwingUtilities.getWindowAncestor(parent);
        var dialog = new javax.swing.JDialog(owner, title, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        dialog.getContentPane().setBackground(PANEL);
        java.awt.Dimension screen = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        dialog.setSize(Math.min(codeatlas.ui.Look.scaled(width), screen.width - 40),
                Math.min(codeatlas.ui.Look.scaled(height), screen.height - 80));
        dialog.setLocationRelativeTo(owner);
        dialog.setDefaultCloseOperation(javax.swing.JDialog.DISPOSE_ON_CLOSE);
        // Esc schließt
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        return dialog;
    }

    /**
     * Senkrechte Seite für Texte und Eingabefelder: Breite folgt dem Fenster (in einem Scrollbereich ohne waagerechte
     * Leiste), umbrechende Texte bekommen die richtige Höhe. Knöpfe und Beschriftungen behalten ihre natürliche Breite.
     */
    static final class Page extends JPanel implements javax.swing.Scrollable {
        private int measured = -1;

        Page() {
            super(null);
            setBackground(PANEL);
            setLayout(new PageLayout());
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent event) {
                    if (getWidth() != measured) {
                        measured = getWidth();
                        revalidate();
                    }
                }
            });
        }

        int availableWidth() {
            int width = getParent() instanceof javax.swing.JViewport viewport ? viewport.getWidth() : getWidth();
            if (width <= 0) width = codeatlas.ui.Look.scaled(340);
            return width;
        }

        @Override
        public java.awt.Dimension getPreferredSize() {
            return ((PageLayout) getLayout()).preferred(this, availableWidth());
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return Math.max(32, visible.height - 32);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static final class PageLayout implements java.awt.LayoutManager {
        private static boolean natural(java.awt.Component component) {
            return component instanceof javax.swing.AbstractButton || component instanceof JLabel
                    || component instanceof javax.swing.Box.Filler;
        }

        private static int height(java.awt.Component component, int width) {
            if (component instanceof javax.swing.text.JTextComponent && !(component instanceof JTextField)) {
                component.setSize(width, Short.MAX_VALUE);
            }
            return component.getPreferredSize().height;
        }

        java.awt.Dimension preferred(java.awt.Container parent, int outer) {
            java.awt.Insets in = parent.getInsets();
            int width = Math.max(1, outer - in.left - in.right);
            int total = in.top + in.bottom;
            for (java.awt.Component child : parent.getComponents()) {
                if (child.isVisible()) total += height(child, width);
            }
            return new java.awt.Dimension(outer, total);
        }

        @Override
        public void addLayoutComponent(String name, java.awt.Component component) {}

        @Override
        public void removeLayoutComponent(java.awt.Component component) {}

        @Override
        public java.awt.Dimension preferredLayoutSize(java.awt.Container parent) {
            return preferred(parent, parent.getWidth() > 0 ? parent.getWidth() : codeatlas.ui.Look.scaled(340));
        }

        @Override
        public java.awt.Dimension minimumLayoutSize(java.awt.Container parent) {
            return new java.awt.Dimension(0, 0);
        }

        @Override
        public void layoutContainer(java.awt.Container parent) {
            java.awt.Insets in = parent.getInsets();
            int width = Math.max(1, parent.getWidth() - in.left - in.right);
            int y = in.top;
            for (java.awt.Component child : parent.getComponents()) {
                if (!child.isVisible()) continue;
                int h = height(child, width);
                int w = natural(child) ? Math.min(width, child.getPreferredSize().width) : width;
                child.setBounds(in.left, y, w, h);
                y += h;
            }
        }
    }

    static Page page() {
        return new Page();
    }

    /** Listenzeile mit Titel und kleiner Zeile darunter (Aufgabenlisten). */
    static <T> javax.swing.ListCellRenderer<T> twoLines(java.util.function.Function<T, String> title,
                                                         java.util.function.Function<T, String> meta) {
        javax.swing.ListCellRenderer<Object> renderer = new javax.swing.DefaultListCellRenderer() {
            @Override
            @SuppressWarnings("unchecked")
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                                   boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, "", index, selected, focus);
                T item = (T) value;
                setText("<html><b>" + Async.escape(title.apply(item)) + "</b><br><span style='font-size:90%'>"
                        + Async.escape(meta.apply(item)) + "</span></html>");
                setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
                return this;
            }
        };
        @SuppressWarnings("unchecked") javax.swing.ListCellRenderer<T> typed = (javax.swing.ListCellRenderer<T>) (javax.swing.ListCellRenderer<?>) renderer;
        return typed;
    }
}
