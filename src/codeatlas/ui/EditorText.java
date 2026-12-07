package codeatlas.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Reine Textlogik des Editors (Einrückung, Kommentieren, Klammerpaare, Suchen).
 * Keine Swing-Abhängigkeit, damit alles ohne Bildschirm getestet werden kann.
 */
final class EditorText {
    static final String INDENT = "    ";

    private EditorText() {}

    /** Ergebnis einer Textänderung: neuer Text und neue Auswahl. */
    record Edit(String text, int selStart, int selEnd) {}

    /** Einzufügender Text nach Enter und Cursorposition darin. */
    record Insertion(String text, int caret) {}

    private static int lineStart(String text, int pos) {
        return text.lastIndexOf('\n', pos - 1) + 1;
    }

    private static String leadingWhitespace(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        return line.substring(0, i);
    }

    /** Automatische Einrückung für Enter an Position caret. */
    static Insertion enter(String text, int caret) {
        int start = lineStart(text, caret);
        String before = text.substring(start, caret);
        String indent = leadingWhitespace(before);
        String trimmed = before.stripTrailing();
        boolean opens = trimmed.endsWith("{");
        boolean closesNext = caret < text.length() && text.charAt(caret) == '}';
        if (opens && closesNext) {
            String inner = "\n" + indent + INDENT;
            return new Insertion(inner + "\n" + indent, inner.length());
        }
        String inserted = "\n" + indent + (opens ? INDENT : "");
        return new Insertion(inserted, inserted.length());
    }

    /** Zeilenbereich (Anfang der ersten bis Ende der letzten Zeile) der Auswahl. */
    private static int[] block(String text, int start, int end) {
        int from = lineStart(text, start);
        int lastPos = end > start && end > 0 && text.charAt(end - 1) == '\n' ? end - 1 : end;
        int to = text.indexOf('\n', lastPos);
        return new int[]{from, to < 0 ? text.length() : to};
    }

    /** Kommentiert die Zeilen der Auswahl mit // ein oder aus. */
    static Edit toggleComment(String text, int selStart, int selEnd) {
        int[] range = block(text, selStart, selEnd);
        String[] lines = text.substring(range[0], range[1]).split("\n", -1);
        boolean allCommented = true;
        boolean any = false;
        int minIndent = Integer.MAX_VALUE;
        for (String line : lines) {
            if (line.isBlank()) continue;
            any = true;
            String body = line.substring(leadingWhitespace(line).length());
            minIndent = Math.min(minIndent, line.length() - body.length());
            if (!body.startsWith("//")) allCommented = false;
        }
        if (!any) return new Edit(text, selStart, selEnd);
        var out = new StringBuilder();
        int startShift = 0;
        int totalShift = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int shift = 0;
            if (!line.isBlank()) {
                if (allCommented) {
                    int at = leadingWhitespace(line).length();
                    int remove = line.startsWith("// ", at) ? 3 : 2;
                    line = line.substring(0, at) + line.substring(at + remove);
                    shift = -remove;
                } else {
                    line = line.substring(0, minIndent) + "// " + line.substring(minIndent);
                    shift = 3;
                }
            }
            if (i == 0) startShift = shift;
            totalShift += shift;
            out.append(line);
            if (i < lines.length - 1) out.append('\n');
        }
        String result = text.substring(0, range[0]) + out + text.substring(range[1]);
        int newStart = Math.max(range[0], selStart + startShift);
        int newEnd = Math.max(newStart, selEnd + totalShift);
        return new Edit(result, newStart, newEnd);
    }

    /** Rückt die Zeilen der Auswahl um eine Stufe ein oder aus. */
    static Edit shiftIndent(String text, int selStart, int selEnd, boolean outdent) {
        int[] range = block(text, selStart, selEnd);
        String[] lines = text.substring(range[0], range[1]).split("\n", -1);
        var out = new StringBuilder();
        int startShift = 0;
        int totalShift = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int shift;
            if (outdent) {
                int remove = 0;
                while (remove < INDENT.length() && remove < line.length() && line.charAt(remove) == ' ') remove++;
                if (remove == 0 && !line.isEmpty() && line.charAt(0) == '\t') remove = 1;
                line = line.substring(remove);
                shift = -remove;
            } else {
                if (line.isEmpty()) {
                    shift = 0;
                } else {
                    line = INDENT + line;
                    shift = INDENT.length();
                }
            }
            if (i == 0) startShift = shift;
            totalShift += shift;
            out.append(line);
            if (i < lines.length - 1) out.append('\n');
        }
        String result = text.substring(0, range[0]) + out + text.substring(range[1]);
        int newStart = Math.max(range[0], selStart + startShift);
        return new Edit(result, newStart, Math.max(newStart, selEnd + totalShift));
    }

    /** true für Zeichen, die echter Code sind (nicht in Kommentar, String oder Zeichenliteral). */
    static boolean[] codeMask(String text) {
        boolean[] code = new boolean[text.length()];
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
                while (i < text.length() && text.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
                int close = text.indexOf("*/", i + 2);
                i = close < 0 ? text.length() : close + 2;
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < text.length() && text.charAt(i) != c && text.charAt(i) != '\n') {
                    if (text.charAt(i) == '\\') i++;
                    i++;
                }
                i++;
            } else {
                code[i++] = true;
            }
        }
        return code;
    }

    /** Index der passenden Klammer zu der Klammer an pos, sonst -1. */
    static int matchBracket(String text, int pos) {
        if (pos < 0 || pos >= text.length()) return -1;
        char c = text.charAt(pos);
        String open = "([{";
        String close = ")]}";
        int kind = open.indexOf(c) >= 0 ? open.indexOf(c) : close.indexOf(c);
        if (kind < 0) return -1;
        boolean[] code = codeMask(text);
        if (!code[pos]) return -1;
        boolean forward = open.indexOf(c) >= 0;
        int depth = 0;
        for (int i = pos; i >= 0 && i < text.length(); i += forward ? 1 : -1) {
            if (!code[i]) continue;
            char d = text.charAt(i);
            if (d == open.charAt(kind)) depth += forward ? 1 : -1;
            else if (d == close.charAt(kind)) depth += forward ? -1 : 1;
            if (depth == 0) return i;
        }
        return -1;
    }

    /** Klammer links oder rechts vom Cursor, die für das Paar-Markieren gilt, sonst -1. */
    static int bracketNear(String text, int caret) {
        String brackets = "()[]{}";
        if (caret > 0 && caret <= text.length() && brackets.indexOf(text.charAt(caret - 1)) >= 0) return caret - 1;
        if (caret < text.length() && brackets.indexOf(text.charAt(caret)) >= 0) return caret;
        return -1;
    }

    static List<Integer> findAll(String text, String query, boolean matchCase) {
        var hits = new ArrayList<Integer>();
        if (query.isEmpty()) return hits;
        String haystack = matchCase ? text : text.toLowerCase();
        String needle = matchCase ? query : query.toLowerCase();
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + needle.length())) {
            hits.add(at);
        }
        return hits;
    }

    record Replaced(String text, int count) {}

    static Replaced replaceAll(String text, String query, String replacement, boolean matchCase) {
        var hits = findAll(text, query, matchCase);
        if (hits.isEmpty()) return new Replaced(text, 0);
        var out = new StringBuilder();
        int last = 0;
        for (int at : hits) {
            out.append(text, last, at).append(replacement);
            last = at + query.length();
        }
        out.append(text.substring(last));
        return new Replaced(out.toString(), hits.size());
    }
}
