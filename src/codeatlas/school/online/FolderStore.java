package codeatlas.school.online;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Klassenspeicher in einem Ordner: gemeinsamer Ordner (Netzlaufwerk, Nextcloud-Sync-Ordner), Tests, Offline-Betrieb. Version = SHA-256 des Inhalts (gekürzt). */
public final class FolderStore implements ClassStore {
    private static final Object LOCK = new Object();
    private final Path root;

    public FolderStore(Path root) {
        this.root = root;
    }

    @Override
    public String describe() {
        return "Ordner " + root;
    }

    private Path resolve(String path) throws StoreException {
        return root.resolve(ClassStore.checkPath(path));
    }

    static String versionOf(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data), 0, 10);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Override
    public Optional<Stored> read(String path) throws IOException {
        Path file = resolve(path);
        if (!Files.isRegularFile(file)) return Optional.empty();
        byte[] data = Files.readAllBytes(file);
        return Optional.of(new Stored(data, versionOf(data)));
    }

    @Override
    public String write(String path, byte[] data, String message, String expectedVersion) throws IOException {
        Path file = resolve(path);
        synchronized (LOCK) {
            boolean exists = Files.isRegularFile(file);
            if (!ANY.equals(expectedVersion)) {
                if (expectedVersion == null && exists) throw new ConflictException("Die Datei gibt es schon.");
                if (expectedVersion != null && (!exists || !versionOf(Files.readAllBytes(file)).equals(expectedVersion))) {
                    throw new ConflictException("Die Datei wurde zwischenzeitlich geändert.");
                }
            }
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), ".schreiben", ".tmp");
            Files.write(temp, data);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return versionOf(data);
    }

    @Override
    public void delete(String path, String message, String expectedVersion) throws IOException {
        Path file = resolve(path);
        synchronized (LOCK) {
            if (!Files.isRegularFile(file)) return;
            if (expectedVersion != null && !ANY.equals(expectedVersion)
                    && !versionOf(Files.readAllBytes(file)).equals(expectedVersion)) {
                throw new ConflictException("Die Datei wurde zwischenzeitlich geändert.");
            }
            Files.delete(file);
        }
    }

    @Override
    public List<Entry> list(String directory) throws IOException {
        Path dir = directory.isEmpty() ? root : resolve(directory);
        var result = new ArrayList<Entry>();
        if (!Files.isDirectory(dir)) return result;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.startsWith(".schreiben")) continue;
                String path = directory.isEmpty() ? name : directory + "/" + name;
                boolean isDir = Files.isDirectory(file);
                result.add(new Entry(path, isDir, isDir ? "" : versionOf(Files.readAllBytes(file))));
            }
        }
        return result;
    }

    /** Entfernt leere Unterordner (nach dem Löschen einer Klasse). */
    void removeEmptyDirectories() throws IOException {
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path dir : walk.filter(Files::isDirectory).sorted(java.util.Comparator.reverseOrder()).toList()) {
                if (dir.equals(root)) continue;
                try (Stream<Path> inside = Files.list(dir)) {
                    if (inside.findAny().isEmpty()) Files.delete(dir);
                }
            }
        }
    }
}
