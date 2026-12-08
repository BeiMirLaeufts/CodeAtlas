package codeatlas.school.online;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Winziger JSON-Leser/-Schreiber (Objekte, Listen, Strings, Zahlen, Wahrheitswerte, null). */
final class Json {
    private final String text;
    private int pos;

    private Json(String text) {
        this.text = text;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) throw new IllegalArgumentException("JSON-Objekt erwartet.");
        return (Map<String, Object>) value;
    }

    static Object parse(String text) {
        var json = new Json(text);
        json.ws();
        Object value = json.value();
        json.ws();
        if (json.pos != text.length()) throw json.fail();
        return value;
    }

    private IllegalArgumentException fail() {
        return new IllegalArgumentException("Ungültiges JSON an Position " + pos + ".");
    }

    private void ws() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
    }

    private Object value() {
        if (pos >= text.length()) throw fail();
        char c = text.charAt(pos);
        if (c == '{') {
            pos++;
            var map = new LinkedHashMap<String, Object>();
            ws();
            if (peek('}')) return map;
            do {
                ws();
                String key = string();
                ws();
                expect(':');
                ws();
                map.put(key, value());
                ws();
            } while (peek(','));
            expect('}');
            return map;
        }
        if (c == '[') {
            pos++;
            var list = new ArrayList<Object>();
            ws();
            if (peek(']')) return list;
            do {
                ws();
                list.add(value());
                ws();
            } while (peek(','));
            expect(']');
            return list;
        }
        if (c == '"') return string();
        if (text.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
        if (text.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
        if (text.startsWith("null", pos)) { pos += 4; return null; }
        int start = pos;
        while (pos < text.length() && "+-0123456789.eE".indexOf(text.charAt(pos)) >= 0) pos++;
        if (start == pos) throw fail();
        try {
            return Long.parseLong(text.substring(start, pos));
        } catch (NumberFormatException exception) {
            try {
                return Double.parseDouble(text.substring(start, pos));
            } catch (NumberFormatException second) {
                throw fail();
            }
        }
    }

    private boolean peek(char c) {
        if (pos < text.length() && text.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    private void expect(char c) {
        if (!peek(c)) throw fail();
    }

    private String string() {
        expect('"');
        var out = new StringBuilder();
        while (true) {
            if (pos >= text.length()) throw fail();
            char c = text.charAt(pos++);
            if (c == '"') return out.toString();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (pos >= text.length()) throw fail();
            char e = text.charAt(pos++);
            switch (e) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'u' -> {
                    if (pos + 4 > text.length()) throw fail();
                    try {
                        out.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                    } catch (NumberFormatException exception) {
                        throw fail();
                    }
                    pos += 4;
                }
                default -> out.append(e);
            }
        }
    }

    // ---- Schreiben ----

    static String write(Object value) {
        var out = new StringBuilder();
        write(out, value, 0);
        return out.append('\n').toString();
    }

    private static void write(StringBuilder out, Object value, int depth) {
        String indent = "  ".repeat(depth + 1);
        if (value == null) {
            out.append("null");
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append("{\n");
            int n = 0;
            for (var entry : map.entrySet()) {
                out.append(indent);
                quote(out, String.valueOf(entry.getKey()));
                out.append(": ");
                write(out, entry.getValue(), depth + 1);
                out.append(++n < map.size() ? ",\n" : "\n");
            }
            out.append("  ".repeat(depth)).append('}');
        } else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(", ");
                write(out, list.get(i), depth + 1);
            }
            out.append(']');
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
        } else {
            quote(out, value.toString());
        }
    }

    private static void quote(StringBuilder out, String s) {
        out.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }

    // ---- Zugriffshilfen ----

    static String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : value.toString();
    }

    static boolean bool(Map<String, Object> map, String key) {
        return Boolean.TRUE.equals(map.get(key));
    }

    static long num(Map<String, Object> map, String key, long fallback) {
        return map.get(key) instanceof Number number ? number.longValue() : fallback;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Map<String, Object> map, String key) {
        return map.get(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>();
    }

    static List<String> strings(Map<String, Object> map, String key) {
        var result = new ArrayList<String>();
        if (map.get(key) instanceof List<?> list) for (Object o : list) result.add(String.valueOf(o));
        return result;
    }
}
