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
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Gemeinsames Aussehen der Schulmodus-Oberfläche (passend zum dunklen CodeAtlas-Thema). */
final class Ui {
    static final Color BG = new Color(0x121923);
    static final Color PANEL = new Color(0x1A2532);
    static final Color SURFACE = new Color(0x223141);
    static final Color EDGE = new Color(0x3B4B5B);
    static final Color TEXT = new Color(0xF2F4F1);
    static final Color MUTED = new Color(0xAEBDCB);
    static final Color MINT = new Color(0x98E7C8);
    static final Color GOLD = new Color(0xFFD27D);
    static final Color RED = new Color(0xFF9C9C);

    private Ui() {}

    static JLabel label(String text, int size, boolean bold, Color color) {
        var label = new JLabel(text);
        label.setFont(new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, size));
        label.setForeground(color);
        return label;
    }

    static JButton button(String text) {
        return new FlatButton(text, false);
    }

    static JButton primary(String text) {
        return new FlatButton(text, true);
    }

    static JTextArea area(int rows, boolean editable) {
        var area = new JTextArea(rows, 20);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(editable);
        area.setBackground(SURFACE);
        area.setForeground(TEXT);
        area.setCaretColor(TEXT);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return area;
    }

    static JTextArea code(int rows) {
        JTextArea area = area(rows, true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setLineWrap(false);
        return area;
    }

    static JTextField field(int columns) {
        var field = new JTextField(columns);
        field.setBackground(SURFACE);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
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

    private static final class FlatButton extends JButton {
        private final boolean primary;

        FlatButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(padding(6, 11, 6));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setForeground(primary ? BG : TEXT);
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setForeground(!enabled ? EDGE : primary ? BG : TEXT);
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
