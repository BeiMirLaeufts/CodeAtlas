package codeatlas.ui;

import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.undo.UndoManager;
import javax.swing.KeyStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.regex.Pattern;

final class CodeEditor {
    private static final Pattern TOKENS = Pattern.compile(
            "(?<comment>//[^\\n]*|/\\*[\\s\\S]*?\\*/)|"
            + "(?<string>\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|"
            + "(?<keyword>\\b(?:abstract|assert|boolean|break|byte|case|catch|char|class|continue|"
            + "default|do|double|else|enum|extends|final|finally|float|for|if|implements|import|"
            + "instanceof|int|interface|long|new|package|private|protected|public|record|return|"
            + "short|static|super|switch|this|throw|throws|try|var|void|while|true|false|null)\\b)|"
            + "(?<type>\\b[A-Z][A-Za-z0-9_]*\\b)|(?<number>\\b[0-9]+\\b)");

    private final JTextPane editor = new JTextPane() {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getUI().getPreferredSize(this).width <= getParent().getWidth();
        }

        @Override
        public void setSize(Dimension size) {
            super.setSize(new Dimension(Math.max(size.width, getUI().getPreferredSize(this).width), size.height));
        }
    };
    private final UndoManager undo = new UndoManager();
    private final Gutter gutter = new Gutter();
    private final JScrollPane scroll = Theme.scroll(editor);
    private final Timer syntax = new Timer(120, event -> colorize());
    private Object highlight;
    private int line;

    CodeEditor(Runnable changed) {
        editor.setBackground(Theme.PANEL);
        editor.setForeground(Theme.TEXT);
        editor.setCaretColor(Theme.MINT);
        editor.setSelectionColor(Theme.GREEN_SURFACE);
        editor.setFont(Theme.MONO);
        editor.setBorder(Theme.padding(12, 9, 12));
        editor.getAccessibleContext().setAccessibleName("Java-Quellcode");
        scroll.setRowHeaderView(gutter);
        syntax.setRepeats(false);

        editor.getDocument().addUndoableEditListener(event -> {
            if (!(event.getEdit() instanceof DocumentEvent edit)
                    || edit.getType() != DocumentEvent.EventType.CHANGE) {
                undo.addEdit(event.getEdit());
            }
        });
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) { updated(); }
            @Override
            public void removeUpdate(DocumentEvent event) { updated(); }
            @Override
            public void changedUpdate(DocumentEvent event) {}

            private void updated() {
                syntax.restart();
                gutter.revalidate();
                gutter.repaint();
                changed.run();
            }
        });
        int shortcut = java.awt.GraphicsEnvironment.isHeadless()
                ? InputEvent.CTRL_DOWN_MASK : java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut), "undo");
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut | InputEvent.SHIFT_DOWN_MASK), "redo");
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, shortcut), "redo");
        editor.getActionMap().put("undo", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (editor.isEditable() && undo.canUndo()) undo.undo();
            }
        });
        editor.getActionMap().put("redo", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (editor.isEditable() && undo.canRedo()) undo.redo();
            }
        });
    }

    JScrollPane component() { return scroll; }
    String source() { return editor.getText(); }
    void editable(boolean editable) { editor.setEditable(editable); }

    void source(String text) {
        editor.setText(text.replace("\r\n", "\n").replace('\r', '\n'));
        editor.setCaretPosition(0);
        undo.discardAllEdits();
        colorize();
    }

    void highlight(int nextLine) {
        if (highlight != null) {
            editor.getHighlighter().removeHighlight(highlight);
            highlight = null;
        }
        line = nextLine;
        var root = editor.getDocument().getDefaultRootElement();
        if (nextLine > 0 && nextLine <= root.getElementCount()) {
            var row = root.getElement(nextLine - 1);
            int start = row.getStartOffset();
            int end = Math.min(row.getEndOffset(), editor.getDocument().getLength());
            try {
                highlight = editor.getHighlighter().addHighlight(start, end,
                        new DefaultHighlighter.DefaultHighlightPainter(Theme.GOLD_SURFACE));
                SwingUtilities.invokeLater(() -> {
                    try {
                        var bounds = editor.modelToView2D(start);
                        if (bounds != null) {
                            Rectangle position = bounds.getBounds();
                            position.grow(0, 45);
                            editor.scrollRectToVisible(position);
                        }
                    } catch (BadLocationException ignored) {
                        // An edit may have removed the queued line.
                    }
                });
            } catch (BadLocationException ignored) {
                // Older runs are cleared when the source changes.
            }
        }
        gutter.repaint();
    }

    private void colorize() {
        var doc = editor.getStyledDocument();
        String text = source();
        doc.setCharacterAttributes(0, text.length(), foreground(Theme.TEXT), true);
        var matcher = TOKENS.matcher(text);
        while (matcher.find()) {
            Color color = matcher.group("comment") != null ? Theme.DIM
                    : matcher.group("string") != null ? Theme.GOLD
                    : matcher.group("keyword") != null ? Theme.BLUE
                    : matcher.group("type") != null ? Theme.MINT : Theme.GOLD;
            doc.setCharacterAttributes(matcher.start(), matcher.end() - matcher.start(), foreground(color), false);
        }
    }

    private SimpleAttributeSet foreground(Color color) {
        var attributes = new SimpleAttributeSet();
        StyleConstants.setForeground(attributes, color);
        return attributes;
    }

    private final class Gutter extends JComponent {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(46, editor.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.BG);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(Theme.MONO.deriveFont(12f));
            var root = editor.getDocument().getDefaultRootElement();
            var clip = g.getClipBounds();
            for (int i = 0; i < root.getElementCount(); i++) {
                try {
                    var position = editor.modelToView2D(root.getElement(i).getStartOffset());
                    if (position == null || position.getMaxY() < clip.getMinY()) continue;
                    if (position.getY() > clip.getMaxY()) break;
                    String number = Integer.toString(i + 1);
                    g.setColor(i + 1 == line ? Theme.GOLD : Theme.DIM);
                    g.drawString(number, 36 - g.getFontMetrics().stringWidth(number),
                            (int) position.getY() + g.getFontMetrics().getAscent() + 1);
                } catch (BadLocationException ignored) {
                    break;
                }
            }
        }
    }
}
