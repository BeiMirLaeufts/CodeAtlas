package codeatlas.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Liest die Textform, in der die Aufzeichnung Werte ablegt: "A", 7, [1, 2], Knoten{name="A"},
 * "B"=3 (Map-Eintrag) oder Knoten #12 (Verweis). Daraus entstehen einfache Werte (String),
 * Listen, Objekte und Einträge, aus denen die Graphrollen Knoten und Kanten lesen.
 */
final class RichValue {
    record Obj(String type, Map<String, Object> fields) {}

    record Entry(Object key, Object value) {}

    private final String text;
    private int pos;

    private RichValue(String text) {
        this.text = text;
    }

    /** Liest einen Wert; was sich nicht lesen lässt, bleibt als einfacher Text erhalten. */
    static Object parse(String text) {
        // Map-Einträge stehen in der Strukturansicht als „k → v“, hier wird die Form k=v gelesen.
        var reader = new RichValue(text == null ? "" : text.replace(" → ", "="));
        try {
            Object value = reader.entryOrValue();
            reader.skip();
            return reader.pos >= reader.text.length() ? value : text.strip();
        } catch (RuntimeException unreadable) {
            return text == null ? "" : text.strip();
        }
    }

    private void skip() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
    }

    private Object entryOrValue() {
        Object first = value();
        skip();
        if (pos < text.length() && text.charAt(pos) == '=') {
            pos++;
            return new Entry(first, value());
        }
        return first;
    }

    private Object value() {
        skip();
        if (pos >= text.length()) return "";
        char c = text.charAt(pos);
        if (c == '"') {
            int end = pos + 1;
            var out = new StringBuilder();
            while (end < text.length() && text.charAt(end) != '"') {
                out.append(text.charAt(end++));
            }
            pos = Math.min(text.length(), end + 1);
            return out.toString();
        }
        if (c == '[') {
            pos++;
            var items = new ArrayList<Object>();
            skip();
            while (pos < text.length() && text.charAt(pos) != ']') {
                items.add(entryOrValue());
                skip();
                if (pos < text.length() && text.charAt(pos) == ',') pos++;
                skip();
            }
            pos++;
            return items;
        }
        int start = pos;
        while (pos < text.length() && ",]}=[{".indexOf(text.charAt(pos)) < 0) pos++;
        String token = text.substring(start, pos).strip();
        if (pos < text.length() && text.charAt(pos) == '{') {
            pos++;
            var fields = new LinkedHashMap<String, Object>();
            skip();
            while (pos < text.length() && text.charAt(pos) != '}') {
                int nameStart = pos;
                while (pos < text.length() && text.charAt(pos) != '=' && text.charAt(pos) != '}') pos++;
                String name = text.substring(nameStart, pos).strip();
                if (pos < text.length() && text.charAt(pos) == '=') {
                    pos++;
                    fields.put(name, value());
                } else if (!name.isEmpty()) {
                    fields.put(name, "");
                }
                skip();
                if (pos < text.length() && text.charAt(pos) == ',') pos++;
                skip();
            }
            pos++;
            return new Obj(token, fields);
        }
        int hash = token.indexOf(" #");
        if (hash > 0 && token.substring(hash + 2).matches("\\d+")) {
            return new Obj(token.substring(0, hash), new LinkedHashMap<>(Map.of("#", token.substring(hash + 2))));
        }
        return token;
    }

    // ---- Hilfen zum Auslesen -------------------------------------------------------------

    private static final List<String> ID_FIELDS = List.of("name", "label", "id", "key", "value",
            "bezeichnung", "nummer", "wert", "beschriftung");

    /** Kurztext eines Wertes: Knotenname, Zahl oder Text. */
    static String label(Object value) {
        if (value instanceof String text) return text;
        if (value instanceof Entry entry) return label(entry.key());
        if (value instanceof List<?> list) return list.isEmpty() ? "" : label(list.getFirst());
        if (value instanceof Obj obj) {
            // Unaufgelöster Verweis ("Knoten #12"): bleibt als solcher erkennbar, damit er kein Knotenname wird.
            if (obj.fields().size() == 1 && obj.fields().containsKey("#")) return obj.type() + " #" + obj.fields().get("#");
            for (String id : ID_FIELDS) {
                Object field = field(obj, id);
                if (field != null && !(field instanceof Obj) && !(field instanceof List<?>)) return label(field);
            }
            for (Object field : obj.fields().values()) {
                if (!(field instanceof List<?>) && !(field instanceof Obj)) return label(field);
            }
            Object id = obj.fields().get("#");
            return id == null ? obj.type() : obj.type() + " #" + id;
        }
        return "";
    }

    static Object field(Obj obj, String name) {
        for (var entry : obj.fields().entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(name)) return entry.getValue();
        }
        return null;
    }

    /** Erstes vorhandenes Feld aus einer Liste möglicher Namen. */
    static Object firstField(Obj obj, List<String> names) {
        for (String name : names) {
            Object value = field(obj, name);
            if (value != null) return value;
        }
        return null;
    }

    static Integer integer(Object value) {
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.strip());
            } catch (NumberFormatException notNumber) {
                return null;
            }
        }
        return null;
    }
}
