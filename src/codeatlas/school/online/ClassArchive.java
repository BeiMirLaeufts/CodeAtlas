package codeatlas.school.online;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import codeatlas.school.Feedback;
import codeatlas.school.Role;
import codeatlas.school.Task;

/**
 * Löschkonzept: "Klasse archivieren und löschen" (z. B. am Schuljahresende). Exportiert zuerst alles Lesbare in eine
 * lokale ZIP-Datei der Lehrkraft (Klassenliste mit Namen, Aufgaben, alle Abgabe-Versionen entschlüsselt, Rückmeldungen
 * und Noten als CSV) und löscht danach alle Dateien im gemeinsamen Speicher sowie den lokalen Zwischenspeicher.
 * Hinweis: Bei GitHub bleibt die Git-Historie erhalten; dort muss das Repository zusätzlich in GitHub gelöscht werden.
 */
public final class ClassArchive {
    private ClassArchive() {}

    /** Ergebnis: Anzahl exportierter Abgaben und gelöschter Dateien. */
    public record Result(Path archive, int submissions, int deletedFiles) {}

    /** Nur exportieren (ohne Löschen). */
    public static int export(Session teacher, Path zipFile) throws IOException {
        if (teacher.role() != Role.LEHRER) throw new IllegalStateException("Das darf nur die Lehrkraft.");
        OnlineBackend backend = teacher.backend();
        var accounts = new Accounts(teacher).list();
        int count = 0;
        Path temp = Files.createTempFile(zipFile.toAbsolutePath().getParent(), ".archiv", ".tmp");
        try (OutputStream raw = Files.newOutputStream(temp); var zip = new ZipOutputStream(raw)) {
            var list = new StringBuilder("﻿Benutzerkennung;Name;gesperrt\n");
            for (Accounts.Info info : accounts) {
                list.append(csv(info.user())).append(';').append(csv(info.displayName())).append(';')
                        .append(info.disabled() ? "ja" : "nein").append('\n');
            }
            put(zip, "klassenliste.csv", list.toString());
            var grades = new StringBuilder("﻿Aufgabe;Benutzerkennung;Name;Note;Punkte;von;Tests bestanden;Tests gesamt;Kommentar;zurückgegeben\n");
            for (Task task : backend.tasks()) {
                String seg = OnlineBackend.segment(task.id());
                put(zip, "aufgaben/" + seg + ".properties", task.toText());
                for (String user : users(teacher, task.id())) {
                    for (OnlineBackend.Received item : backend.history(task.id(), user)) {
                        String base = "abgaben/" + seg + "/" + user + "/" + item.time();
                        if (item.submission() != null) {
                            put(zip, base + "_" + safe(item.submission().fileName()), item.submission().source());
                            count++;
                        }
                        if (item.status() != OnlineBackend.Status.OK) {
                            put(zip, base + "_HINWEIS.txt", "Status: " + item.status() + "\n" + item.note() + "\n");
                        }
                    }
                }
                for (Feedback fb : backend.feedbacks(task.id())) {
                    grades.append(csv(task.title())).append(';').append(csv(fb.student())).append(';')
                            .append(csv(backend.displayName(fb.student()))).append(';').append(csv(fb.grade())).append(';')
                            .append(fb.points()).append(';').append(fb.maxPoints()).append(';').append(fb.passed()).append(';')
                            .append(fb.total()).append(';').append(csv(fb.comment())).append(';').append(csv(fb.returnedAt()))
                            .append('\n');
                }
            }
            put(zip, "rueckmeldungen-und-noten.csv", grades.toString());
            put(zip, "LIESMICH.txt", "CodeAtlas – Archiv der Klasse " + teacher.className() + "\n"
                    + "Enthält personenbezogene Daten (Namen, Abgaben, Noten). Nach den schulischen Aufbewahrungsfristen löschen.\n");
        } catch (IOException | RuntimeException exception) {
            Files.deleteIfExists(temp);
            throw exception;
        }
        Files.move(temp, zipFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return count;
    }

    /**
     * Exportiert nach {@code zipFile} und löscht danach alle Dateien im Speicher der Klasse (auch class.json; der
     * Klassencode funktioniert danach nicht mehr) und den lokalen Zwischenspeicher dieser Klasse.
     */
    public static Result archiveAndDelete(Session teacher, Path zipFile) throws IOException {
        int submissions = export(teacher, zipFile);
        ClassStore store = teacher.store();
        List<ClassStore.Entry> files = new ArrayList<>(store.listFiles(""));
        files.sort(Comparator.comparing((ClassStore.Entry entry) -> entry.path().equals(ClassInfo.PATH)).thenComparing(ClassStore.Entry::path));
        int deleted = 0;
        for (ClassStore.Entry entry : files) {
            if (entry.path().startsWith(".git/") || entry.name().equals("README.md") && !entry.path().contains("/")) continue;
            store.delete(entry.path(), "CodeAtlas: Klasse gelöscht", ClassStore.ANY);
            deleted++;
        }
        removeEmptyDirectories(store);
        deleteTree(codeatlas.school.Profile.home().resolve("school").resolve("online").resolve(teacher.repoName().replace('/', '_')));
        return new Result(zipFile, submissions, deleted);
    }

    /** Wie {@link #archiveAndDelete(Session, Path)} mit der Sitzung hinter der Kontenverwaltung. */
    public static Result archiveAndDelete(Accounts accounts, Path zipFile) throws IOException {
        return archiveAndDelete(accounts.teacher(), zipFile);
    }

    private static void removeEmptyDirectories(ClassStore store) throws IOException {
        if (store instanceof WebDavStore dav) {
            for (ClassStore.Entry entry : store.list("")) if (entry.directory()) dav.deleteDirectory(entry.path());
        } else if (store instanceof FolderStore folder) {
            folder.removeEmptyDirectories();
        }
    }

    private static List<String> users(Session teacher, String taskId) throws IOException {
        var users = new ArrayList<String>();
        for (ClassStore.Entry entry : teacher.store().list("submissions/" + OnlineBackend.segment(taskId))) {
            if (entry.directory()) users.add(entry.name());
        }
        return users;
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private static String safe(String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        return clean.isEmpty() ? "Abgabe.txt" : clean;
    }

    private static void put(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String csv(String text) {
        String flat = (text == null ? "" : text).replace("\r", " ").replace("\n", " ");
        if (!flat.isEmpty() && "=+-@".indexOf(flat.charAt(0)) >= 0) flat = "'" + flat;
        return flat.contains(";") || flat.contains("\"") ? "\"" + flat.replace("\"", "\"\"") + "\"" : flat;
    }
}
