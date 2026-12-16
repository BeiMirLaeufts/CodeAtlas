package codeatlas.school;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Austauschformate als ZIP-Dateien. Gelesen wird nur in den Speicher (nie in Pfade entpackt), mit Größenlimits.
 * <ul>
 *   <li>Aufgabenpaket .catask (auch .zip): aufgabe.properties plus Startcode als Lesehilfe</li>
 *   <li>Abgabe .casub: abgabe.properties plus die .java-Datei; eine Klassen-ZIP darf viele .casub enthalten</li>
 *   <li>Rückgabe .caback: je Person eine .cafeedback-Datei plus uebersicht.csv</li>
 * </ul>
 */
public final class Packages {
    private static final int MAX_ENTRY_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ENTRIES = 5000;

    private Packages() {}

    // ---- Aufgabenpaket ----

    public static void writeTask(Task task, Path target) throws IOException {
        try (var out = new ZipOutputStream(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            // Schülerfassung: versteckte Tests ohne Inhalt, optional ohne erwartete Werte.
            Task shared = task.forStudents();
            put(out, "aufgabe.properties", shared.toText());
            if (!shared.starterCode().isEmpty()) put(out, "startcode/" + shared.fileName(), shared.starterCode());
        }
    }

    public static Task readTask(Path file) throws IOException {
        for (Named entry : entries(Files.readAllBytes(file))) {
            if (entry.name().endsWith("aufgabe.properties")) return parse(() -> Task.fromText(entry.text()));
        }
        throw new IOException("Das Paket enthält keine Aufgabe (aufgabe.properties fehlt).");
    }

    // ---- Abgaben ----

    public static void writeSubmission(Submission submission, Path target) throws IOException {
        try (var out = new ZipOutputStream(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            put(out, "abgabe.properties", submission.toText());
            put(out, submission.fileName(), submission.source());
        }
    }

    /** Liest eine .casub, eine Klassen-ZIP mit vielen Abgaben oder einen Ordner voller Abgaben. */
    public static List<Submission> readSubmissions(Path source) throws IOException {
        var found = new ArrayList<Submission>();
        if (Files.isDirectory(source)) {
            try (var files = Files.list(source)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".casub") || name.endsWith(".zip")) found.addAll(readSubmissions(file));
                }
            }
        } else {
            collectSubmissions(Files.readAllBytes(source), found, 0);
        }
        return found;
    }

    private static void collectSubmissions(byte[] zip, List<Submission> found, int depth) throws IOException {
        for (Named entry : entries(zip)) {
            if (entry.name().endsWith("abgabe.properties")) {
                found.add(parse(() -> Submission.fromText(entry.text())));
            } else if (entry.name().endsWith(".casub") && depth < 2) {
                collectSubmissions(entry.bytes(), found, depth + 1);
            }
        }
    }

    // ---- Rückgabe ----

    public static void writeFeedback(List<Feedback> feedbacks, Task task, Path target) throws IOException {
        try (var out = new ZipOutputStream(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            var csv = new StringBuilder("Schüler;Bestanden;Gesamt;Punkte;Maximal;Prozent;Note;Kommentar\n");
            var used = new java.util.HashSet<String>();
            for (Feedback feedback : feedbacks) {
                String base = LocalFolderBackend.safe(feedback.student());
                String entryName = base;
                for (int n = 2; !used.add(entryName.toLowerCase(java.util.Locale.ROOT)); n++) entryName = base + "-" + n;
                put(out, entryName + ".cafeedback", feedback.toText());
                csv.append(cell(feedback.student())).append(';').append(feedback.passed()).append(';')
                        .append(feedback.total()).append(';').append(feedback.points()).append(';')
                        .append(feedback.maxPoints()).append(';')
                        .append(String.format(java.util.Locale.GERMAN, "%.0f", Grading.percent(feedback.points(), feedback.maxPoints())))
                        .append(';').append(cell(feedback.grade())).append(';')
                        .append(cell(feedback.comment())).append('\n');
            }
            put(out, "uebersicht.csv", "﻿" + csv);
        }
    }

    private static String cell(String text) {
        String flat = text.replace("\r", " ").replace("\n", " ").replace(';', ',');
        // Schutz vor Formeln in Tabellenkalkulationen
        return !flat.isEmpty() && "=+-@".indexOf(flat.charAt(0)) >= 0 ? "'" + flat : flat;
    }

    public static List<Feedback> readFeedback(Path file) throws IOException {
        var found = new ArrayList<Feedback>();
        for (Named entry : entries(Files.readAllBytes(file))) {
            if (entry.name().endsWith(".cafeedback")) found.add(parse(() -> Feedback.fromText(entry.text())));
        }
        if (found.isEmpty()) throw new IOException("Die Datei enthält keine Rückmeldung.");
        return found;
    }

    // ---- Hilfen ----

    private record Named(String name, byte[] bytes) {
        String text() {
            String text = new String(bytes, StandardCharsets.UTF_8);
            return text.startsWith("﻿") ? text.substring(1) : text;
        }
    }

    private static List<Named> entries(byte[] zip) throws IOException {
        var result = new ArrayList<Named>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (result.size() >= MAX_ENTRIES) throw new IOException("Das Archiv enthält zu viele Dateien.");
                if (entry.isDirectory()) continue;
                result.add(new Named(entry.getName(), limited(in)));
            }
        } catch (java.util.zip.ZipException exception) {
            throw new IOException("Keine gültige ZIP-Datei: " + exception.getMessage(), exception);
        }
        if (result.isEmpty()) throw new IOException("Das Archiv ist leer oder keine ZIP-Datei.");
        return result;
    }

    private static byte[] limited(InputStream in) throws IOException {
        var buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) > 0) {
            buffer.write(chunk, 0, read);
            if (buffer.size() > MAX_ENTRY_BYTES) throw new IOException("Eine Datei im Archiv ist zu groß (über 2 MB).");
        }
        return buffer.toByteArray();
    }

    private static void put(ZipOutputStream out, String name, String text) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    private static <T> T parse(java.util.function.Supplier<T> parser) throws IOException {
        try {
            return parser.get();
        } catch (IllegalArgumentException exception) {
            throw new IOException(exception.getMessage(), exception);
        }
    }
}
