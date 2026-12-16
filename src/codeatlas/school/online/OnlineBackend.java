package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import codeatlas.school.Feedback;
import codeatlas.school.Packages;
import codeatlas.school.Role;
import codeatlas.school.SchoolBackend;
import codeatlas.school.Submission;
import codeatlas.school.Task;

/**
 * {@link SchoolBackend} über den Klassenspeicher (GitHub oder Ordner), je nach Rolle der {@link Session}.
 * <ul>
 *   <li><b>Lehrkraft:</b> saveTask (veröffentlicht), assign, unpublish, deleteTask, tasks, submissions/received/history,
 *       saveFeedback, feedbacks.</li>
 *   <li><b>Schüler:</b> tasks (nur zugewiesene, offline aus dem Cache), task, submit/saveSubmission (offline:
 *       Warteschlange), flushQueue, feedback.</li>
 * </ul>
 * Aufrufe der falschen Rolle werfen {@link IllegalStateException}. Alle Methoden blockieren (Netzwerk) und gehören
 * nicht in den Swing-Ereignisthread. Der Ablauf von {@link Submission#student()} ist der Benutzername.
 */
public final class OnlineBackend implements SchoolBackend {
    /** Prüfstatus einer empfangenen Abgabe. */
    public enum Status { OK, SIGNATURE_INVALID, UNREADABLE }

    /** Ergebnis von {@link #submit}. */
    public enum SubmitResult { SENT, QUEUED }

    /**
     * Eine Abgabe samt Prüfergebnis. {@code submission} ist null bei UNREADABLE (z. B. manipuliert).
     * {@code time} ist der Zeitstempel aus dem Dateinamen.
     */
    public record Received(String taskId, String user, String time, Status status, String note, Submission submission) {}

    private static final int MAX_SOURCE_BYTES = 1024 * 1024;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS").withZone(ZoneOffset.UTC);

    private final Session session;
    private final ClassStore store;
    private final Path cache;
    private final Map<String, AccountFile> accountCache = new HashMap<>();

    public OnlineBackend(Session session, Path cacheDir) {
        this.session = session;
        this.store = session.store();
        this.cache = cacheDir;
    }

    @Override
    public String name() {
        return "Klasse " + session.className() + " (" + store.describe() + ")";
    }

    private void requireTeacher() {
        if (session.role() != Role.LEHRER) throw new IllegalStateException("Das darf nur die Lehrkraft.");
    }

    private void requireStudent() {
        if (session.role() != Role.SCHUELER) throw new IllegalStateException("Das ist nur für Schülerinnen und Schüler.");
    }

    // ---- Pfade ----

    static String segment(String id) {
        if (id != null && id.matches("[A-Za-z0-9_-][A-Za-z0-9._-]{0,63}")) return id;
        return "t-" + HexFormat.of().formatHex(Crypto.sha256(Crypto.utf8(id == null ? "" : id)), 0, 8);
    }

    private static String taskFile(String id) {
        return "tasks/" + segment(id) + ".catask";
    }

    private static String assignFile(String id) {
        return "tasks/" + segment(id) + ".assign.json";
    }

    private static String privateFile(String id) {
        return "private/" + segment(id) + ".enc";
    }

    private static byte[] aad(String path) {
        return Crypto.utf8(path);
    }

    private static String message(String what, String id) {
        return "CodeAtlas: " + what; // neutral: keine Kennungen in Commit-Nachrichten
    }

    // ---- Aufgaben: Lehrkraft ----

    /** Speichert die vollständige Aufgabe lokal und verschlüsselt im Repository und veröffentlicht die Schülerfassung. */
    @Override
    public void saveTask(Task task) throws IOException {
        requireTeacher();
        Path local = cache.resolve("tasks-full").resolve(segment(task.id()) + ".properties");
        Files.createDirectories(local.getParent());
        Files.writeString(local, task.toText(), StandardCharsets.UTF_8);
        try {
            store.write(privateFile(task.id()), Crypto.seal(session.info().encPub(), aad(privateFile(task.id())),
                    Crypto.utf8(task.toText())), message("Aufgabe sichern", task.id()), ClassStore.ANY);
        } catch (Crypto.CryptoException exception) {
            throw new IOException("Verschlüsselung der Aufgabe fehlgeschlagen.");
        }
        store.write(taskFile(task.id()), packageBytes(task), message("Aufgabe veröffentlichen", task.id()), ClassStore.ANY);
        if (!store.exists(assignFile(task.id()))) {
            try {
                store.write(assignFile(task.id()), Assignment.everyone().toBytes(), message("Zuweisung", task.id()), null);
            } catch (ConflictException exists) {
                // gleichzeitig angelegt: gilt
            }
        }
    }

