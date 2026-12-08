package codeatlas.ui;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Position;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.undo.UndoManager;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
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

        @Override
        public String getToolTipText(MouseEvent event) {
            int offset = viewToModel2D(event.getPoint());
            int row = getDocument().getDefaultRootElement().getElementIndex(offset) + 1;
            return errorMessages.get(row);
        }
    };
    private final UndoManager undo = new UndoManager();
    private javax.swing.undo.CompoundEdit group;
    private final Gutter gutter = new Gutter();
    private final JScrollPane scroll = Theme.scroll(editor);
    private final Timer syntax = new Timer(120, event -> colorize());
    private final List<Position> breakpointMarks = new ArrayList<>();
    private final Map<Integer, String> errorMessages = new TreeMap<>();
    private final List<Object> errorTags = new ArrayList<>();
    private final List<Object> bracketTags = new ArrayList<>();
    private Runnable breakpointListener = () -> {};
    private Object highlight;
    private int line;
    private int size = 14;

    CodeEditor(Runnable changed) {
        editor.setBackground(Theme.PANEL);
        editor.setForeground(Theme.TEXT);
        editor.setCaretColor(Theme.MINT);
        editor.setSelectionColor(Theme.GREEN_SURFACE);
        editor.setFont(Theme.MONO.deriveFont((float) (size * Theme.scale())));
        editor.setBorder(Theme.padding(12, 9, 12));
        editor.getAccessibleContext().setAccessibleName("Java-Quellcode");
        javax.swing.ToolTipManager.sharedInstance().registerComponent(editor);
        scroll.setRowHeaderView(gutter);
        syntax.setRepeats(false);

        editor.getDocument().addUndoableEditListener(event -> {
            if (!(event.getEdit() instanceof DocumentEvent edit)
                    || edit.getType() != DocumentEvent.EventType.CHANGE) {
                if (group != null) group.addEdit(event.getEdit());
                else undo.addEdit(event.getEdit());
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
                if (!errorMessages.isEmpty()) {
                    // Zeilennummern der Fehler stimmen nach einer Änderung nicht mehr.
                    SwingUtilities.invokeLater(() -> errors(Map.of()));
                }
                changed.run();
            }
        });
        editor.addCaretListener(event -> markBrackets());
        int shortcut = java.awt.GraphicsEnvironment.isHeadless()
                ? InputEvent.CTRL_DOWN_MASK : java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind("undo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut), () -> {
            if (editor.isEditable() && undo.canUndo()) undo.undo();
        });
        bind("redo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut | InputEvent.SHIFT_DOWN_MASK), () -> {
            if (editor.isEditable() && undo.canRedo()) undo.redo();
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, shortcut), "redo");
        bind("enter", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), this::enter);
        bind("tab", KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), () -> tab(false));
        bind("backtab", KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK), () -> tab(true));
        bind("comment", KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, shortcut), this::toggleComment);
        bind("breakpoint", KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0), () -> toggleBreakpoint(caretLine()));
        editor.addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent event) {
                if (editor.isEditable() && typed(event.getKeyChar())) event.consume();
            }
        });
    }

    private void bind(String name, KeyStroke key, Runnable action) {
        editor.getInputMap().put(key, name);
        editor.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    JScrollPane component() { return scroll; }
    JTextPane textPane() { return editor; }
    String source() { return editor.getText(); }
    void editable(boolean editable) { editor.setEditable(editable); }
    void onBreakpointsChanged(Runnable listener) { breakpointListener = listener; }

    void source(String text) {
        editor.setText(text.replace("\r\n", "\n").replace('\r', '\n'));
        editor.setCaretPosition(0);
        undo.discardAllEdits();
        breakpointMarks.clear();
        errorMessages.clear();
        colorize();
    }

    int fontSize() { return size; }

    void fontSize(int points) {
        size = Math.max(8, Math.min(48, points));
        editor.setFont(Theme.MONO.deriveFont((float) (size * Theme.scale())));
        colorize();
        gutter.revalidate();
        gutter.repaint();
    }

    /** Nach einem Wechsel von Hell/Dunkel: alles neu färben, was nicht über die Komponenten läuft. */
    void refreshTheme() {
        colorize();
        highlight(line);
        errors(new TreeMap<>(errorMessages));
        markBrackets();
        gutter.repaint();
    }

    // ----- Zeilenmarkierung des aktuellen Schritts -----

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

    /** Springt in eine Zeile (z. B. von der Fehlerliste) und setzt dort den Cursor. */
    void goToLine(int row) {
        var root = editor.getDocument().getDefaultRootElement();
        if (row < 1 || row > root.getElementCount()) return;
        int start = root.getElement(row - 1).getStartOffset();
        editor.setCaretPosition(start);
        try {
            var bounds = editor.modelToView2D(start);
            if (bounds != null) {
                Rectangle position = bounds.getBounds();
                position.grow(0, 45);
                editor.scrollRectToVisible(position);
            }
        } catch (BadLocationException ignored) {
            // The line vanished while jumping.
        }
    }

    // ----- Fehlerzeilen -----

    /** Markiert Zeilen mit Fehlern (Zeilennummer zu Meldung); eine leere Map löscht alle Markierungen. */
    void errors(Map<Integer, String> byLine) {
        for (Object tag : errorTags) editor.getHighlighter().removeHighlight(tag);
        errorTags.clear();
        errorMessages.clear();
        errorMessages.putAll(byLine);
        var root = editor.getDocument().getDefaultRootElement();
        for (int row : errorMessages.keySet()) {
            if (row < 1 || row > root.getElementCount()) continue;
            var element = root.getElement(row - 1);
            try {
                errorTags.add(editor.getHighlighter().addHighlight(element.getStartOffset(),
                        Math.min(element.getEndOffset(), editor.getDocument().getLength()),
                        new DefaultHighlighter.DefaultHighlightPainter(Theme.RED_SURFACE)));
            } catch (BadLocationException ignored) {
                // Line removed meanwhile.
            }
        }
        gutter.repaint();
    }

    Set<Integer> errorLines() { return new TreeSet<>(errorMessages.keySet()); }

    // ----- Haltepunkte -----

    int caretLine() {
        return editor.getDocument().getDefaultRootElement().getElementIndex(editor.getCaretPosition()) + 1;
    }

    Set<Integer> breakpoints() {
        var root = editor.getDocument().getDefaultRootElement();
        var rows = new TreeSet<Integer>();
        for (Position mark : breakpointMarks) rows.add(root.getElementIndex(mark.getOffset()) + 1);
        return rows;
    }

    void toggleBreakpoint(int row) {
        var root = editor.getDocument().getDefaultRootElement();
        if (row < 1 || row > root.getElementCount()) return;
        if (breakpoints().contains(row)) {
            breakpointMarks.removeIf(mark -> root.getElementIndex(mark.getOffset()) + 1 == row);
        } else {
            try {
                breakpointMarks.add(editor.getDocument().createPosition(root.getElement(row - 1).getStartOffset()));
            } catch (BadLocationException ignored) {
                return;
            }
        }
        gutter.repaint();
        breakpointListener.run();
    }

    // ----- Bearbeitung -----

    private void enter() {
        if (!editor.isEditable()) return;
        grouped(() -> {
            String text = source();
            int start = editor.getSelectionStart();
            if (editor.getSelectionEnd() != start) {
                editor.replaceSelection("");
                text = source();
            }
            var insertion = EditorText.enter(text, start);
            editor.replaceSelection(insertion.text());
            editor.setCaretPosition(start + insertion.caret());
        });
    }

    private void tab(boolean outdent) {
        if (!editor.isEditable()) return;
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        String text = source();
        boolean multiline = start != end && text.substring(start, end).contains("\n");
        if (!outdent && !multiline) {
            int column = start - (text.lastIndexOf('\n', start - 1) + 1);
            editor.replaceSelection(" ".repeat(EditorText.INDENT.length() - column % EditorText.INDENT.length()));
            return;
        }
        apply(EditorText.shiftIndent(text, start, end, outdent));
    }

    private void toggleComment() {
        if (!editor.isEditable()) return;
        apply(EditorText.toggleComment(source(), editor.getSelectionStart(), editor.getSelectionEnd()));
    }

    /** Fasst alle Änderungen der Aktion zu einem einzigen Undo-Schritt zusammen. */
    private void grouped(Runnable action) {
        group = new javax.swing.undo.CompoundEdit();
        try {
            action.run();
        } finally {
            group.end();
            if (group.isSignificant()) undo.addEdit(group);
            group = null;
        }
    }

    /** Wendet ein Textergebnis an, indem nur der geänderte Mittelteil ersetzt wird (ein Undo-Schritt). */
    private void apply(EditorText.Edit edit) {
        grouped(() -> applyEdit(edit));
    }

    private void applyEdit(EditorText.Edit edit) {
        String old = source();
        if (old.equals(edit.text())) return;
        int prefix = 0;
        int limit = Math.min(old.length(), edit.text().length());
        while (prefix < limit && old.charAt(prefix) == edit.text().charAt(prefix)) prefix++;
        int suffix = 0;
        while (suffix < limit - prefix
                && old.charAt(old.length() - 1 - suffix) == edit.text().charAt(edit.text().length() - 1 - suffix)) {
            suffix++;
        }
        try {
            var doc = editor.getDocument();
            doc.remove(prefix, old.length() - prefix - suffix);
            doc.insertString(prefix, edit.text().substring(prefix, edit.text().length() - suffix), null);
        } catch (BadLocationException exception) {
            throw new IllegalStateException(exception);
        }
        editor.select(edit.selStart(), edit.selEnd());
    }

    /** Automatisches Schließen und Überschreiben von Klammern und Anführungszeichen. */
    private boolean typed(char c) {
        String text = source();
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        char next = end < text.length() ? text.charAt(end) : '\0';
        if (start == end && (c == ')' || c == ']' || c == '}' || c == '"') && next == c) {
            editor.setCaretPosition(end + 1);
            return true;
        }
        String closer = switch (c) {
            case '(' -> ")";
            case '[' -> "]";
            case '{' -> "}";
            case '"' -> "\"";
            default -> null;
        };
        if (closer == null || start != end) return false;
        char before = start > 0 ? text.charAt(start - 1) : '\0';
        boolean quote = c == '"';
        if (quote && (Character.isLetterOrDigit(before) || Character.isLetterOrDigit(next) || before == '"')) return false;
        if (!quote && Character.isLetterOrDigit(next)) return false;
        editor.replaceSelection(c + closer);
        editor.setCaretPosition(start + 1);
        return true;
    }

    // ----- Klammerpaare -----

    private void markBrackets() {
        for (Object tag : bracketTags) editor.getHighlighter().removeHighlight(tag);
        bracketTags.clear();
        String text = source();
        int at = EditorText.bracketNear(text, editor.getCaretPosition());
        if (at < 0) return;
        int other = EditorText.matchBracket(text, at);
        try {
            if (other < 0) {
                bracketTags.add(editor.getHighlighter().addHighlight(at, at + 1,
                        new DefaultHighlighter.DefaultHighlightPainter(Theme.RED_SURFACE)));
            } else {
                var painter = new DefaultHighlighter.DefaultHighlightPainter(Theme.GREEN_SURFACE);
                bracketTags.add(editor.getHighlighter().addHighlight(at, at + 1, painter));
                bracketTags.add(editor.getHighlighter().addHighlight(other, other + 1, painter));
            }
        } catch (BadLocationException ignored) {
            // The text changed under the caret.
        }
    }

    // ----- Einfärben -----

    private void colorize() {
        var doc = editor.getStyledDocument();
        String text = source();
        doc.setCharacterAttributes(0, text.length(), foreground(Theme.TEXT), true);
        var matcher = TOKENS.matcher(text);
        while (matcher.find()) {
            Color color = matcher.group("comment") != null ? Theme.DIM
                    : matcher.group("string") != null ? Theme.GREEN
                    : matcher.group("keyword") != null ? Theme.COPPER
                    : matcher.group("type") != null ? Theme.BRASS : Theme.AMBER;
            doc.setCharacterAttributes(matcher.start(), matcher.end() - matcher.start(), foreground(color), false);
        }
    }

    private SimpleAttributeSet foreground(Color color) {
        var attributes = new SimpleAttributeSet();
        StyleConstants.setForeground(attributes, color);
        return attributes;
    }

    private final class Gutter extends JComponent {
        private static final int MARK = 16;

        Gutter() {
            setToolTipText("");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    int offset = editor.viewToModel2D(new Point(0, event.getY()));
                    toggleBreakpoint(editor.getDocument().getDefaultRootElement().getElementIndex(offset) + 1);
                }
            });
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int offset = editor.viewToModel2D(new Point(0, event.getY()));
            int row = editor.getDocument().getDefaultRootElement().getElementIndex(offset) + 1;
            if (errorMessages.containsKey(row)) return errorMessages.get(row);
            return "Klick: Haltepunkt setzen oder entfernen (F9)";
        }

        @Override
        public Dimension getPreferredSize() {
            int digits = Math.max(2, Integer.toString(editor.getDocument().getDefaultRootElement().getElementCount()).length());
            var metrics = getFontMetrics(editor.getFont().deriveFont(Math.max(10f, editor.getFont().getSize2D() - 2f)));
            return new Dimension(MARK + 10 + digits * metrics.charWidth('0'), editor.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.BG);
            g.fillRect(0, 0, getWidth(), getHeight());
            Font font = editor.getFont().deriveFont(Math.max(10f, editor.getFont().getSize2D() - 2f));
            g.setFont(font);
            var root = editor.getDocument().getDefaultRootElement();
            var clip = g.getClipBounds();
            Set<Integer> stops = breakpoints();
            for (int i = 0; i < root.getElementCount(); i++) {
                try {
                    var position = editor.modelToView2D(root.getElement(i).getStartOffset());
                    if (position == null || position.getMaxY() < clip.getMinY()) continue;
                    if (position.getY() > clip.getMaxY()) break;
                    var metrics = g.getFontMetrics();
                    int baseline = (int) position.getY() + metrics.getAscent() + 1;
                    int row = i + 1;
                    String number = Integer.toString(row);
                    g.setColor(errorMessages.containsKey(row) ? Theme.RED : row == line ? Theme.GOLD : Theme.DIM);
                    g.drawString(number, getWidth() - 6 - metrics.stringWidth(number), baseline);
                    int diameter = Math.max(8, metrics.getHeight() - 5);
                    int top = baseline - metrics.getAscent() + (metrics.getHeight() - diameter) / 2;
                    if (stops.contains(row)) {
                        g.setColor(Theme.RED);
                        g.fillOval(3, top, diameter, diameter);
                    } else if (errorMessages.containsKey(row)) {
                        g.setColor(Theme.RED);
                        g.drawOval(3, top, diameter, diameter);
                    }
                } catch (BadLocationException ignored) {
                    break;
                }
            }
        }
    }
}
