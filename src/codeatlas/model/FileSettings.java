package codeatlas.model;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * Einstellungen der Graphansicht, die zu einer Java-Datei gehören: Rollenzuordnung und Testgraph.
 * Sie liegen neben der Datei (Main.java.atlas) und wandern mit ihr, etwa auf einem USB-Stick.
 */
public record FileSettings(GraphSpec graph, GraphRoles roles) {
    public static final String SUFFIX = ".atlas";

    public static Path sidecar(Path javaFile) {
        return javaFile.resolveSibling(javaFile.getFileName() + SUFFIX);
    }

    /** Liest die Einstellungen; fehlende oder unlesbare Dateien ergeben leer. */
    public static Optional<FileSettings> load(Path javaFile) {
        Path file = sidecar(javaFile);
        if (!Files.isRegularFile(file)) return Optional.empty();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            var properties = new Properties();
            properties.load(reader);
            GraphSpec graph = null;
            String text = properties.getProperty("graph");
            if (text != null) {
                try {
                    graph = GraphSpec.fromText(text);
                } catch (IllegalArgumentException invalid) {
                    graph = null;
                }
            }
            return Optional.of(new FileSettings(graph, GraphRoles.fromProperties(properties)));
        } catch (IOException | IllegalArgumentException unreadable) {
            return Optional.empty();
        }
    }

    /** Schreibt die Einstellungen; bei Standardwerten wird eine vorhandene Datei entfernt. */
    public void save(Path javaFile) throws IOException {
        Path file = sidecar(javaFile);
        if (roles.equals(GraphRoles.AUTO) && (graph == null || graph.equals(GraphSpec.sample()))) {
            Files.deleteIfExists(file);
            return;
        }
        var properties = roles.toProperties();
        if (graph != null) properties.setProperty("graph", graph.toText());
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            properties.store(writer, "CodeAtlas: Graphansicht zu " + javaFile.getFileName());
        }
    }
}
