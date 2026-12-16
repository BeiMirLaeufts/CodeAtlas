package codeatlas.school.online;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Gemeinsamer Speicher einer Klasse (GitHub-Repository oder Ordner). Pfade sind relativ und mit "/" getrennt,
 * z. B. "accounts/anna.json". Jede Datei hat eine Versions-ID (bei GitHub der Blob-sha), die beim Schreiben
 * als {@code expectedVersion} zur Konflikterkennung dient.
 */
public interface ClassStore {
    /** Als expectedVersion: Datei ohne Prüfung überschreiben (oder neu anlegen). */
    String ANY = "*";

    /** Inhalt und Version einer Datei. */
    record Stored(byte[] data, String version) {}

    /** Eintrag einer Verzeichnisliste. */
    record Entry(String path, boolean directory, String version) {
        public String name() {
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    String describe();

    /** Leer, wenn die Datei nicht existiert. */
    Optional<Stored> read(String path) throws IOException;

    /**
     * Schreibt eine Datei und gibt die neue Version zurück.
     * expectedVersion: {@code null} = Datei darf noch nicht existieren; {@link #ANY} = egal; sonst muss die Version passen.
     *
     * @throws ConflictException bei abweichender Version
     */
    String write(String path, byte[] data, String message, String expectedVersion) throws IOException;

    /** expectedVersion wie bei write ({@code null} wird wie {@link #ANY} behandelt). Fehlende Datei: kein Fehler. */
    void delete(String path, String message, String expectedVersion) throws IOException;

    /** Einträge direkt unter dem Verzeichnis (nicht rekursiv); leer, wenn es das Verzeichnis nicht gibt. */
    List<Entry> list(String directory) throws IOException;

    default boolean exists(String path) throws IOException {
        return read(path).isPresent();
    }

    /** Alle Dateien unter dem Verzeichnis, rekursiv. */
    default List<Entry> listFiles(String directory) throws IOException {
        var result = new ArrayList<Entry>();
        for (Entry entry : list(directory)) {
            if (entry.directory()) result.addAll(listFiles(entry.path()));
            else result.add(entry);
        }
        return result;
    }

    /**
     * Lesen-Ändern-Schreiben mit Wiederholung bei Konflikten (bis zu 6 Versuche). Die Funktion bekommt den
     * aktuellen Inhalt (oder leer) und liefert den neuen; null bedeutet: nichts ändern.
     */
    default void update(String path, String message, UnaryOperator<Optional<byte[]>> change) throws IOException {
        ConflictException last = null;
        for (int attempt = 0; attempt < 6; attempt++) {
            Optional<Stored> current = read(path);
            Optional<byte[]> next = change.apply(current.map(Stored::data));
            if (next == null) return;
            try {
                write(path, next.orElseThrow(), message, current.map(Stored::version).orElse(null));
                return;
            } catch (ConflictException conflict) {
                last = conflict;
                try {
                    Thread.sleep(20L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw last != null ? last : new ConflictException("Gleichzeitige Änderung, bitte erneut versuchen.");
    }

    /** Prüft einen Pfad: relativ, ohne "..", Backslash oder leere Teile. */
    static String checkPath(String path) throws StoreException {
        if (path == null || path.isBlank() || path.startsWith("/") || path.endsWith("/") || path.contains("\\")
                || path.contains("//") || path.indexOf('\0') >= 0) {
            throw new StoreException(StoreException.Kind.OTHER, "Ungültiger Speicherpfad.");
        }
        for (String part : path.split("/")) {
            if (part.equals("..") || part.equals(".") || part.isEmpty()) {
                throw new StoreException(StoreException.Kind.OTHER, "Ungültiger Speicherpfad.");
            }
        }
        return path;
    }
}
