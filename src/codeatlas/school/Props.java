package codeatlas.school;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Kleine Hilfe für Textdateien im Properties-Format (UTF-8, mehrzeilige Werte erlaubt). */
final class Props {
    private final Properties values = new Properties();

    static Props parse(String text) {
        var props = new Props();
        try {
            props.values.load(new StringReader(text));
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalArgumentException("Datei nicht lesbar: " + exception.getMessage(), exception);
        }
        return props;
    }

    static Props read(InputStream in) throws IOException {
        return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
    }

    Props put(String key, Object value) {
        values.setProperty(key, value == null ? "" : value.toString());
        return this;
    }

    String get(String key) {
        return values.getProperty(key, "");
    }

    int integer(String key, int fallback) {
        try {
            return Integer.parseInt(get(key).trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    boolean has(String key) {
        return values.containsKey(key);
    }

    String text() {
        var writer = new StringWriter();
        try {
            values.store(writer, null);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        // Die Kommentarzeile mit dem Zeitstempel weglassen, damit Dateien reproduzierbar bleiben.
        var lines = writer.toString().lines().filter(line -> !line.startsWith("#")).toList();
        return String.join("\n", lines) + "\n";
    }

    void write(OutputStream out) throws IOException {
        out.write(text().getBytes(StandardCharsets.UTF_8));
    }
}
