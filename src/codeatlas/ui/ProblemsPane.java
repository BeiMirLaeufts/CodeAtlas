package codeatlas.ui;

import codeatlas.model.Problem;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Liste der Probleme eines Laufs mit verständlicher Erklärung; ein Klick springt zur Zeile. */
final class ProblemsPane extends JPanel implements Scrollable {
    private static final Pattern INDEX = Pattern.compile("Index (-?\\d+) out of bounds for length (\\d+)");
    private static final Pattern INPUT = Pattern.compile("For input string: \"(.*)\"");
    private static final Pattern NULL_METHOD = Pattern.compile("Cannot invoke \"([^\"]+)\"");
    private static final Pattern NULL_FIELD = Pattern.compile("Cannot (?:read|assign) field \"([^\"]+)\"");
    private static final Pattern NULL_VARIABLE = Pattern.compile("because \"([^\"]+)\" is null");

    private final BiConsumer<String, Integer> jump;
    private List<Problem> shown = List.of();

    ProblemsPane(BiConsumer<String, Integer> jump) {
        super(new BorderLayout());
        this.jump = jump;
        setBackground(Theme.PANEL);
        show(List.of());
    }

    List<Problem> problems() { return shown; }

    void show(List<Problem> problems) {
        shown = List.copyOf(problems);
        removeAll();
        var list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBackground(Theme.PANEL);
        list.setBorder(Theme.padding(10, 12, 10));
        if (problems.isEmpty()) {
            var empty = text("Keine Probleme. Fehler erscheinen hier mit einer Erklärung.", 13, false, Theme.MUTED);
            empty.setAlignmentX(LEFT_ALIGNMENT);
            list.add(empty);
        }
        for (Problem problem : problems) list.add(card(problem));
        if (problems.stream().anyMatch(problem -> problem.kind() == Problem.Kind.COMPILE)) {
            var hint = text("Hinweis: Der Compiler zeigt oft nur den ersten Fehler. Nach dem Beheben können "
                    + "weitere Fehler erscheinen, dann einfach erneut ausführen.", 12, false, Theme.MUTED);
            hint.setAlignmentX(LEFT_ALIGNMENT);
            list.add(hint);
        }
        add(list, BorderLayout.NORTH);
        revalidate();
        repaint();
    }

    /** Deutsche Überschrift für gängige Java-Fehlermeldungen, sonst null (Meldung bleibt unverändert). */
    static String germanTitle(Problem problem) {
        if (problem.kind() != Problem.Kind.RUNTIME) return null;
        String title = problem.title();
        int colon = title.indexOf(": ");
        String type = colon < 0 ? title : title.substring(0, colon);
        String detail = colon < 0 ? "" : title.substring(colon + 2);
        Matcher index = INDEX.matcher(detail);
        return switch (type) {
            case "ArrayIndexOutOfBoundsException", "IndexOutOfBoundsException", "StringIndexOutOfBoundsException" ->
                    index.find() ? "Ungültiger Index " + index.group(1) + " (Länge " + index.group(2) + ")"
                            : "Ungültiger Index";
            case "ArithmeticException" -> detail.contains("by zero") ? "Division durch 0" : "Rechenfehler";
            case "NullPointerException" -> nullTitle(detail);
            case "NumberFormatException" -> {
                Matcher input = INPUT.matcher(detail);
                yield input.find() ? "Keine gültige Zahl: \"" + input.group(1) + "\"" : "Keine gültige Zahl";
            }
            case "ClassCastException" -> "Ungültige Typumwandlung";
            case "NegativeArraySizeException" -> "Negative Feldlänge";
            case "StackOverflowError" -> "Aufrufstapel übergelaufen (endlose Rekursion)";
            case "OutOfMemoryError" -> "Speicher voll";
            case "InputMismatchException" -> "Eingabe hat den falschen Typ";
            case "NoSuchElementException" -> "Kein weiteres Element vorhanden";
            case "ConcurrentModificationException" -> "Liste während der Schleife verändert";
            case "UnsupportedOperationException" -> "Operation nicht erlaubt";
            case "IllegalArgumentException" -> "Ungültiges Argument";
            case "IllegalStateException" -> "Ungültiger Zustand";
            default -> null;
        };
    }

    private static String nullTitle(String detail) {
        var text = new StringBuilder("Zugriff auf null");
        Matcher method = NULL_METHOD.matcher(detail);
        Matcher field = NULL_FIELD.matcher(detail);
        Matcher variable = NULL_VARIABLE.matcher(detail);
        if (method.find()) text.append(": ").append(method.group(1)).append(" aufgerufen");
        else if (field.find()) text.append(": Feld ").append(field.group(1));
        if (variable.find()) {
            text.append(", aber ").append(variable.group(1).replace("<local", "lokale Variable ").replace(">", ""))
                    .append(" ist null");
        }
        return text.toString();
    }

    /** Erklärung eines Fachbegriffs im Problem, sonst leer. */
    static String glossary(Problem problem) {
        String all = problem.title() + " " + problem.explanation();
        if (all.contains("StackOverflowError")) {
            return "StackOverflowError heißt: Der Aufrufstapel (Stack), auf dem Java sich merkt, welche Methoden "
                    + "gerade laufen, ist übergelaufen. Das passiert, wenn sich eine Methode ohne Abbruchfall immer "
                    + "wieder selbst aufruft.";
        }
        return "";
    }

    private JPanel card(Problem problem) {
        var card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Theme.SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(8, 10, 8)));
        card.setAlignmentX(LEFT_ALIGNMENT);
        String where = problem.location();
        var head = text(problem.kind().label() + (where.isEmpty() ? "" : " · " + where), 12, true,
                problem.kind() == Problem.Kind.COMPILE || problem.kind() == Problem.Kind.RUNTIME ? Theme.RED : Theme.GOLD);
        var parts = new ArrayList<JTextArea>();
        parts.add(head);
        String german = germanTitle(problem);
        if (german != null) {
            parts.add(text(german, 14, true, Theme.TEXT));
            parts.add(text("Originalmeldung: " + problem.title(), 11, false, Theme.MUTED));
        } else {
            parts.add(text(problem.title(), 13, false, Theme.TEXT));
        }
        if (!problem.explanation().isEmpty()) parts.add(text(problem.explanation(), 13, false, Theme.TEXT));
        String term = glossary(problem);
        if (!term.isEmpty()) parts.add(text("Fachbegriff: " + term, 12, false, Theme.MUTED));
        for (JTextArea part : parts) {
            part.setAlignmentX(LEFT_ALIGNMENT);
            card.add(part);
            card.add(Box.createVerticalStrut(5));
        }
        if (problem.line() > 0) {
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            var click = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    jump.accept(problem.file(), problem.line());
                }
            };
            card.addMouseListener(click);
            for (JTextArea part : parts) part.addMouseListener(click);
            card.setToolTipText("Klicken, um zur Zeile zu springen");
        }
        var wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setAlignmentX(LEFT_ALIGNMENT);
        wrapper.add(card);
        wrapper.add(Box.createVerticalStrut(8), BorderLayout.SOUTH);
        return wrapper;
    }

    /** Umbrechender, nicht editierbarer Text (statt eines einzeiligen JLabel, das einen Scrollbalken erzeugt). */
    static JTextArea text(String content, int size, boolean bold, Color color) {
        var area = new JTextArea(content);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setBorder(null);
        area.setForeground(color);
        area.setFont(Theme.label("", size, bold, color).getFont());
        return Theme.relayoutOnWidth(area);
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(40, visible.height - 30);
    }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
}
