package codeatlas.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import java.awt.FlowLayout;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.function.Supplier;

/** Suchen-und-Ersetzen-Leiste am unteren Rand des Editors (Strg/Cmd+F, Esc zum Schließen). */
final class FindBar extends JPanel {
    private final Supplier<CodeEditor> current;
    private final JTextField query = new JTextField(14);
    private final JTextField replacement = new JTextField(12);
    private final JCheckBox matchCase = new JCheckBox("Aa");
    private final JLabel status = Theme.label(" ", 12, false, Theme.MUTED);

    FindBar(Supplier<CodeEditor> current) {
        super(new FlowLayout(FlowLayout.LEFT, 6, 4));
        this.current = current;
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.EDGE));
        matchCase.setOpaque(false);
        matchCase.setToolTipText("Groß-/Kleinschreibung beachten");
        query.getAccessibleContext().setAccessibleName("Suchen nach");
        replacement.getAccessibleContext().setAccessibleName("Ersetzen durch");
        JButton next = Theme.button("Nächster", false);
        JButton previous = Theme.button("Vorheriger", false);
        JButton replaceOne = Theme.button("Ersetzen", false);
        JButton replaceAll = Theme.button("Alle ersetzen", false);
        JButton close = Theme.button("✕", false);
        next.addActionListener(event -> find(true));
        previous.addActionListener(event -> find(false));
        replaceOne.addActionListener(event -> replaceCurrent());
        replaceAll.addActionListener(event -> replaceEverywhere());
        close.addActionListener(event -> close());
        close.setToolTipText("Schließen (Esc)");
        add(Theme.label("Suchen", 12, false, Theme.MUTED));
        add(query);
        add(matchCase);
        add(previous);
        add(next);
        add(Theme.label("Ersetzen", 12, false, Theme.MUTED));
        add(replacement);
        add(replaceOne);
        add(replaceAll);
        add(status);
        add(close);
        for (JTextField field : List.of(query, replacement)) {
            field.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "weiter");
            field.getActionMap().put("weiter", new javax.swing.AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent event) {
                    find(true);
                }
            });
            field.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "zu");
            field.getActionMap().put("zu", new javax.swing.AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent event) {
                    close();
                }
            });
        }
        setVisible(false);
    }

    void open() {
        CodeEditor editor = current.get();
        String selected = editor == null ? null : editor.textPane().getSelectedText();
        if (selected != null && !selected.isEmpty() && !selected.contains("\n")) query.setText(selected);
        setVisible(true);
        revalidate();
        query.requestFocusInWindow();
        query.selectAll();
        count();
    }

    void close() {
        setVisible(false);
        CodeEditor editor = current.get();
        if (editor != null) editor.textPane().requestFocusInWindow();
    }

    /** Für Tests und Tastenkürzel: Suchtext setzen. */
    void query(String text, String replace) {
        query.setText(text);
        replacement.setText(replace);
        count();
    }

    private void count() {
        CodeEditor editor = current.get();
        if (editor == null || query.getText().isEmpty()) {
            status.setText(" ");
            return;
        }
        int hits = EditorText.findAll(editor.source(), query.getText(), matchCase.isSelected()).size();
        status.setText(hits == 0 ? "Kein Treffer" : hits + (hits == 1 ? " Treffer" : " Treffer"));
    }

    boolean find(boolean forward) {
        CodeEditor editor = current.get();
        if (editor == null) return false;
        var hits = EditorText.findAll(editor.source(), query.getText(), matchCase.isSelected());
        count();
        if (hits.isEmpty()) return false;
        var pane = editor.textPane();
        int target = -1;
        if (forward) {
            for (int at : hits) {
                if (at >= pane.getSelectionEnd()) {
                    target = at;
                    break;
                }
            }
            if (target < 0) target = hits.getFirst();
        } else {
            for (int at : hits) {
                if (at < pane.getSelectionStart()) target = at;
            }
            if (target < 0) target = hits.getLast();
        }
        pane.requestFocusInWindow();
        pane.select(target, target + query.getText().length());
        return true;
    }

    private void replaceCurrent() {
        CodeEditor editor = current.get();
        if (editor == null || !editor.textPane().isEditable()) return;
        var pane = editor.textPane();
        String selected = pane.getSelectedText();
        boolean fits = selected != null && (matchCase.isSelected() ? selected.equals(query.getText())
                : selected.equalsIgnoreCase(query.getText()));
        if (fits) pane.replaceSelection(replacement.getText());
        find(true);
    }

    private void replaceEverywhere() {
        CodeEditor editor = current.get();
        if (editor == null || !editor.textPane().isEditable() || query.getText().isEmpty()) return;
        var result = EditorText.replaceAll(editor.source(), query.getText(), replacement.getText(), matchCase.isSelected());
        if (result.count() == 0) {
            status.setText("Kein Treffer");
            return;
        }
        var pane = editor.textPane();
        pane.select(0, pane.getDocument().getLength());
        pane.replaceSelection(result.text());
        pane.setCaretPosition(0);
        status.setText(result.count() + " ersetzt");
    }
}
