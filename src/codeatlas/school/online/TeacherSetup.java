package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Einrichtung einer Klasse durch die Lehrkraft. Ablauf: {@link #check} (Token und Repository prüfen), optional
 * {@link #createRepo}, dann {@link #initialize} (Struktur, Schlüssel, Klassencode).
 */
public final class TeacherSetup {
    private TeacherSetup() {}

    /** Ergebnis der Prüfung: GitHub-Login des Tokens, ob das Repository privat und beschreibbar ist. */
    public record TokenCheck(String login, boolean repoPrivate, boolean canWrite, boolean alreadyInitialized) {}

    /**
     * Prüft Token und Repository.
     *
     * @throws StoreException AUTH (Token ungültig), NOT_FOUND (Repository nicht gefunden / kein Zugriff), OFFLINE ...
     */
    public static TokenCheck check(String apiBase, String owner, String repo, String token) throws IOException {
        ClassAccess.parse(new ClassAccess(owner, repo, token, "x".repeat(16)).encode()); // validiert Eingaben
        var api = new GitHubStore(apiBase, owner, repo, token);
        Map<String, Object> user = api.api("GET", "/user", null, "Prüfen des Tokens");
        Map<String, Object> repository = api.api("GET", "/repos/" + owner + "/" + repo, null, "Prüfen des Repositorys");
        boolean write = !(repository.get("permissions") instanceof Map<?, ?> permissions) || Boolean.TRUE.equals(permissions.get("push"));
        boolean initialized = api.exists(ClassInfo.PATH);
        return new TokenCheck(Json.str(user, "login"), Json.bool(repository, "private"), write, initialized);
    }

    /**
     * Legt ein privates Repository an (nur auf ausdrücklichen Wunsch). Braucht ein Token mit der Berechtigung,
     * Repositories zu erstellen (klassisches Token mit "repo" oder fine-grained mit "Administration").
     * Dieses Admin-Token wird nicht gespeichert; für die Klasse wird danach ein eng begrenztes Token erzeugt.
     *
     * @return "besitzer/repo"
     */
    public static String createRepo(String apiBase, String adminToken, String repoName, String description) throws IOException {
        if (repoName == null || !repoName.matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("Der Repository-Name darf nur Buchstaben, Ziffern, . _ - enthalten.");
        }
        var api = new GitHubStore(apiBase, "-", "-", adminToken);
        var body = new LinkedHashMap<String, Object>();
        body.put("name", repoName);
        body.put("description", description == null ? "CodeAtlas Schulmodus" : description);
        body.put("private", true);
        body.put("auto_init", true);
        Map<String, Object> created = api.api("POST", "/user/repos", Json.write(body), "Anlegen des Repositorys");
        String full = Json.str(created, "full_name");
        if (full.isEmpty()) throw new StoreException(StoreException.Kind.OTHER, "GitHub hat das Repository nicht bestätigt.");
        return full;
    }

    /**
     * Richtet das Repository ein: Schlüsselpaar der Lehrkraft erzeugen (privater Teil passwortgeschützt unter
     * ~/.codeatlas/school/keys/), Ordner und class.json anlegen. Gibt den Klassencode-Zugang zurück
     * ({@code access.encode()} an die Klasse geben).
     *
     * @throws IllegalArgumentException Repository öffentlich, nicht beschreibbar, schon eingerichtet oder Passwort zu kurz
     */
    public static ClassAccess initialize(String apiBase, String owner, String repo, String token, String className,
                                         String teacherPassword) throws IOException {
        if (teacherPassword == null || teacherPassword.length() < Security.MIN_PASSWORD) {
            throw new IllegalArgumentException("Das Lehrkraft-Passwort muss mindestens " + Security.MIN_PASSWORD + " Zeichen lang sein.");
        }
        TokenCheck check = check(apiBase, owner, repo, token);
        if (!check.repoPrivate()) {
            throw new IllegalArgumentException("Das Repository ist öffentlich. Bitte in GitHub auf \"privat\" stellen, "
                    + "bevor Schülerdaten dort liegen.");
        }
        if (!check.canWrite()) {
            throw new IllegalArgumentException("Das Token darf in diesem Repository nicht schreiben (Contents: Read and write).");
        }
        if (check.alreadyInitialized()) {
            throw new IllegalArgumentException("Dieses Repository ist schon eingerichtet. Zum Weiterarbeiten den Klassencode "
                    + "und die Schlüsseldatei der Lehrkraft verwenden.");
        }
        Crypto.Keys keys = Crypto.Keys.generate();
        ClassInfo info = ClassInfo.create(className == null || className.isBlank() ? "Klasse" : className.strip(), keys);
        ClassAccess access = new ClassAccess(owner, repo, token, info.fingerprint()).withApiBase(apiBase);
        TeacherKeys.save(TeacherKeys.file(access.repoName()), keys, info.fingerprint(), teacherPassword);
        ClassStore store = access.openStore();
        byte[] placeholder = "Platzhalter, damit GitHub den Ordner anzeigt.\n".getBytes(StandardCharsets.UTF_8);
        for (String dir : new String[]{"accounts", "tasks", "submissions", "feedback", "private"}) {
            store.write(dir + "/.gitkeep", placeholder, "CodeAtlas: Ordner", ClassStore.ANY);
        }
        store.write(ClassInfo.PATH, info.toBytes(), "CodeAtlas: Klasse eingerichtet", null);
        return access;
    }

    /** Ergebnis von {@link #checkStore}: erreichbar und beschreibbar, schon eingerichtet. */
    public record StoreCheck(boolean writable, boolean alreadyInitialized) {}

    /**
     * Prüft einen Ordner- oder WebDAV-Speicher: Auflisten, Probedatei schreiben und wieder löschen.
     *
     * @throws StoreException AUTH (App-Passwort falsch), NOT_FOUND, OFFLINE …
     */
    public static StoreCheck checkStore(ClassAccess target) throws IOException {
        if (target.kind() == ClassAccess.Kind.GITHUB) {
            TokenCheck check = check(target.apiBase(), target.owner(), target.repo(), target.token());
            return new StoreCheck(check.canWrite(), check.alreadyInitialized());
        }
        if (target.kind() == ClassAccess.Kind.FOLDER) {
            Path dir = Path.of(target.location());
            if (!Files.isDirectory(dir)) throw new StoreException(StoreException.Kind.NOT_FOUND, "Den Ordner gibt es nicht: " + dir);
        }
        ClassStore store = target.openStore();
        store.list("");
        String probe = "codeatlas-probe-" + Long.toHexString(System.nanoTime()) + ".txt";
        store.write(probe, Crypto.utf8("Probe"), "CodeAtlas: Probe", ClassStore.ANY);
        store.delete(probe, "CodeAtlas: Probe", ClassStore.ANY);
        return new StoreCheck(true, store.exists(ClassInfo.PATH));
    }

    /**
     * Richtet einen Ordner- oder WebDAV-Speicher ein (wie {@link #initialize} für GitHub). {@code target} trägt
     * noch den Platzhalter-Fingerprint ({@link ClassAccess#NO_FINGERPRINT}); zurück kommt der fertige Zugang.
     */
    public static ClassAccess initialize(ClassAccess target, String className, String teacherPassword) throws IOException {
        if (target.kind() == ClassAccess.Kind.GITHUB) {
            return initialize(target.apiBase(), target.owner(), target.repo(), target.token(), className, teacherPassword);
        }
        if (teacherPassword == null || teacherPassword.length() < Security.MIN_PASSWORD) {
            throw new IllegalArgumentException("Das Lehrkraft-Passwort muss mindestens " + Security.MIN_PASSWORD + " Zeichen lang sein.");
        }
        StoreCheck check = checkStore(target);
        if (check.alreadyInitialized()) {
            throw new IllegalArgumentException("Dieser Speicherort ist schon eingerichtet. Zum Weiterarbeiten den Klassencode "
                    + "und die Schlüsseldatei der Lehrkraft verwenden.");
        }
        Crypto.Keys keys = Crypto.Keys.generate();
        ClassInfo info = ClassInfo.create(className == null || className.isBlank() ? "Klasse" : className.strip(), keys);
        ClassAccess access = target.withFingerprint(info.fingerprint());
        TeacherKeys.save(TeacherKeys.file(access.repoName()), keys, info.fingerprint(), teacherPassword);
        access.openStore().write(ClassInfo.PATH, info.toBytes(), "CodeAtlas: Klasse eingerichtet", null);
        return access;
    }

    /** Die lokale Schlüsseldatei der Lehrkraft für diese Klasse (zum Sichern oder Kopieren auf einen zweiten Rechner). */
    public static Path keyFile(ClassAccess access) {
        return TeacherKeys.file(access.repoName());
    }

    public static void exportKeyFile(ClassAccess access, Path target) throws IOException {
        Path source = keyFile(access);
        if (!Files.isRegularFile(source)) throw new IOException("Auf diesem Rechner gibt es keinen Lehrkraft-Schlüssel für " + access.repoName() + ".");
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Kopiert eine gesicherte Schlüsseldatei an die richtige Stelle (Passwort bleibt dasselbe). */
    public static void importKeyFile(ClassAccess access, Path source) throws IOException {
        try {
            Map<String, Object> map = Json.parseObject(Files.readString(source, StandardCharsets.UTF_8));
            if (!access.fingerprint().equals(Json.str(map, "fingerprint"))) {
                throw new IOException("Die Schlüsseldatei gehört zu einer anderen Klasse.");
            }
        } catch (IllegalArgumentException exception) {
            throw new IOException("Das ist keine Schlüsseldatei der Lehrkraft.");
        }
        Path target = keyFile(access);
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }
}
