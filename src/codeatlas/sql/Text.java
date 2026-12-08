package codeatlas.sql;

import java.util.Collection;

/** Kleine Textwerkzeuge: Ähnlichkeitssuche für Tippfehler und Wertdarstellung. */
final class Text {
    private Text() {}

    /** Liefert den ähnlichsten Kandidaten (Groß-/Kleinschreibung egal) oder null, wenn keiner nah genug ist. */
    static String closest(String word, Collection<String> candidates) {
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (String candidate : candidates) {
            int d = distance(word.toLowerCase(), candidate.toLowerCase());
            if (d < bestDistance) {
                bestDistance = d;
                best = candidate;
            }
        }
        int limit = Math.max(1, Math.min(3, (word.length() + 1) / 2));
        return best != null && bestDistance <= limit ? best : null;
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[b.length()];
    }

    /** Anzeigeform eines SQL-Werts. */
    static String show(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Double d) {
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.format("%.1f", d).replace(',', '.');
            String s = String.format("%.4f", d).replace(',', '.');
            s = s.replaceAll("0+$", "");
            return s.endsWith(".") ? s + "0" : s;
        }
        return String.valueOf(value);
    }

    /** SQL-Literal für Export. */
    static String literal(Object value) {
        if (value == null) return "NULL";
        if (value instanceof String s) return "'" + s.replace("'", "''") + "'";
        return show(value);
    }
}
