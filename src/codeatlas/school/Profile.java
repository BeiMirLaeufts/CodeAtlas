package codeatlas.school;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Gewählte Rolle und Name, gespeichert im Nutzerverzeichnis (~/.codeatlas/profile.properties). */
public record Profile(Role role, String name) {
    /** Basisordner für Profil und lokale Schuldaten. Für Tests mit -Dcodeatlas.home überschreibbar. */
    public static Path home() {
        String override = System.getProperty("codeatlas.home");
        return override != null && !override.isBlank() ? Path.of(override)
                : Path.of(System.getProperty("user.home"), ".codeatlas");
    }

    public static Optional<Profile> load() {
        Path file = home().resolve("profile.properties");
        try {
            if (!Files.isRegularFile(file)) return Optional.empty();
            Props props = Props.parse(Files.readString(file, StandardCharsets.UTF_8));
            return Optional.of(new Profile(Role.valueOf(props.get("role")), props.get("name")));
        } catch (IOException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public void save() throws IOException {
        Files.createDirectories(home());
        Files.writeString(home().resolve("profile.properties"),
                new Props().put("role", role.name()).put("name", name).text(), StandardCharsets.UTF_8);
    }

    public static void clear() throws IOException {
        Files.deleteIfExists(home().resolve("profile.properties"));
    }
}