    private static byte[] packageBytes(Task task) throws IOException {
        Path temp = Files.createTempFile("codeatlas-task-", ".catask");
        try {
            Packages.writeTask(task, temp); // Schülerfassung ohne versteckte Werte
            return Files.readAllBytes(temp);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static Task readPackage(byte[] data) throws IOException {
        Path temp = Files.createTempFile("codeatlas-task-", ".catask");
        try {
            Files.write(temp, data);
            return Packages.readTask(temp);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void assign(String taskId, Assignment assignment) throws IOException {
        requireTeacher();
        store.write(assignFile(taskId), assignment.toBytes(), message("Zuweisung", taskId), ClassStore.ANY);
    }

    public Assignment assignment(String taskId) throws IOException {
        Optional<ClassStore.Stored> stored = store.read(assignFile(taskId));
        return stored.map(value -> Assignment.parse(value.data())).orElse(new Assignment(false, java.util.Set.of()));
    }

    /** Nimmt eine Aufgabe zurück: Schüler sehen sie nicht mehr; Abgaben und die gesicherte Aufgabe bleiben. */
    public void unpublish(String taskId) throws IOException {
        requireTeacher();
        store.delete(taskFile(taskId), message("Aufgabe zurücknehmen", taskId), ClassStore.ANY);
    }

    public boolean isPublished(String taskId) throws IOException {
        return store.exists(taskFile(taskId));
    }

    @Override
    public void deleteTask(String id) throws IOException {
        requireTeacher();
        store.delete(taskFile(id), message("Aufgabe löschen", id), ClassStore.ANY);
        store.delete(assignFile(id), message("Zuweisung löschen", id), ClassStore.ANY);
        store.delete(privateFile(id), message("Aufgabe löschen", id), ClassStore.ANY);
        Files.deleteIfExists(cache.resolve("tasks-full").resolve(segment(id) + ".properties"));
    }

    private Task openPrivate(ClassStore.Stored stored, String path) throws IOException {
        try {
            return Task.fromText(new String(Crypto.open(session.keys().enc(), aad(path), stored.data()), StandardCharsets.UTF_8));
        } catch (Crypto.CryptoException | IllegalArgumentException exception) {
            throw new IOException("Eine gesicherte Aufgabe ist nicht lesbar (" + path + ").");
        }
    }

    private List<Task> teacherTasks() throws IOException {
        var tasks = new ArrayList<Task>();
        try {
            for (ClassStore.Entry entry : store.list("private")) {
                if (!entry.name().endsWith(".enc")) continue;
                Optional<ClassStore.Stored> stored = store.read(entry.path());
                if (stored.isEmpty()) continue;
                try {
                    Task task = openPrivate(stored.get(), entry.path());
                    tasks.add(task);
                    Path local = cache.resolve("tasks-full").resolve(segment(task.id()) + ".properties");
                    Files.createDirectories(local.getParent());
                    Files.writeString(local, task.toText(), StandardCharsets.UTF_8);
                } catch (IOException unreadable) {
                    // beschädigte Datei überspringen
                }
            }
        } catch (StoreException exception) {
            if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
            tasks.clear();
            Path dir = cache.resolve("tasks-full");
            if (Files.isDirectory(dir)) {
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path file : files.sorted().toList()) {
                        try {
                            tasks.add(Task.fromText(Files.readString(file, StandardCharsets.UTF_8)));
                        } catch (IllegalArgumentException ignored) {
                            // überspringen
                        }
                    }
                }
            }
        }
        tasks.sort(Comparator.comparing(Task::title, String.CASE_INSENSITIVE_ORDER));
        return tasks;
    }

    // ---- Aufgaben: Schüler ----

    private List<Task> studentTasks() throws IOException {
        Path dir = cache.resolve("tasks");
        var tasks = new ArrayList<Task>();
        try {
            var keep = new ArrayList<String>();
            for (ClassStore.Entry entry : store.list("tasks")) {
                if (!entry.name().endsWith(".catask")) continue;
                String seg = entry.name().substring(0, entry.name().length() - ".catask".length());
                Optional<Task> task = fetchVisible(seg, dir);
                if (task.isPresent()) {
                    tasks.add(task.get());
                    keep.add(seg + ".catask");
                }
            }
            if (Files.isDirectory(dir)) {
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path file : files.toList()) {
                        if (!keep.contains(file.getFileName().toString())) Files.deleteIfExists(file);
                    }
                }
            }
        } catch (StoreException exception) {
            if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
            tasks.clear();
            if (Files.isDirectory(dir)) {
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path file : files.sorted().toList()) {
                        try {
                            tasks.add(Packages.readTask(file));
                        } catch (IOException ignored) {
                            // überspringen
                        }
                    }
                }
            }
        }
        tasks.sort(Comparator.comparing(Task::title, String.CASE_INSENSITIVE_ORDER));
        return tasks;
    }

    /** Liest eine veröffentlichte Aufgabe, wenn sie diesem Schüler zugewiesen ist, und legt sie im Cache ab. */
    private Optional<Task> fetchVisible(String seg, Path cacheDir) throws IOException {
        Optional<ClassStore.Stored> assign = store.read("tasks/" + seg + ".assign.json");
        if (assign.isEmpty() || !Assignment.parse(assign.get().data()).includes(session.user())) return Optional.empty();
        Optional<ClassStore.Stored> stored = store.read("tasks/" + seg + ".catask");
        if (stored.isEmpty()) return Optional.empty();
        Task task;
        try {
            task = readPackage(stored.get().data());
        } catch (IOException | IllegalArgumentException exception) {
            return Optional.empty(); // beschädigtes Paket überspringen
        }
        Files.createDirectories(cacheDir);
        Files.write(cacheDir.resolve(seg + ".catask"), stored.get().data());
        return Optional.of(task);
    }

    @Override
    public List<Task> tasks() throws IOException {
        return session.role() == Role.LEHRER ? teacherTasks() : studentTasks();
    }

    @Override
    public Optional<Task> task(String id) throws IOException {
        if (session.role() == Role.LEHRER) {
            String path = privateFile(id);
            try {
                Optional<ClassStore.Stored> stored = store.read(path);
                if (stored.isPresent()) return Optional.of(openPrivate(stored.get(), path));
            } catch (StoreException exception) {
                if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
                Path local = cache.resolve("tasks-full").resolve(segment(id) + ".properties");
                if (Files.isRegularFile(local)) return Optional.of(Task.fromText(Files.readString(local, StandardCharsets.UTF_8)));
            }
            return Optional.empty();
        }
        try {
            return fetchVisible(segment(id), cache.resolve("tasks"));
        } catch (StoreException exception) {
            if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
            Path file = cache.resolve("tasks").resolve(segment(id) + ".catask");
            return Files.isRegularFile(file) ? Optional.of(Packages.readTask(file)) : Optional.empty();
        }
    }

    /** Zwischengespeichertes .catask-Paket einer Aufgabe (Schüler), z. B. zum Öffnen wie eine importierte Aufgabe. */
    public Optional<Path> cachedPackage(String taskId) {
        Path file = cache.resolve("tasks").resolve(segment(taskId) + ".catask");
        return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
    }

    // ---- Abgaben ----

    private static String stamp() {
        return STAMP.format(Instant.now());
    }

    private byte[] sealSubmission(Submission submission, String path) throws IOException {
        String text = submission.toText();
        byte[] signature = Crypto.sign(session.keys().sign().getPrivate(), submissionSigned(submission, text));
        var payload = new LinkedHashMap<String, Object>();
        payload.put("submission", text);
        payload.put("user", session.user());
        payload.put("sig", Crypto.b64(signature));
        try {
            return Crypto.seal(session.info().encPub(), aad(path), Crypto.utf8(Json.write(payload)));
        } catch (Crypto.CryptoException exception) {
            throw new IOException("Verschlüsselung der Abgabe fehlgeschlagen.");
        }
    }

    private static byte[] submissionSigned(Submission submission, String text) {
        return Crypto.utf8("ca-submission-v1\n" + submission.taskId() + "\n" + submission.student() + "\n"
                + submission.submittedAt() + "\n" + Crypto.b64(Crypto.sha256(Crypto.utf8(text))));
    }

    @Override
    public void saveSubmission(Submission submission) throws IOException {
        submit(submission);
    }

    /**
     * Sendet eine Abgabe verschlüsselt und signiert. Ohne Internet wird sie in die Warteschlange gelegt
     * (bereits verschlüsselt) und beim nächsten {@link #flushQueue()} gesendet.
     */
    public SubmitResult submit(Submission given) throws IOException {
        requireStudent();
        if (given.source().getBytes(StandardCharsets.UTF_8).length > MAX_SOURCE_BYTES) {
            throw new IOException("Die Abgabe ist zu groß (höchstens 1 MB Quelltext).");
        }
        String at = given.submittedAt().isBlank() ? Instant.now().toString() : given.submittedAt();
        Submission submission = new Submission(given.taskId(), session.user(), given.fileName(), given.source(), at);
        String dir = "submissions/" + segment(submission.taskId()) + "/" + session.user();
        Files.createDirectories(cache.resolve("submitted"));
        Files.writeString(cache.resolve("submitted").resolve(segment(submission.taskId()) + ".casub"),
                submission.toText(), StandardCharsets.UTF_8);
        String time = stamp();
        for (int attempt = 1; ; attempt++) {
            String path = dir + "/" + time + (attempt > 1 ? "-" + attempt : "") + ".casub.enc";
            byte[] sealed = sealSubmission(submission, path);
            try {
                store.write(path, sealed, "CodeAtlas: Abgabe", null);
                return SubmitResult.SENT;
            } catch (ConflictException exists) {
                if (attempt >= 20) throw exists;
            } catch (StoreException exception) {
                if (exception.kind() != StoreException.Kind.OFFLINE) throw exception;
                enqueue(path, sealed);
                return SubmitResult.QUEUED;
            }
        }
    }

    private void enqueue(String path, byte[] sealed) throws IOException {
        Path outbox = cache.resolve("outbox");
        Files.createDirectories(outbox);
        var entry = new LinkedHashMap<String, Object>();
        entry.put("path", path);
        entry.put("data", Crypto.b64(sealed));
        Files.writeString(outbox.resolve(stamp() + "-" + Long.toHexString(System.nanoTime()) + ".json"),
                Json.write(entry), StandardCharsets.UTF_8);
    }

    private List<Path> queued() throws IOException {
        Path outbox = cache.resolve("outbox");
        if (!Files.isDirectory(outbox)) return List.of();
        try (Stream<Path> files = Files.list(outbox)) {
            return files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        }
    }

    /** Anzahl der noch nicht gesendeten Abgaben. */
    public int pendingCount() throws IOException {
        return queued().size();
    }

    /**
     * Sendet wartende Abgaben. Gibt die Zahl der gesendeten zurück; bei fehlendem Internet bleibt der Rest liegen
     * (kein Fehler), andere Fehler werden nach dem Versuch gemeldet.
     */
    public int flushQueue() throws IOException {
        requireStudent();
        int sent = 0;
        for (Path file : queued()) {
            try {
                Map<String, Object> entry = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
                store.write(Json.str(entry, "path"), Crypto.unb64(Json.str(entry, "data")), "CodeAtlas: Abgabe", null);
                Files.deleteIfExists(file);
                sent++;
            } catch (ConflictException exists) {
                Files.deleteIfExists(file); // gibt es schon (früher gesendet)
            } catch (StoreException exception) {
                if (exception.kind() == StoreException.Kind.OFFLINE) return sent;
                throw exception;
            } catch (IllegalArgumentException | Crypto.CryptoException broken) {
                Files.deleteIfExists(file);
            }
        }
        return sent;
    }

    private AccountFile account(String user) throws IOException {
        AccountFile cached = accountCache.get(user);
        if (cached != null) return cached;
        Optional<AccountFile> found = user.matches("[a-z0-9][a-z0-9._-]{1,31}") ? AccountFile.read(store, user) : Optional.empty();
        if (found.isPresent()) accountCache.put(user, found.get());
        return found.orElse(null);
    }

    private Received open(String taskId, String user, ClassStore.Entry entry) throws IOException {
        String time = entry.name().replace(".casub.enc", "");
        Optional<ClassStore.Stored> stored = store.read(entry.path());
        if (stored.isEmpty()) return new Received(taskId, user, time, Status.UNREADABLE, "Datei fehlt.", null);
        try {
            byte[] plain = Crypto.open(session.keys().enc(), aad(entry.path()), stored.get().data());
            Map<String, Object> payload = Json.parseObject(new String(plain, StandardCharsets.UTF_8));
            Submission submission = Submission.fromText(Json.str(payload, "submission"));
            AccountFile account = account(user);
            if (account == null || !account.signatureValid(session.info())) {
                return new Received(taskId, user, time, Status.SIGNATURE_INVALID,
                        "Das Konto \"" + user + "\" gibt es nicht (mehr) oder wurde verändert.", submission);
            }
            if (!submission.student().equals(user) || !Json.str(payload, "user").equals(user)) {
                return new Received(taskId, user, time, Status.SIGNATURE_INVALID,
                        "Name in der Abgabe und im Ablageort stimmen nicht überein.", submission);
            }
            byte[] signature = Crypto.unb64(Json.str(payload, "sig"));
            if (!Crypto.verify(account.signPub, submissionSigned(submission, Json.str(payload, "submission")), signature)) {
                return new Received(taskId, user, time, Status.SIGNATURE_INVALID,
                        "Die Signatur stimmt nicht: Die Abgabe stammt nicht von \"" + user + "\" oder wurde verändert.", submission);
            }
            return new Received(taskId, user, time, Status.OK, "", submission);
        } catch (Crypto.CryptoException | IllegalArgumentException exception) {
            return new Received(taskId, user, time, Status.UNREADABLE,
                    "Nicht entschlüsselbar: beschädigt oder manipuliert.", null);
        }
    }

    private List<String> usersWithSubmissions(String taskId) throws IOException {
        var users = new ArrayList<String>();
        for (ClassStore.Entry entry : store.list("submissions/" + segment(taskId))) {
            if (entry.directory()) users.add(entry.name());
        }
        return users;
    }

    private List<ClassStore.Entry> versions(String taskId, String user) throws IOException {
        var files = new ArrayList<>(store.list("submissions/" + segment(taskId) + "/" + user).stream()
                .filter(entry -> !entry.directory() && entry.name().endsWith(".casub.enc")).toList());
        files.sort(Comparator.comparing(ClassStore.Entry::name));
        return files;
    }

    /** Alle Versionen einer Abgabe, neueste zuerst (Lehrkraft). */
    public List<Received> history(String taskId, String user) throws IOException {
        requireTeacher();
        var result = new ArrayList<Received>();
        for (ClassStore.Entry entry : versions(taskId, user)) result.add(open(taskId, user, entry));
        java.util.Collections.reverse(result);
        return result;
    }

    /** Je Person die neueste Abgabe mit Prüfstatus (Lehrkraft), nach Benutzername sortiert. */
    public List<Received> received(String taskId) throws IOException {
        requireTeacher();
        var result = new ArrayList<Received>();
        for (String user : usersWithSubmissions(taskId)) {
            List<ClassStore.Entry> files = versions(taskId, user);
            if (!files.isEmpty()) result.add(open(taskId, user, files.get(files.size() - 1)));
        }
        result.sort(Comparator.comparing(Received::user));
        return result;
    }

    /** Neueste, geprüfte Abgaben (Status OK) je Person; fehlerhafte siehe {@link #received}. */
    @Override
    public List<Submission> submissions(String taskId) throws IOException {
        if (session.role() == Role.SCHUELER) return submission(taskId, session.user()).map(List::of).orElse(List.of());
        return received(taskId).stream().filter(item -> item.status() == Status.OK).map(Received::submission).toList();
    }

    /** Lehrkraft: neueste Abgabe (jede lesbare, auch mit ungültiger Signatur nicht; nur OK). Schüler: die eigene lokale Kopie. */
    @Override
    public Optional<Submission> submission(String taskId, String student) throws IOException {
        if (session.role() == Role.SCHUELER) {
            Path file = cache.resolve("submitted").resolve(segment(taskId) + ".casub");
            if (!student.equals(session.user()) || !Files.isRegularFile(file)) return Optional.empty();
            return Optional.of(Submission.fromText(Files.readString(file, StandardCharsets.UTF_8)));
        }
        if (!student.matches("[a-z0-9][a-z0-9._-]{1,31}")) return Optional.empty();
        List<ClassStore.Entry> files = versions(taskId, student);
        if (files.isEmpty()) return Optional.empty();
        Received last = open(taskId, student, files.get(files.size() - 1));
        return last.status() == Status.OK ? Optional.of(last.submission()) : Optional.empty();
    }

    // ---- Rückmeldungen ----

    private static String feedbackFile(String taskId, String user) {
        return "feedback/" + segment(taskId) + "/" + user + ".enc";
    }

    /** Lehrkraft: verschlüsselt an Schüler und Lehrkraft, signiert. Der Schüler wird über {@link Feedback#student()} (Benutzername) bestimmt. */
    @Override
    public void saveFeedback(Feedback feedback) throws IOException {
        requireTeacher();
        AccountFile account = account(feedback.student());
        if (account == null || !account.signatureValid(session.info())) {
            throw new IOException("Das Konto \"" + feedback.student() + "\" gibt es nicht.");
        }
        String path = feedbackFile(feedback.taskId(), feedback.student());
        String text = feedback.toText();
        var payload = new LinkedHashMap<String, Object>();
        payload.put("feedback", text);
        payload.put("sig", Crypto.b64(Crypto.sign(session.keys().sign().getPrivate(), feedbackSigned(feedback, text))));
        byte[] plain = Crypto.utf8(Json.write(payload));
        try {
            var file = new LinkedHashMap<String, Object>();
            file.put("student", Crypto.b64(Crypto.seal(account.encPub, aad(path), plain)));
            file.put("teacher", Crypto.b64(Crypto.seal(session.info().encPub(), aad(path), plain)));
            store.write(path, Crypto.utf8(Json.write(file)), "CodeAtlas: Rückmeldung", ClassStore.ANY);
        } catch (Crypto.CryptoException exception) {
            throw new IOException("Verschlüsselung der Rückmeldung fehlgeschlagen.");
        }
    }

    private static byte[] feedbackSigned(Feedback feedback, String text) {
        return Crypto.utf8("ca-feedback-v1\n" + feedback.taskId() + "\n" + feedback.student() + "\n"
                + Crypto.b64(Crypto.sha256(Crypto.utf8(text))));
    }

    private Optional<Feedback> readFeedback(String taskId, String user) throws IOException {
        String path = feedbackFile(taskId, user);
        Optional<ClassStore.Stored> stored = store.read(path);
        if (stored.isEmpty()) return Optional.empty();
        try {
            Map<String, Object> file = Json.parseObject(new String(stored.get().data(), StandardCharsets.UTF_8));
            boolean teacher = session.role() == Role.LEHRER;
            byte[] part = Crypto.unb64(Json.str(file, teacher ? "teacher" : "student"));
            byte[] plain = Crypto.open(session.keys().enc(), aad(path), part);
            Map<String, Object> payload = Json.parseObject(new String(plain, StandardCharsets.UTF_8));
            Feedback feedback = Feedback.fromText(Json.str(payload, "feedback"));
            if (!feedback.student().equals(user)) throw new IOException("Die Rückmeldung gehört nicht zu diesem Konto.");
            if (!Crypto.verify(session.info().signPub(), feedbackSigned(feedback, Json.str(payload, "feedback")),
                    Crypto.unb64(Json.str(payload, "sig")))) {
                throw new IOException("Die Rückmeldung ist nicht von der Lehrkraft signiert (verändert?).");
            }
            return Optional.of(feedback);
        } catch (Crypto.CryptoException | IllegalArgumentException exception) {
            throw new IOException("Die Rückmeldung ist nicht lesbar (beschädigt oder nicht für dich bestimmt).");
        }
    }

    /** Schüler: nur die eigene Rückmeldung; Lehrkraft: jede. */
    @Override
    public Optional<Feedback> feedback(String taskId, String student) throws IOException {
        if (session.role() == Role.SCHUELER && !student.equals(session.user())) return Optional.empty();
        if (!student.matches("[a-z0-9][a-z0-9._-]{1,31}")) return Optional.empty();
        return readFeedback(taskId, student);
    }

    @Override
    public List<Feedback> feedbacks(String taskId) throws IOException {
        var result = new ArrayList<Feedback>();
        if (session.role() == Role.SCHUELER) {
            readFeedback(taskId, session.user()).ifPresent(result::add);
            return result;
        }
        for (ClassStore.Entry entry : store.list("feedback/" + segment(taskId))) {
            if (entry.directory() || !entry.name().endsWith(".enc")) continue;
            try {
                readFeedback(taskId, entry.name().substring(0, entry.name().length() - 4)).ifPresent(result::add);
            } catch (IOException unreadable) {
                // überspringen
            }
        }
        return result;
    }

    /** Anzeigename zu einem Benutzernamen (sonst der Benutzername selbst). */
    public String displayName(String user) {
        try {
            AccountFile account = account(user);
            if (account == null) return user;
            String name = session.role() == Role.LEHRER ? account.nameFor(session.keys())
                    : user.equals(session.user()) ? session.displayName() : "";
            return name.isEmpty() ? user : name;
        } catch (IOException exception) {
            return user;
        }
    }
}
