package codeatlas.theory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/** Lokal gespeicherter Lernfortschritt: Menge der gelösten Aufgaben-IDs. */
public final class Progress {
    private final Path file;
    private final Set<String> done = new TreeSet<>();

    public Progress(Path file) {
        this.file = file;
        load();
    }

    public static Path defaultLocation() {
        return Path.of(System.getProperty("user.home"), ".codeatlas", "theorie-fortschritt.properties");
    }

    public boolean isDone(String id) { return done.contains(id); }

    public int doneCount(Modul module) {
        int n = 0;
        for (var t : Tasks.all()) if (t.module() == module && done.contains(t.id())) n++;
        return n;
    }

    public int totalCount(Modul module) {
        int n = 0;
        for (var t : Tasks.all()) if (t.module() == module) n++;
        return n;
    }

    public void markDone(String id) {
        if (done.add(id)) save();
    }

    public void reset() {
        done.clear();
        save();
    }

    private void load() {
        if (file == null || !Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            var props = new Properties();
            props.load(reader);
            String list = props.getProperty("gelöst", "");
            for (String id : list.split(",")) if (!id.isBlank()) done.add(id.strip());
        } catch (IOException ignored) {
            // Ein kaputter Fortschritt darf das Lernen nicht verhindern.
        }
    }

    private void save() {
        if (file == null) return;
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            var props = new Properties();
            props.setProperty("gelöst", String.join(",", done));
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                props.store(writer, "CodeAtlas Theoretische Informatik");
            }
        } catch (IOException ignored) {
            // Speichern ist optional (z. B. schreibgeschütztes Home-Verzeichnis).
        }
    }
}
