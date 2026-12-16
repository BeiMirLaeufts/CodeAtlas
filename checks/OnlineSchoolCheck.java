package codeatlas.school.online;

import codeatlas.school.Feedback;
import codeatlas.school.Packages;
import codeatlas.school.Profile;
import codeatlas.school.Role;
import codeatlas.school.Submission;
import codeatlas.school.Task;
import codeatlas.school.TestRunner;
import codeatlas.school.TestSpec;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipInputStream;

/**
 * Abnahmetest des Online-Schulmodus ohne Internet: ein Mock der GitHub-Contents-API auf localhost, dazu der komplette
 * Ablauf Lehrkraft richtet ein, legt Konten an, veröffentlicht, Schüler geben ab, Lehrkraft wertet aus und gibt
 * Rückmeldung, plus Negativfälle.
 */
public class OnlineSchoolCheck {
    private static final String TOKEN = "github_pat_TESTTOKEN_1234567890abcdef";
    private static final String SECRET_VALUE = "GEHEIMWERT-4711";
    private static final String TEACHER_PW = "Lehrer-Passwort-123";
    private static final String CORRECT = """
            import java.util.Scanner;
            public class Main {
                public static void main(String[] args) {
                    Scanner in = new Scanner(System.in);
                    int a = in.nextInt();
                    int b = in.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    // ------------------------------------------------------------------ Mock

    /** GitHub-Contents-API im Speicher. */
    public static final class MockGitHub {
        public final Map<String, byte[]> files = new TreeMap<>();
        public final Map<String, String> shas = new java.util.HashMap<>();
        final AtomicInteger conflictNext = new AtomicInteger();
        volatile boolean rateLimit;
        public volatile boolean publicRepo;
        volatile boolean readOnly;
        public volatile String validToken = TOKEN;
        /** Künstliche Antwortverzögerung je Anfrage (für Tests, ob die Oberfläche währenddessen reagiert). */
        public volatile int delayMs;
        public final AtomicInteger requests = new AtomicInteger();
        final List<String> commits = new ArrayList<>();
        private HttpServer server;
        int port;

        public void start() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            server.createContext("/", this::handle);
            server.start();
            port = server.getAddress().getPort();
        }

        public void stop() {
            server.stop(0);
        }

        public String url() {
            return "http://127.0.0.1:" + port;
        }

        public static String gitSha(byte[] data) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-1");
                digest.update(("blob " + data.length + "\0").getBytes(StandardCharsets.UTF_8));
                return HexFormat.of().formatHex(digest.digest(data));
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }

        private void reply(HttpExchange exchange, int status, String body) throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) exchange.getResponseBody().write(bytes);
            exchange.close();
        }

        private static String esc(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"");
        }

        private synchronized void handle(HttpExchange exchange) throws IOException {
            requests.incrementAndGet();
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !auth.equals("Bearer " + validToken)) {
                reply(exchange, 401, "{\"message\":\"Bad credentials\"}");
                return;
            }
            if (rateLimit) {
                exchange.getResponseHeaders().set("x-ratelimit-remaining", "0");
                exchange.getResponseHeaders().set("x-ratelimit-reset", String.valueOf(System.currentTimeMillis() / 1000 + 600));
                reply(exchange, 403, "{\"message\":\"API rate limit exceeded\"}");
                return;
            }
            byte[] request = exchange.getRequestBody().readAllBytes();
            String body = new String(request, StandardCharsets.UTF_8);
            if (path.equals("/user") && method.equals("GET")) {
                reply(exchange, 200, "{\"login\":\"lehrerin\"}");
            } else if (path.equals("/user/repos") && method.equals("POST")) {
                if (!body.contains("\"private\": true")) {
                    reply(exchange, 422, "{\"message\":\"muss privat sein\"}");
                    return;
                }
                reply(exchange, 201, "{\"full_name\":\"lehrerin/klasse-neu\"}");
            } else if (path.equals("/repos/lehrerin/klasse10a") && method.equals("GET")) {
                reply(exchange, 200, "{\"full_name\":\"lehrerin/klasse10a\",\"private\":" + !publicRepo
                        + ",\"permissions\":{\"push\":" + !readOnly + "}}");
            } else if (path.startsWith("/repos/lehrerin/klasse10a/git/blobs/")) {
                byte[] data = files.get(shas.entrySet().stream().filter(e -> e.getValue().equals(path.substring(path.lastIndexOf('/') + 1)))
                        .map(Map.Entry::getKey).findFirst().orElse(""));
                if (data == null) reply(exchange, 404, "{\"message\":\"Not Found\"}");
                else reply(exchange, 200, "{\"content\":\"" + Base64.getEncoder().encodeToString(data) + "\",\"encoding\":\"base64\"}");
            } else if (path.startsWith("/repos/lehrerin/klasse10a/contents")) {
                contents(exchange, method, path.substring("/repos/lehrerin/klasse10a/contents".length()), body);
            } else {
                reply(exchange, 404, "{\"message\":\"Not Found\"}");
            }
        }

        private void contents(HttpExchange exchange, String method, String raw, String body) throws IOException {
            String path = java.net.URLDecoder.decode(raw.startsWith("/") ? raw.substring(1) : raw, StandardCharsets.UTF_8);
            if (method.equals("GET")) {
                byte[] data = files.get(path);
                if (data != null) {
                    String content = data.length > 1024 * 1024 ? "" : Base64.getMimeEncoder(60, "\n".getBytes()).encodeToString(data);
                    reply(exchange, 200, "{\"type\":\"file\",\"path\":\"" + path + "\",\"sha\":\"" + shas.get(path)
                            + "\",\"size\":" + data.length + ",\"encoding\":\"" + (content.isEmpty() ? "none" : "base64")
                            + "\",\"content\":\"" + content.replace("\n", "\\n") + "\"}");
                    return;
                }
                String prefix = path.isEmpty() ? "" : path + "/";
                var items = new TreeMap<String, String>();
                for (String name : files.keySet()) {
                    if (!name.startsWith(prefix)) continue;
                    String rest = name.substring(prefix.length());
                    int slash = rest.indexOf('/');
                    if (slash < 0) items.put(rest, "{\"type\":\"file\",\"path\":\"" + name + "\",\"name\":\"" + rest + "\",\"sha\":\"" + shas.get(name) + "\"}");
                    else items.putIfAbsent(rest.substring(0, slash), "{\"type\":\"dir\",\"path\":\"" + prefix + rest.substring(0, slash)
                            + "\",\"name\":\"" + rest.substring(0, slash) + "\",\"sha\":\"tree\"}");
                }
                if (items.isEmpty()) reply(exchange, 404, "{\"message\":\"Not Found\"}");
                else reply(exchange, 200, "[" + String.join(",", items.values()) + "]");
            } else if (method.equals("PUT")) {
                if (readOnly) {
                    reply(exchange, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
                    return;
                }
                Map<String, Object> json = Json.parseObject(body);
                String sha = Json.str(json, "sha");
                if (conflictNext.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                    reply(exchange, 409, "{\"message\":\"" + path + " does not match " + "abc\"}");
                    return;
                }
                boolean exists = files.containsKey(path);
                if (exists && sha.isEmpty()) {
                    reply(exchange, 422, "{\"message\":\"Invalid request.\\n\\n\\\"sha\\\" wasn't supplied.\"}");
                    return;
                }
                if (exists && !sha.equals(shas.get(path))) {
                    reply(exchange, 409, "{\"message\":\"" + path + " does not match " + shas.get(path) + "\"}");
                    return;
                }
                if (!exists && !sha.isEmpty()) {
                    reply(exchange, 404, "{\"message\":\"Not Found\"}");
                    return;
                }
                byte[] data = Base64.getDecoder().decode(Json.str(json, "content"));
                files.put(path, data);
                shas.put(path, gitSha(data));
                commits.add("PUT " + path + " | " + Json.str(json, "message"));
                reply(exchange, exists ? 200 : 201, "{\"content\":{\"sha\":\"" + shas.get(path) + "\"}}");
            } else if (method.equals("DELETE")) {
                Map<String, Object> json = Json.parseObject(body);
                if (!files.containsKey(path)) {
                    reply(exchange, 404, "{\"message\":\"Not Found\"}");
                    return;
                }
                if (!Json.str(json, "sha").equals(shas.get(path))) {
                    reply(exchange, 409, "{\"message\":\"sha mismatch\"}");
                    return;
                }
                files.remove(path);
                shas.remove(path);
                commits.add("DELETE " + path);
                reply(exchange, 200, "{}");
            } else {
                reply(exchange, 405, "{}");
            }
        }

        /** Alle Dateien des Repositorys als lesbarer Text, auch ZIP-Inhalte entpackt, plus Pfade und Commit-Texte. */
        public String everything() throws IOException {
            var all = new StringBuilder();
            for (var entry : files.entrySet()) {
                all.append(entry.getKey()).append('\n').append(new String(entry.getValue(), StandardCharsets.ISO_8859_1)).append('\n');
                all.append(new String(entry.getValue(), StandardCharsets.UTF_8)).append('\n');
                try (var zip = new ZipInputStream(new java.io.ByteArrayInputStream(entry.getValue()))) {
                    while (zip.getNextEntry() != null) all.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
                } catch (IOException ignored) {
                    // kein ZIP
                }
            }
            for (String commit : commits) all.append(commit).append('\n');
            return all.toString();
        }
    }

    // ------------------------------------------------------------------ Hilfen

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void ok(String what) {
        System.out.println("ok  " + what);
    }

    interface Action {
        void run() throws Exception;
    }

    static <T extends Throwable> T expect(Class<T> type, String what, Action action) {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) return type.cast(thrown);
            throw new AssertionError(what + ": falscher Fehler " + thrown, thrown);
        }
        throw new AssertionError(what + ": Fehler erwartet");
    }

    static void noSecrets(String where, Throwable thrown, String... secrets) {
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            String text = String.valueOf(t.getMessage()) + t;
            for (String secret : secrets) {
                check(!text.contains(secret), where + ": Geheimnis in der Meldung: " + t);
            }
        }
    }

    static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    // ------------------------------------------------------------------ Ablauf

    public static void main(String[] args) throws Exception {
        Path home = Files.createTempDirectory("codeatlas-onlinecheck-");
        System.setProperty("codeatlas.home", home.resolve("nutzer").toString());
        Security.forTests();
        var mock = new MockGitHub();
        mock.start();
        try {
            accessCodeCheck();
            storeConformance(new FolderStore(home.resolve("folderstore")), "FolderStore");
            Security.maxFailures = 5;
            fullFlow(home, mock);
            System.out.println("OnlineSchoolCheck: alle Prüfungen bestanden");
        } finally {
            mock.stop();
            deleteTree(home);
        }
    }

    // ---- Klassencode ----

    private static void accessCodeCheck() {
        var access = new ClassAccess("lehrerin", "klasse10a", TOKEN, "AbCdEfGh12345678");
        String code = access.encode();
        check(code.startsWith("CA1-") && !code.contains(" "), "Klassencode-Format");
        ClassAccess back = ClassAccess.parse("  " + code.substring(0, 20) + "\n" + code.substring(20) + " ");
        check(back.repoName().equals("lehrerin/klasse10a") && back.fingerprint().equals("AbCdEfGh12345678")
                && back.encode().equals(code), "Klassencode Rundlauf mit Leerraum");
        check(!access.toString().contains(TOKEN) && !access.toString().contains(code), "toString verrät Token");
        String[] bad = {"", "   ", "hallo", "CA2-abc-ABCD", "CA1-", code.substring(0, code.length() - 6),
                code.substring(0, code.length() - 1) + (code.endsWith("2") ? "3" : "2"),
                code.substring(0, 10) + (code.charAt(10) == 'a' ? 'b' : 'a') + code.substring(11)};
        for (String text : bad) {
            var error = expect(IllegalArgumentException.class, "Klassencode \"" + text + "\"", () -> ClassAccess.parse(text));
            check(!error.getMessage().isBlank() && !error.getMessage().contains(TOKEN), "Meldung zum Klassencode");
        }
        ok("Klassencode: Rundlauf, Leerraum, Fehlerfälle, Token nicht in toString");
    }

    // ---- Speicher-Konformität (gilt für FolderStore und GitHubStore) ----

    static void storeConformance(ClassStore store, String name) throws Exception {
        check(store.read("a/b.txt").isEmpty() && store.list("a").isEmpty(), name + ": leer");
        String v1 = store.write("a/b.txt", "eins".getBytes(), "neu", null);
        check(new String(store.read("a/b.txt").orElseThrow().data()).equals("eins"), name + ": lesen");
        expect(ConflictException.class, name + " Neuanlage über Bestehendes", () -> store.write("a/b.txt", "x".getBytes(), "m", null));
        expect(ConflictException.class, name + " falsche Version", () -> store.write("a/b.txt", "x".getBytes(), "m", "falsch"));
        String v2 = store.write("a/b.txt", "zwei".getBytes(), "neu", v1);
        check(!v1.equals(v2), name + ": Version ändert sich");
        store.write("a/b.txt", "drei".getBytes(), "any", ClassStore.ANY);
        store.write("a/sub/c.txt", "c".getBytes(), "m", null);
        var names = store.list("a").stream().map(e -> e.name() + (e.directory() ? "/" : "")).sorted().toList();
        check(names.equals(List.of("b.txt", "sub/")), name + ": Liste " + names);
        check(store.listFiles("a").size() == 2 && store.exists("a/sub/c.txt"), name + ": rekursiv");
        store.update("a/b.txt", "update", current -> java.util.Optional.of((new String(current.orElseThrow()) + "+").getBytes()));
        check(new String(store.read("a/b.txt").orElseThrow().data()).equals("drei+"), name + ": update");
        expect(StoreException.class, name + " Pfad ..", () -> store.read("a/../b"));
        store.delete("a/b.txt", "weg", ClassStore.ANY);
        store.delete("a/b.txt", "nochmal", null);
        check(store.read("a/b.txt").isEmpty(), name + ": löschen");
        ok(name + ": Konformität (lesen, schreiben, Konflikt, Liste, update, löschen)");
    }

    // ---- Hauptablauf ----

    private static void fullFlow(Path home, MockGitHub mock) throws Exception {
        String api = mock.url();

        // --- Fehlerbilder der API
        expect(StoreException.class, "Token falsch", () -> TeacherSetup.check(api, "lehrerin", "klasse10a", "falsches-Token-XYZ"));
        StoreException auth = expect(StoreException.class, "401", () -> TeacherSetup.check(api, "lehrerin", "klasse10a", "falsches-Token-XYZ"));
        check(auth.kind() == StoreException.Kind.AUTH, "401 -> AUTH");
        noSecrets("401", auth, "falsches-Token-XYZ", TOKEN);
        StoreException missing = expect(StoreException.class, "404", () -> TeacherSetup.check(api, "lehrerin", "gibtsnicht", TOKEN));
        check(missing.kind() == StoreException.Kind.NOT_FOUND && missing.getMessage().contains("nicht gefunden"), "404 -> NOT_FOUND");
        mock.rateLimit = true;
        StoreException limited = expect(StoreException.class, "Rate-Limit", () -> TeacherSetup.check(api, "lehrerin", "klasse10a", TOKEN));
        check(limited.kind() == StoreException.Kind.RATE_LIMIT && limited.getMessage().contains("Minute"), "Rate-Limit: " + limited.getMessage());
        noSecrets("Rate-Limit", limited, TOKEN);
        mock.rateLimit = false;
        mock.publicRepo = true;
        var publicError = expect(IllegalArgumentException.class, "öffentliches Repo", () -> TeacherSetup.initialize(api, "lehrerin", "klasse10a", TOKEN, "10a", TEACHER_PW));
        check(publicError.getMessage().contains("öffentlich"), "öffentliches Repo abgelehnt");
        mock.publicRepo = false;
        mock.readOnly = true;
        expect(IllegalArgumentException.class, "Token ohne Schreibrecht", () -> TeacherSetup.initialize(api, "lehrerin", "klasse10a", TOKEN, "10a", TEACHER_PW));
        mock.readOnly = false;
        check(TeacherSetup.createRepo(api, TOKEN, "klasse-neu", "Test").equals("lehrerin/klasse-neu"), "Repo anlegen");
        check(mock.files.isEmpty(), "Vor der Einrichtung ist das Repo leer");
        ok("GitHub-Fehlerbilder (401, 404, Rate-Limit, öffentlich, nur lesbar), Repo anlegen");

        // --- Einrichtung
        var check = TeacherSetup.check(api, "lehrerin", "klasse10a", TOKEN);
        check(check.login().equals("lehrerin") && check.repoPrivate() && check.canWrite() && !check.alreadyInitialized(), "Token-Prüfung");
        ClassAccess access = TeacherSetup.initialize(api, "lehrerin", "klasse10a", TOKEN, "Klasse 10a", TEACHER_PW);
        for (String path : List.of("class.json", "accounts/.gitkeep", "tasks/.gitkeep", "submissions/.gitkeep", "feedback/.gitkeep", "private/.gitkeep")) {
            check(mock.files.containsKey(path), "Repo-Struktur: " + path);
        }
        expect(IllegalArgumentException.class, "doppelte Einrichtung", () -> TeacherSetup.initialize(api, "lehrerin", "klasse10a", TOKEN, "10a", TEACHER_PW));
        check(Files.isRegularFile(TeacherSetup.keyFile(access)), "Lehrkraft-Schlüsseldatei lokal");
        check(!Files.readString(TeacherSetup.keyFile(access)).contains("PRIVATE"), "Schlüsseldatei enthält keinen Klartext-Schlüssel");
        ClassAccess code = ClassAccess.parse(access.encode()).withApiBase(api);
        storeConformance(new GitHubStore(api, "lehrerin", "klasse10a", TOKEN), "GitHubStore");
        mock.files.keySet().removeIf(p -> p.startsWith("a/"));
        mock.shas.keySet().removeIf(p -> p.startsWith("a/"));
        ok("Einrichtung: Struktur, Schlüsseldatei, Klassencode");

        // --- Große Dateien
        ClassStore plain = code.openStore();
        byte[] big = new byte[1_500_000];
        new java.util.Random(7).nextBytes(big);
        plain.write("groß.bin", big, "groß", null);
        check(java.util.Arrays.equals(plain.read("groß.bin").orElseThrow().data(), big), "Datei über 1 MB über Blob-API");
        var tooBig = expect(StoreException.class, "zu groß", () -> plain.write("riesig.bin", new byte[6 * 1024 * 1024], "x", null));
        check(tooBig.kind() == StoreException.Kind.TOO_LARGE, "Dateigröße begrenzt");
        plain.delete("groß.bin", "weg", ClassStore.ANY);
        ok("Große Dateien: Blob-API ab 1 MB, Limit 5 MB mit klarer Meldung");

        // --- Lehrkraft meldet sich an, legt Konten an
        var wrongTeacher = expect(LoginException.class, "falsches Lehrer-Passwort", () -> Accounts.login(code, Accounts.TEACHER_USER, "falsch-falsch"));
        check(wrongTeacher.getMessage().equals(LoginException.GENERIC), "generische Meldung (Lehrkraft)");
        Session teacher = Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW);
        check(teacher.role() == Role.LEHRER && teacher.className().equals("Klasse 10a"), "Lehrkraft-Login");
        var accounts = new Accounts(teacher);
        check(Accounts.suggestUser("Anna Müller", Set.of("s01", "s03")).equals("s02"), "Vorschlag: Pseudonym statt Name");
        var anna = accounts.create("Anna Müller", "anna.mueller", null);
        check(anna.user().equals("anna.mueller") && anna.startPassword().matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}"), "Benutzername/Passwort-Format: " + anna.user() + " " + anna.startPassword());
        check(!anna.toString().contains(anna.startPassword()), "Created.toString zeigt Passwort nicht");
        var imported = accounts.importList("Name;Benutzer;Passwort\nBob Beispiel;bob\nCarla Cäsar;carla;Start-Passwort-1\n\nAnna Müller2;anna.mueller\nX;a b\n# Kommentar\nDora, Dörte\n");
        check(imported.created().size() == 3 && imported.problems().size() == 2, "Import: " + imported);
        var bob = imported.created().get(0);
        var carla = imported.created().get(1);
        check(imported.created().get(2).user().equals("s01") && imported.created().get(2).displayName().equals("Dora, Dörte"), "Name mit Komma, Pseudonym: " + imported.created().get(2).user());
        accounts.delete("s01");
        check(accounts.list().size() == 3 && accounts.list().stream().allMatch(Accounts.Info::valid), "Kontenliste");
        expect(IllegalArgumentException.class, "doppelter Benutzername", () -> accounts.create("Noch eine Anna", "anna.mueller", null));
        expect(IllegalArgumentException.class, "kurzes Passwort", () -> accounts.create("Eva", "eva", "kurz"));
        expect(IllegalArgumentException.class, "reservierter Name", () -> accounts.create("Lehrkraft", "lehrkraft", null));
        String sheet = Accounts.accessSheet(List.of(anna, bob), code);
        String csv = Accounts.accessSheetCsv(List.of(anna, bob), code);
        check(sheet.contains(anna.startPassword()) && sheet.contains("CA1-") && csv.contains("Name;Benutzername;Startpasswort;Klassencode")
                && csv.contains(bob.user()), "Zugangsblätter");
        check(Accounts.generatePassword().length() == 14 && !Accounts.generatePassword().matches(".*[01OIl].*"), "Passwort-Generator ohne Verwechslungszeichen");
        ok("Konten: anlegen, Import (Fehlerzeilen), Liste, Zugangsblatt, Generator");

        // --- Aufgabe mit versteckten Tests veröffentlichen
        var tests = List.of(
                new TestSpec("Summe 3 + 4", TestSpec.Kind.AUSGABE, "3\n4\n", "7", 2500),
                new TestSpec("versteckt", TestSpec.Kind.AUSGABE, "100 " + SECRET_VALUE.length(), String.valueOf(100 + SECRET_VALUE.length()), 2500, 2, true),
                new TestSpec("versteckt Wert", TestSpec.Kind.AUSGABE, "1 1", SECRET_VALUE, 2500, 1, true));
        Task task = new Task(null, "Summe", "Addiere zwei Zahlen.", "", "public class Main { public static void main(String[] a) {} }",
                "Main.java", "2026-12-18", tests);
        OnlineBackend teacherBackend = teacher.backend();
        teacherBackend.saveTask(task);
        String everything = mock.everything();
        check(!everything.contains(SECRET_VALUE) && !everything.contains("100 " + SECRET_VALUE.length()), "Versteckte Werte stehen im Repo im Klartext");
        check(mock.files.containsKey("tasks/" + task.id() + ".catask") && mock.files.containsKey("private/" + task.id() + ".enc")
                && mock.files.containsKey("tasks/" + task.id() + ".assign.json"), "Aufgabendateien im Repo");
        for (String secret : new String[]{anna.startPassword(), bob.startPassword(), carla.startPassword(), "Start-Passwort-1", TEACHER_PW, TOKEN}) {
            check(!everything.contains(secret), "Passwort/Token im Repo-Klartext");
        }
        Task restored = teacherBackend.tasks().get(0);
        check(restored.equals(task), "Lehrkraft erhält die vollständige Aufgabe aus dem Repo zurück (versteckte Tests)");
        ok("Aufgabe veröffentlicht; Repo-Klartext ohne versteckte Werte, Passwörter, Token; Wiederherstellung aus private/");

        // --- Schüler: Login, Passwortwechsel, Aufgaben
        var wrong = expect(LoginException.class, "falsches Passwort", () -> Accounts.login(code, "anna.mueller", "FALSCH-FALSCH"));
        var unknown = expect(LoginException.class, "unbekannter Benutzer", () -> Accounts.login(code, "niemand", "FALSCH-FALSCH"));
        check(wrong.getMessage().equals(unknown.getMessage()) && wrong.getMessage().equals(LoginException.GENERIC), "gleiche Meldung für falsch/unbekannt");
        noSecrets("Login", wrong, "FALSCH-FALSCH", anna.startPassword());
        Session annaFirst = Accounts.login(code, "anna.mueller", anna.startPassword());
        check(annaFirst.role() == Role.SCHUELER && annaFirst.mustChangePassword() && annaFirst.displayName().equals("Anna Müller"), "Schüler-Login");
        expect(IllegalArgumentException.class, "Passwort zu kurz", () -> annaFirst.changePassword(anna.startPassword(), "kurz"));
        expect(LoginException.class, "altes Passwort falsch", () -> annaFirst.changePassword("falsch-falsch", "Neues-Passwort-1"));
        annaFirst.changePassword(anna.startPassword(), "Anna-Neu-Passwort");
        check(!annaFirst.mustChangePassword(), "mustChange nach Wechsel");
        expect(LoginException.class, "altes Startpasswort", () -> Accounts.login(code, "anna.mueller", anna.startPassword()));
        Session annaSession = Accounts.login(code, "anna.mueller", "Anna-Neu-Passwort");
        check(!annaSession.mustChangePassword(), "mustChange bleibt aus");
        Session bobSession = Accounts.login(code, "bob", bob.startPassword());
        OnlineBackend annaBackend = annaSession.backend();
        OnlineBackend bobBackend = bobSession.backend();
        List<Task> annaTasks = annaBackend.tasks();
        check(annaTasks.size() == 1 && annaTasks.get(0).id().equals(task.id()), "Schüler sieht Aufgabe");
        check(annaTasks.get(0).tests().stream().filter(TestSpec::hidden).allMatch(t -> t.expected().isEmpty() && t.input().isEmpty()), "Schülerfassung ohne versteckte Werte");
        check(annaBackend.task(task.id()).isPresent() && annaBackend.cachedPackage(task.id()).isPresent(), "Aufgabe lädt, Cache-Paket da");
        teacherBackend.assign(task.id(), Assignment.only(Set.of("bob")));
        check(annaBackend.tasks().isEmpty() && bobBackend.tasks().size() == 1 && annaBackend.task(task.id()).isEmpty(), "Zuweisung nur an bob");
        teacherBackend.assign(task.id(), Assignment.everyone());
        check(annaBackend.tasks().size() == 1, "wieder an alle");
        teacherBackend.unpublish(task.id());
        check(annaBackend.tasks().isEmpty() && teacherBackend.tasks().size() == 1 && !teacherBackend.isPublished(task.id()), "Zurücknehmen");
        teacherBackend.saveTask(task);
        check(annaBackend.tasks().size() == 1, "Erneut veröffentlicht");
        ok("Schüler: Login, Passwort ändern, Aufgaben (Zuweisung, Zurücknehmen), Cache");

        // --- Abgabe, Auswertung, Rückmeldung
        String wrongSolution = "public class Main { public static void main(String[] a) { System.out.println(1); } }";
        check(annaBackend.submit(new Submission(task.id(), "irgendwer", "Main.java", wrongSolution, "")) == OnlineBackend.SubmitResult.SENT, "Abgabe 1");
        Thread.sleep(5);
        check(annaBackend.submit(new Submission(task.id(), "anna.mueller", "Main.java", CORRECT, "")) == OnlineBackend.SubmitResult.SENT, "Abgabe 2");
        bobBackend.saveSubmission(new Submission(task.id(), "bob", "Main.java", wrongSolution, ""));
        check(annaBackend.submission(task.id(), "anna.mueller").orElseThrow().source().equals(CORRECT), "Schüler: eigene Kopie");
        var received = teacherBackend.received(task.id());
        check(received.size() == 2 && received.stream().allMatch(r -> r.status() == OnlineBackend.Status.OK), "Lehrkraft erhält 2 geprüfte Abgaben: " + received);
        var annaHistory = teacherBackend.history(task.id(), "anna.mueller");
        check(annaHistory.size() == 2 && annaHistory.get(0).submission().source().equals(CORRECT)
                && annaHistory.get(1).submission().source().equals(wrongSolution), "Historie, neueste zuerst");
        check(annaHistory.get(0).submission().student().equals("anna.mueller"), "Benutzername wird erzwungen (nicht \"irgendwer\")");
        Submission latest = teacherBackend.submission(task.id(), "anna.mueller").orElseThrow();
        var outcome = TestRunner.run(restored, latest.fileName(), latest.source());
        check(outcome.passed() == 2 && outcome.total() == 3, "Auswertung inkl. versteckter Tests: " + outcome.summary());
        teacherBackend.saveFeedback(new Feedback(task.id(), "anna.mueller", "1", "Sehr gut! Ä ö ü", 3, 3, "2026-12-09"));
        Feedback fb = annaBackend.feedback(task.id(), "anna.mueller").orElseThrow();
        check(fb.grade().equals("1") && fb.comment().contains("Ä ö ü"), "Schüler liest Rückmeldung");
        check(teacherBackend.feedbacks(task.id()).size() == 1 && annaBackend.feedbacks(task.id()).size() == 1, "Rückmeldungen listen");
        check(bobBackend.feedback(task.id(), "anna.mueller").isEmpty() && bobBackend.feedbacks(task.id()).isEmpty(), "Bob sieht Annas Rückmeldung nicht");
        ok("Abgabe (mehrfach), Historie, Auswertung mit versteckten Tests, Rückmeldung");

        // --- Vertraulichkeit und Manipulation (Bob mit Klassencode und eigenem Schlüssel)
        String annaPath = "submissions/" + task.id() + "/anna.mueller/";
        String annaFile = mock.files.keySet().stream().filter(p -> p.startsWith(annaPath)).max(String::compareTo).orElseThrow();
        byte[] annaBlob = mock.files.get(annaFile);
        expect(Crypto.CryptoException.class, "Bob liest Annas Abgabe", () -> Crypto.open(bobSession.keys().enc(), annaFile.getBytes(StandardCharsets.UTF_8), annaBlob));
        expect(Crypto.CryptoException.class, "Anna liest eigene Abgabe", () -> Crypto.open(annaSession.keys().enc(), annaFile.getBytes(StandardCharsets.UTF_8), annaBlob));
        String fbPath = "feedback/" + task.id() + "/anna.mueller.enc";
        Map<String, Object> fbJson = Json.parseObject(new String(mock.files.get(fbPath), StandardCharsets.UTF_8));
        expect(Crypto.CryptoException.class, "Bob liest Annas Rückmeldung", () -> Crypto.open(bobSession.keys().enc(), fbPath.getBytes(StandardCharsets.UTF_8), Crypto.unb64(Json.str(fbJson, "student"))));
        // Manipulation: ein Bit kippen -> UNREADABLE
        byte[] flipped = annaBlob.clone();
        flipped[flipped.length - 20] ^= 1;
        mock.files.put(annaFile, flipped);
        mock.shas.put(annaFile, MockGitHub.gitSha(flipped));
        var tampered = new OnlineBackend(teacher, home.resolve("cache-t")).received(task.id()).stream().filter(r -> r.user().equals("anna.mueller")).findFirst().orElseThrow();
        check(tampered.status() == OnlineBackend.Status.UNREADABLE, "Manipulierte Abgabe erkannt: " + tampered.status());
        check(teacherBackend.submissions(task.id()).stream().noneMatch(s -> s.student().equals("anna.mueller")), "Manipulierte Abgabe wird nicht ausgewertet");
        mock.files.put(annaFile, annaBlob);
        mock.shas.put(annaFile, MockGitHub.gitSha(annaBlob));
        // Fälschung: Bob verschlüsselt an die Lehrkraft, gibt sich als Anna aus, signiert mit seinem Schlüssel
        String forgedPath = annaPath + "99990101T000000000.casub.enc";
        Submission forged = new Submission(task.id(), "anna.mueller", "Main.java", "// gefälscht", "2026-12-31");
        String forgedText = forged.toText();
        var payload = new LinkedHashMap<String, Object>();
        payload.put("submission", forgedText);
        payload.put("user", "anna.mueller");
        payload.put("sig", Crypto.b64(Crypto.sign(bobSession.keys().sign().getPrivate(), Crypto.utf8("ca-submission-v1\n" + task.id()
                + "\nanna.mueller\n2026-12-31\n" + Crypto.b64(Crypto.sha256(Crypto.utf8(forgedText)))))));
        byte[] forgedBlob = Crypto.seal(teacher.info().encPub(), forgedPath.getBytes(StandardCharsets.UTF_8), Crypto.utf8(Json.write(payload)));
        plain.write(forgedPath, forgedBlob, "Fälschung", null);
        var forgedReceived = new OnlineBackend(teacher, home.resolve("cache-t2")).received(task.id()).stream().filter(r -> r.user().equals("anna.mueller")).findFirst().orElseThrow();
        check(forgedReceived.status() == OnlineBackend.Status.SIGNATURE_INVALID && forgedReceived.note().contains("Signatur"), "Gefälschte Abgabe: " + forgedReceived);
        check(teacherBackend.submission(task.id(), "anna.mueller").isEmpty() || !teacherBackend.submission(task.id(), "anna.mueller").get().source().equals("// gefälscht"),
                "Fälschung wird nicht als echte Abgabe geliefert");
        plain.delete(forgedPath, "Fälschung entfernt", ClassStore.ANY);
        // Konto-Manipulation: Bob ersetzt Annas öffentliche Schlüssel -> Login schlägt mit TAMPERED fehl
        String accountPath = "accounts/anna.mueller.json";
        byte[] original = mock.files.get(accountPath);
        Map<String, Object> accountJson = Json.parseObject(new String(original, StandardCharsets.UTF_8));
        accountJson.put("signPub", Crypto.b64(bobSession.keys().signPublic()));
        plain.write(accountPath, Crypto.utf8(Json.write(accountJson)), "Manipulation", ClassStore.ANY);
        var tamperedLogin = expect(LoginException.class, "Konto manipuliert", () -> Accounts.login(code, "anna.mueller", "Anna-Neu-Passwort"));
        check(tamperedLogin.reason() == LoginException.Reason.TAMPERED, "Konto-Manipulation erkannt");
        plain.write(accountPath, original, "zurück", ClassStore.ANY);
        // Klassendaten ausgetauscht (anderer Lehrkraft-Schlüssel): Fingerprint im Klassencode schlägt an
        byte[] classJson = mock.files.get("class.json");
        Map<String, Object> classMap = Json.parseObject(new String(classJson, StandardCharsets.UTF_8));
        Crypto.Keys evil = Crypto.Keys.generate();
        classMap.put("encPub", Crypto.b64(evil.encPublic()));
        plain.write("class.json", Crypto.utf8(Json.write(classMap)), "Manipulation", ClassStore.ANY);
        var swapped = expect(StoreException.class, "class.json ausgetauscht", () -> Accounts.login(code, "anna.mueller", "Anna-Neu-Passwort"));
        check(swapped.getMessage().contains("Klassencode"), "Ausgetauschte Klassendaten erkannt");
        plain.write("class.json", classJson, "zurück", ClassStore.ANY);
        check(Accounts.login(code, "anna.mueller", "Anna-Neu-Passwort").user().equals("anna.mueller"), "Login nach Wiederherstellung");
        ok("Vertraulichkeit (Bob kann nicht lesen), Manipulation/Fälschung/Konto-/Klassendaten-Austausch erkannt");

        // --- Sperren, Zurücksetzen
        accounts.setDisabled("bob", true);
        var disabled = expect(LoginException.class, "gesperrt", () -> Accounts.login(code, "bob", bob.startPassword()));
        check(disabled.reason() == LoginException.Reason.DISABLED && disabled.getMessage().contains("gesperrt"), "Gesperrtes Konto");
        var disabledWrong = expect(LoginException.class, "gesperrt+falsch", () -> Accounts.login(code, "bob", "FALSCH-FALSCH"));
        check(disabledWrong.getMessage().equals(LoginException.GENERIC), "Sperrstatus nur mit richtigem Passwort sichtbar");
        accounts.setDisabled("bob", false);
        check(Accounts.login(code, "bob", bob.startPassword()) != null, "entsperrt");
        var reset = accounts.resetPassword("anna.mueller");
        check(!reset.startPassword().equals(anna.startPassword()), "Neues Startpasswort");
        expect(LoginException.class, "altes Passwort nach Reset", () -> Accounts.login(code, "anna.mueller", "Anna-Neu-Passwort"));
        Session annaReset = Accounts.login(code, "anna.mueller", reset.startPassword());
        check(annaReset.mustChangePassword(), "Reset erzwingt Passwortwechsel");
        check(annaReset.backend().feedback(task.id(), "anna.mueller").isPresent(), "Alte Rückmeldung nach Reset noch lesbar (Schlüssel bleiben)");
        accounts.delete("carla");
        expect(LoginException.class, "gelöschtes Konto", () -> Accounts.login(code, "carla", carla.startPassword()));
        // lokale Sperre nach Fehlversuchen
        Security.maxFailures = 3;
        Security.lockMillis = 150;
        for (int i = 0; i < 3; i++) expect(LoginException.class, "Fehlversuch", () -> Accounts.login(code, "bob", "FALSCH-FALSCH"));
        var locked = expect(LoginException.class, "Sperre", () -> Accounts.login(code, "bob", bob.startPassword()));
        check(locked.reason() == LoginException.Reason.LOCKED && locked.getMessage().contains("nur auf diesem Rechner"), "Lokale Sperre: " + locked.getMessage());
        Thread.sleep(250);
        check(Accounts.login(code, "bob", bob.startPassword()) != null, "Sperre läuft ab");
        Security.maxFailures = 5;
        ok("Sperren/Entsperren, Passwort zurücksetzen (Schlüssel bleiben), Löschen, lokale Sperre nach Fehlversuchen");

        // --- Konflikte
        mock.conflictNext.set(2);
        plain.update("accounts/konflikt.txt", "Konflikt", current -> java.util.Optional.of("x".getBytes()));
        check(mock.conflictNext.get() == 0 && plain.exists("accounts/konflikt.txt"), "update wiederholt nach 409");
        mock.conflictNext.set(1);
        var direct = expect(ConflictException.class, "direkter Konflikt", () -> plain.write("accounts/konflikt.txt", "y".getBytes(), "m", plain.read("accounts/konflikt.txt").orElseThrow().version()));
        check(direct.kind() == StoreException.Kind.CONFLICT, "Konflikt-Art");
        mock.conflictNext.set(1);
        accounts.setDisabled("bob", false); // update-Logik des Kontos übersteht 409
        plain.delete("accounts/konflikt.txt", "weg", ClassStore.ANY);
        ok("Konflikte: 409/422 -> ConflictException, update/Konten-Änderungen mit Wiederholung");

        // --- Offline: Cache und Warteschlange
        mock.stop();
        var offlineLogin = expect(StoreException.class, "Login offline", () -> Accounts.login(code, "anna.mueller", reset.startPassword()));
        check(offlineLogin.kind() == StoreException.Kind.OFFLINE, "Login ohne Internet: OFFLINE");
        check(annaBackend.tasks().size() == 1, "Aufgaben offline aus dem Cache");
        check(annaBackend.submit(new Submission(task.id(), "anna.mueller", "Main.java", CORRECT + "// offline\n", "")) == OnlineBackend.SubmitResult.QUEUED, "Abgabe offline in Warteschlange");
        check(annaBackend.pendingCount() == 1 && annaBackend.flushQueue() == 0 && annaBackend.pendingCount() == 1, "Warteschlange bleibt offline");
        check(teacherBackend.tasks().size() == 1, "Lehrkraft offline: Aufgaben aus lokalem Cache");
        mock.start();
        check(annaBackend.flushQueue() == 1 && annaBackend.pendingCount() == 0, "Warteschlange wird gesendet");
        check(teacherBackend.history(task.id(), "anna.mueller").get(0).submission().source().endsWith("// offline\n"), "Offline-Abgabe kam an");
        ok("Offline: Login-Fehler OFFLINE, Aufgaben-Cache, Warteschlange und Senden beim Wiederverbinden");

        // --- Lehrkraft-Schlüssel auf zweitem Rechner
        Path exported = home.resolve("lehrkraft-schluessel.json");
        TeacherSetup.exportKeyFile(code, exported);
        System.setProperty("codeatlas.home", home.resolve("rechner2").toString());
        var noKey = expect(LoginException.class, "Lehrkraft ohne Schlüssel", () -> Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW));
        check(noKey.reason() == LoginException.Reason.NO_TEACHER_KEY, "Ohne Schlüsseldatei kein Lehrkraft-Login");
        TeacherSetup.importKeyFile(code, exported);
        Session second = Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW);
        check(second.backend().tasks().size() == 1 && second.backend().tasks().get(0).equals(task), "Zweiter Rechner stellt Aufgaben (mit versteckten Tests) wieder her");
        check(second.backend().received(task.id()).size() == 2, "Zweiter Rechner liest Abgaben");
        second.changePassword(TEACHER_PW, "Lehrer-Neu-Passwort");
        expect(LoginException.class, "altes Lehrer-Passwort", () -> Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW));
        check(Accounts.login(code, Accounts.TEACHER_USER, "Lehrer-Neu-Passwort").role() == Role.LEHRER, "Neues Lehrer-Passwort");
        ok("Lehrkraft: zweiter Rechner per Schlüsseldatei, Passwortwechsel");

        // --- Keine Geheimnisse in Meldungen
        var secrets = new String[]{TOKEN, TEACHER_PW, "Anna-Neu-Passwort", reset.startPassword(), bob.startPassword(), "FALSCH-FALSCH"};
        mock.rateLimit = true;
        for (Action action : new Action[]{
                () -> plain.read("class.json"),
                () -> plain.write("x/y.txt", new byte[]{1}, "m", null),
                () -> Accounts.login(code, "anna.mueller", "FALSCH-FALSCH")}) {
            try {
                action.run();
            } catch (Exception exception) {
                noSecrets("Rate-Limit-Fehler", exception, secrets);
            }
        }
        mock.rateLimit = false;
        mock.validToken = "anderes-token";
        var revoked = expect(StoreException.class, "Token widerrufen", () -> Accounts.login(code, "anna.mueller", "FALSCH-FALSCH"));
        check(revoked.kind() == StoreException.Kind.AUTH && revoked.getMessage().contains("Klassencode"), "Widerrufenes Token: verständliche Meldung");
        noSecrets("widerrufen", revoked, secrets);
        mock.validToken = TOKEN;
        mock.readOnly = true;
        var forbidden = expect(StoreException.class, "403 ohne Schreibrecht", () -> plain.write("x/y.txt", new byte[]{1}, "m", null));
        check(forbidden.kind() == StoreException.Kind.FORBIDDEN && forbidden.getMessage().contains("Contents"), "403 -> FORBIDDEN");
        noSecrets("403", forbidden, secrets);
        mock.readOnly = false;
        mock.stop();
        var offline = expect(StoreException.class, "offline", () -> plain.read("class.json"));
        noSecrets("offline", offline, secrets);
        mock.start();
        // alles, was die Sitzungen als Text liefern
        check(!annaSession.toString().contains("Passwort") && !teacher.toString().contains(TOKEN) && !code.toString().contains(TOKEN), "toString ohne Geheimnisse");
        String repoText = mock.everything();
        for (String secret : secrets) check(!repoText.contains(secret), "Geheimnis im Repo/Commit-Text: " + secret);
        ok("Keine Tokens/Passwörter in Ausnahmetexten, toString, Repo-Klartext und Commit-Meldungen");
        // Datensparsamkeit: keine Klarnamen in Dateien (alle Bytes, auch ZIP-Inhalte) und Commit-Nachrichten
        for (String name : new String[]{"Anna Müller", "Müller", "Bob Beispiel", "Beispiel", "Carla Cäsar", "Cäsar", "Dörte"}) {
            check(!repoText.contains(name), "Klarname im Repo/Commit-Text: " + name);
        }
        for (String line : mock.commits) {
            String commit = line.contains(" | ") ? line.substring(line.indexOf(" | ")) : "";
            check(!commit.contains("anna") && !commit.contains("bob") && !commit.contains("carla"), "Commit-Nachricht nennt Kennung: " + commit);
        }
        check(teacher.backend().displayName("anna.mueller").equals("Anna Müller"), "Lehrkraft entschlüsselt Namen");
        ok("Keine Klarnamen im Repository und in Commit-Nachrichten; Lehrkraft sieht Namen");
    }
}
