package codeatlas.school.online;

import codeatlas.school.Feedback;
import codeatlas.school.Submission;
import codeatlas.school.Task;
import codeatlas.school.TestSpec;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipInputStream;

import static codeatlas.school.online.OnlineSchoolCheck.check;
import static codeatlas.school.online.OnlineSchoolCheck.expect;
import static codeatlas.school.online.OnlineSchoolCheck.ok;

/**
 * Datenschutz-Abnahmetest: Klassencode alt/neu, WebDAV-Speicher gegen einen Mock-Server (komplett), gemeinsamer
 * Ordner, keine Klarnamen in gespeicherten Bytes, Migration alter Konten, Archivieren und Löschen.
 */
public class PrivacyCheck {
    static final String PREFIX = "/remote.php/dav/files/lehrer/";
    static final String DAV_USER = "lehrer";
    static final String DAV_PW = "AppPasswort-xyz-123";
    static final String TEACHER_PW = "Lehrer-Passwort-123";
    static final String[] NAMES = {"Anna Müller", "Müller", "Bob Beispiel", "Beispiel", "Erika Mustermann", "Mustermann"};
    static final String CORRECT = """
            public class Main {
                public static void main(String[] args) {
                    System.out.println("Hallo");
                }
            }
            """;

    /** WebDAV-Server im Speicher (Teilmenge RFC 4918 wie Nextcloud: PROPFIND, GET, HEAD, PUT, DELETE, MKCOL, ETag). */
    static final class MockDav {
        final Map<String, byte[]> files = new TreeMap<>();
        final Map<String, String> etags = new TreeMap<>();
        final TreeSet<String> dirs = new TreeSet<>();
        final List<String> log = new ArrayList<>();
        final AtomicInteger counter = new AtomicInteger();
        private HttpServer server;
        int port;

        void start() throws IOException {
            dirs.add("");
            dirs.add("konform");
            dirs.add("klasse");
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", this::handle);
            server.start();
            port = server.getAddress().getPort();
        }

        void stop() {
            server.stop(0);
        }

        String url(String folder) {
            return "http://127.0.0.1:" + port + PREFIX + folder + "/";
        }

        private synchronized void handle(HttpExchange exchange) throws IOException {
            try (exchange) {
                String method = exchange.getRequestMethod();
                String raw = exchange.getRequestURI().getRawPath();
                log.add(method + " " + raw);
                String expected = "Basic " + Base64.getEncoder().encodeToString((DAV_USER + ":" + DAV_PW).getBytes(StandardCharsets.UTF_8));
                if (!expected.equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    reply(exchange, 401, "", null);
                    return;
                }
                if (!raw.startsWith(PREFIX)) {
                    reply(exchange, 404, "", null);
                    return;
                }
                String path = URLDecoder.decode(raw.substring(PREFIX.length()).replace("+", "%2B"), StandardCharsets.UTF_8);
                if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
                byte[] body = exchange.getRequestBody().readAllBytes();
                String ifMatch = exchange.getRequestHeaders().getFirst("If-Match");
                String ifNone = exchange.getRequestHeaders().getFirst("If-None-Match");
                String parent = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
                switch (method) {
                    case "GET", "HEAD" -> {
                        if (!files.containsKey(path)) reply(exchange, 404, "", null);
                        else if (method.equals("HEAD")) reply(exchange, 200, null, etags.get(path));
                        else replyBytes(exchange, 200, files.get(path), etags.get(path));
                    }
                    case "PUT" -> {
                        boolean exists = files.containsKey(path);
                        if (!dirs.contains(parent)) {
                            reply(exchange, 409, "", null);
                        } else if ("*".equals(ifNone) && exists) {
                            reply(exchange, 412, "", null);
                        } else if (ifMatch != null && (!exists || !ifMatch.equals("\"" + etags.get(path) + "\""))) {
                            reply(exchange, 412, "", null);
                        } else {
                            files.put(path, body);
                            etags.put(path, "e" + counter.incrementAndGet());
                            reply(exchange, exists ? 204 : 201, null, etags.get(path));
                        }
                    }
                    case "DELETE" -> {
                        if (files.containsKey(path)) {
                            if (ifMatch != null && !ifMatch.equals("\"" + etags.get(path) + "\"")) {
                                reply(exchange, 412, "", null);
                                return;
                            }
                            files.remove(path);
                            etags.remove(path);
                            reply(exchange, 204, null, null);
                        } else if (dirs.contains(path) && !path.isEmpty()) {
                            String p = path;
                            files.keySet().removeIf(f -> f.startsWith(p + "/"));
                            dirs.removeIf(d -> d.equals(p) || d.startsWith(p + "/"));
                            reply(exchange, 204, null, null);
                        } else {
                            reply(exchange, 404, "", null);
                        }
                    }
                    case "MKCOL" -> {
                        if (dirs.contains(path) || files.containsKey(path)) reply(exchange, 405, "", null);
                        else if (!dirs.contains(parent)) reply(exchange, 409, "", null);
                        else {
                            dirs.add(path);
                            reply(exchange, 201, null, null);
                        }
                    }
                    case "PROPFIND" -> {
                        if (!dirs.contains(path) && !files.containsKey(path)) {
                            reply(exchange, 404, "", null);
                            return;
                        }
                        String depth = exchange.getRequestHeaders().getFirst("Depth");
                        var xml = new StringBuilder("<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\" xmlns:oc=\"http://owncloud.org/ns\">");
                        boolean isDir = dirs.contains(path);
                        xml.append(entry(path, isDir));
                        if (isDir && "1".equals(depth)) {
                            String base = path.isEmpty() ? "" : path + "/";
                            for (String dir : dirs) {
                                if (!dir.isEmpty() && dir.startsWith(base) && !dir.substring(base.length()).contains("/") && !dir.equals(path)) {
                                    xml.append(entry(dir, true));
                                }
                            }
                            for (String file : files.keySet()) {
                                if (file.startsWith(base) && !file.substring(base.length()).contains("/")) xml.append(entry(file, false));
                            }
                        }
                        xml.append("</d:multistatus>");
                        exchange.getResponseHeaders().set("Content-Type", "application/xml; charset=utf-8");
                        replyBytes(exchange, 207, xml.toString().getBytes(StandardCharsets.UTF_8), null);
                    }
                    default -> reply(exchange, 405, "", null);
                }
            }
        }

        private String entry(String path, boolean dir) {
            var href = new StringBuilder(PREFIX);
            if (!path.isEmpty()) {
                for (String part : path.split("/")) href.append(URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20")).append('/');
                if (!dir) href.setLength(href.length() - 1);
            }
            return "<d:response><d:href>" + href + "</d:href><d:propstat><d:prop>"
                    + (dir ? "<d:resourcetype><d:collection/></d:resourcetype>" : "<d:resourcetype/><d:getetag>&quot;" + etags.get(path) + "&quot;</d:getetag>")
                    + "</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>";
        }

        private static void reply(HttpExchange exchange, int status, String text, String etag) throws IOException {
            replyBytes(exchange, status, text == null ? null : text.getBytes(StandardCharsets.UTF_8), etag);
        }

        private static void replyBytes(HttpExchange exchange, int status, byte[] data, String etag) throws IOException {
            if (etag != null) exchange.getResponseHeaders().set("ETag", "\"" + etag + "\"");
            if (data == null || data.length == 0 || exchange.getRequestMethod().equals("HEAD")) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                exchange.sendResponseHeaders(status, data.length);
                exchange.getResponseBody().write(data);
            }
        }

        /** Alle gespeicherten Bytes als Text (ISO-8859-1 und UTF-8) samt entpackter ZIP-Inhalte und aller Pfade. */
        synchronized String everything() {
            return dump(files);
        }
    }

    static String dump(Map<String, byte[]> files) {
        var all = new StringBuilder();
        for (var entry : files.entrySet()) {
            all.append(entry.getKey()).append('\n')
                    .append(new String(entry.getValue(), StandardCharsets.ISO_8859_1)).append('\n')
                    .append(new String(entry.getValue(), StandardCharsets.UTF_8)).append('\n');
            try (var zip = new ZipInputStream(new java.io.ByteArrayInputStream(entry.getValue()))) {
                while (zip.getNextEntry() != null) all.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            } catch (IOException ignored) {
                // kein ZIP
            }
        }
        return all.toString();
    }

    static Map<String, byte[]> folderBytes(Path root) throws IOException {
        var map = new TreeMap<String, byte[]>();
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) map.put(root.relativize(file).toString(), Files.readAllBytes(file));
        }
        return map;
    }

    static void noNames(String where, String text) {
        for (String name : NAMES) check(!text.contains(name), where + ": Klarname gespeichert: " + name);
    }

    public static void main(String[] args) throws Exception {
        Path home = Files.createTempDirectory("codeatlas-privacy-");
        System.setProperty("codeatlas.home", home.resolve("nutzer").toString());
        Security.forTests();
        var dav = new MockDav();
        dav.start();
        try {
            classCodes(home);
            OnlineSchoolCheck.storeConformance(new WebDavStore(dav.url("konform"), DAV_USER, DAV_PW), "WebDavStore");
            webdavFlow(dav);
            folderFlow(home);
            System.out.println("PrivacyCheck: alle Prüfungen bestanden");
        } finally {
            dav.stop();
            OnlineSchoolCheck.deleteTree(home);
        }
    }

    static void classCodes(Path home) {
        // Klassencode einer älteren Version (CA1, GitHub) bleibt gültig
        ClassAccess old = ClassAccess.parse("CA1-bGVocmVyaW4Ka2xhc3NlMTBhCmdpdGh1Yl9wYXRfQUxUMTIzCkFiQ2RFZkdoMTIzNDU2Nzg-Q5CH");
        check(old.kind() == ClassAccess.Kind.GITHUB && old.repoName().equals("lehrerin/klasse10a")
                && old.encode().equals("CA1-bGVocmVyaW4Ka2xhc3NlMTBhCmdpdGh1Yl9wYXRfQUxUMTIzCkFiQ2RFZkdoMTIzNDU2Nzg-Q5CH"), "alter Klassencode");
        ClassAccess folder = ClassAccess.folder(home.resolve("Klasse 10a").toString(), "AbCdEfGh12345678");
        String fcode = folder.encode();
        ClassAccess f2 = ClassAccess.parse(fcode.substring(0, 12) + "\n " + fcode.substring(12));
        check(fcode.startsWith("CA2-") && f2.kind() == ClassAccess.Kind.FOLDER && f2.location().equals(folder.location())
                && f2.fingerprint().equals("AbCdEfGh12345678") && f2.encode().equals(fcode), "Ordner-Klassencode");
        ClassAccess dav = ClassAccess.webdav("https://cloud.schule.nrw/remote.php/dav/files/lehrer/10a", "lehrer", DAV_PW, "AbCdEfGh12345678");
        String dcode = dav.encode();
        ClassAccess d2 = ClassAccess.parse(dcode);
        check(d2.kind() == ClassAccess.Kind.WEBDAV && d2.location().equals("https://cloud.schule.nrw/remote.php/dav/files/lehrer/10a/")
                && d2.user().equals("lehrer") && d2.encode().equals(dcode) && !d2.repoName().equals(f2.repoName()), "WebDAV-Klassencode");
        check(!dav.toString().contains(DAV_PW) && !dav.describe().contains(DAV_PW) && !dav.repoName().contains("/"), "toString ohne App-Passwort");
        expect(IllegalArgumentException.class, "WebDAV ohne https", () -> ClassAccess.webdav("ftp://x", "a", "b", "AbCdEfGh12345678"));
        expect(IllegalArgumentException.class, "Prüfziffer CA2", () -> ClassAccess.parse(dcode.substring(0, dcode.length() - 1) + (dcode.endsWith("2") ? "3" : "2")));
        String future = "CA2-" + Base64.getUrlEncoder().withoutPadding().encodeToString("s3\nx\nAbCdEfGh12345678".getBytes(StandardCharsets.UTF_8));
        var err = expect(IllegalArgumentException.class, "unbekannte Art", () -> ClassAccess.parse(future + "-" + checkOf(future)));
        check(err.getMessage().contains("neueren"), "Meldung neuere Version: " + err.getMessage());
        ok("Klassencode: alter CA1 gültig, CA2 für Ordner und WebDAV (Rundlauf, Prüfziffer, unbekannte Art)");
    }

    private static String checkOf(String text) {
        var crc = new java.util.zip.CRC32();
        crc.update(text.getBytes(StandardCharsets.UTF_8));
        long value = crc.getValue();
        var out = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            out.append("23456789ABCDEFGHJKLMNPQRSTUVWXYZ".charAt((int) (value & 31)));
            value >>= 5;
        }
        return out.toString();
    }

    static void webdavFlow(MockDav dav) throws Exception {
        // Einrichten
        ClassAccess wrong = ClassAccess.webdav(dav.url("klasse"), DAV_USER, "falsch-falsch", ClassAccess.NO_FINGERPRINT);
        var auth = expect(StoreException.class, "falsches App-Passwort", () -> TeacherSetup.checkStore(wrong));
        check(auth.kind() == StoreException.Kind.AUTH && !auth.getMessage().contains("falsch-falsch"), "401 -> AUTH");
        ClassAccess target = ClassAccess.webdav(dav.url("klasse"), DAV_USER, DAV_PW, ClassAccess.NO_FINGERPRINT);
        var probe = TeacherSetup.checkStore(target);
        check(probe.writable() && !probe.alreadyInitialized(), "Speicher prüfen");
        ClassAccess access = TeacherSetup.initialize(target, "Informatik Q1", TEACHER_PW);
        expect(IllegalArgumentException.class, "doppelt einrichten", () -> TeacherSetup.initialize(target, "x", TEACHER_PW));
        ClassAccess code = ClassAccess.parse(access.encode());
        check(code.kind() == ClassAccess.Kind.WEBDAV && code.fingerprint().equals(access.fingerprint()), "Klassencode nach Einrichtung");

        // Lehrkraft: Konten (Pseudonyme), Aufgabe
        Session teacher = Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW);
        var accounts = new Accounts(teacher);
        var anna = accounts.create("Anna Müller", null, null);
        var bob = accounts.create("Bob Beispiel", null, null);
        check(anna.user().equals("s01") && bob.user().equals("s02"), "Pseudonyme vorgeschlagen: " + anna.user() + ", " + bob.user());
        check(accounts.list().stream().map(Accounts.Info::displayName).toList().equals(List.of("Anna Müller", "Bob Beispiel")), "Lehrkraft sieht Namen");
        var tests = List.of(new TestSpec("Hallo", TestSpec.Kind.AUSGABE, "", "Hallo", 2500));
        Task task = new Task(null, "Hallo", "Gib Hallo aus.", "", "public class Main {}", "Main.java", "2026-12-18", tests);
        OnlineBackend teacherBackend = teacher.backend();
        teacherBackend.saveTask(task);

        // Schüler: Login, Passwort, Abgabe
        Session first = Accounts.login(code, anna.user(), anna.startPassword());
        check(first.displayName().equals("Anna Müller"), "Schüler sieht eigenen Namen (entschlüsselt): " + first.displayName());
        first.changePassword(anna.startPassword(), "Anna-Neu-Passwort");
        Session annaSession = Accounts.login(code, anna.user(), "Anna-Neu-Passwort");
        OnlineBackend annaBackend = annaSession.backend();
        check(annaBackend.tasks().size() == 1, "Schüler sieht Aufgabe über WebDAV");
        check(annaBackend.submit(new Submission(task.id(), anna.user(), "Main.java", CORRECT, "")) == OnlineBackend.SubmitResult.SENT, "Abgabe über WebDAV");
        var received = teacherBackend.received(task.id());
        check(received.size() == 1 && received.get(0).status() == OnlineBackend.Status.OK
                && received.get(0).submission().source().equals(CORRECT), "Lehrkraft empfängt Abgabe");
        check(teacherBackend.displayName(anna.user()).equals("Anna Müller"), "Lehrkraft: Name zur Kennung");
        teacherBackend.saveFeedback(new Feedback(task.id(), anna.user(), "1", "Gut", 1, 1, "2026-12-16"));
        check(annaBackend.feedback(task.id(), anna.user()).orElseThrow().grade().equals("1"), "Rückmeldung über WebDAV");
        Session bobSession = Accounts.login(code, bob.user(), bob.startPassword());
        check(bobSession.backend().displayName(anna.user()).equals(anna.user()), "Mitschüler sieht nur Kennung, keinen Namen");

        // Konfliktschutz über ETag
        ClassStore store = code.openStore();
        var stored = store.read("class.json").orElseThrow();
        store.write("notiz.txt", "a".getBytes(), "m", null);
        String v = store.read("notiz.txt").orElseThrow().version();
        store.write("notiz.txt", "b".getBytes(), "m", v);
        expect(ConflictException.class, "veraltete ETag", () -> store.write("notiz.txt", "c".getBytes(), "m", v));
        store.delete("notiz.txt", "m", ClassStore.ANY);
        check(!stored.version().isEmpty(), "ETag als Version");
        check(dav.log.stream().anyMatch(l -> l.startsWith("PROPFIND")) && dav.log.stream().anyMatch(l -> l.startsWith("MKCOL")), "PROPFIND/MKCOL benutzt");

        // Keine Klarnamen in gespeicherten Bytes
        String everything = dav.everything();
        noNames("WebDAV", everything);
        check(!everything.contains("\"displayName\"") && everything.contains("nameTeacher"), "Konto-Dateien ohne Klartext-Namen");
        for (String secret : new String[]{TEACHER_PW, "Anna-Neu-Passwort", anna.startPassword(), DAV_PW}) {
            check(!everything.contains(secret), "Geheimnis gespeichert");
        }
        ok("WebDAV: Einrichten, Konten, Aufgabe, Abgabe, Rückmeldung, ETag-Konflikt; keine Klarnamen gespeichert");

        // Migration: Konto im alten Format (Name im Klartext)
        var legacy = accounts.create("Erika Mustermann", "s03", null);
        String path = AccountFile.path("s03");
        Map<String, Object> json = Json.parseObject(new String(store.read(path).orElseThrow().data(), StandardCharsets.UTF_8));
        json.remove("nameTeacher");
        json.remove("nameSelf");
        json.put("format", 1);
        json.put("displayName", "Erika Mustermann");
        store.write(path, Json.write(json).getBytes(StandardCharsets.UTF_8), "alt", ClassStore.ANY);
        check(dav.everything().contains("Erika Mustermann"), "Altkonto vorbereitet");
        check(accounts.list().stream().anyMatch(i -> i.displayName().equals("Erika Mustermann")), "Altformat lesbar");
        Session again = Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW);
        noNames("nach Migration", dav.everything());
        check(new Accounts(again).list().stream().anyMatch(i -> i.user().equals("s03") && i.displayName().equals("Erika Mustermann") && i.valid()),
                "Name nach Migration für Lehrkraft lesbar, Signatur gültig");
        check(Accounts.login(code, "s03", legacy.startPassword()).displayName().equals("Erika Mustermann"), "Migriertes Konto: Login");
        check(new Accounts(again).migrateNames() == 0, "Migration idempotent");
        ok("Migration: Klartext-Namen alter Konten werden beim Lehrkraft-Login verschlüsselt");

        // Archivieren und löschen
        Path zip = Files.createTempFile("codeatlas-archiv-", ".zip");
        var result = ClassArchive.archiveAndDelete(again, zip);
        var content = new StringBuilder();
        var names = new ArrayList<String>();
        try (var in = new ZipInputStream(Files.newInputStream(zip))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                names.add(e.getName());
                content.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            }
        }
        check(result.submissions() == 1 && content.toString().contains("Anna Müller") && content.toString().contains("System.out.println(\"Hallo\")")
                && names.contains("klassenliste.csv") && names.contains("rueckmeldungen-und-noten.csv")
                && content.toString().contains(";1;"), "Archiv enthält Liste, Abgabe, Noten: " + names);
        var left = new ArrayList<>(dav.files.keySet());
        left.removeIf(p -> !p.startsWith("klasse/"));
        check(left.isEmpty(), "Speicher nach dem Löschen leer: " + left);
        check(dav.dirs.stream().noneMatch(d -> d.startsWith("klasse/")), "Unterordner gelöscht: " + dav.dirs);
        var gone = expect(StoreException.class, "Login nach Löschen", () -> Accounts.login(code, "s01", "Anna-Neu-Passwort"));
        check(gone.kind() == StoreException.Kind.NOT_FOUND, "Klasse gelöscht -> NOT_FOUND");
        Files.deleteIfExists(zip);
        ok("Archivieren und löschen: lokales ZIP mit Noten/Abgaben, Speicher leer");
    }

    static void folderFlow(Path home) throws Exception {
        Path shared = Files.createDirectories(home.resolve("Netzlaufwerk").resolve("Klasse 10b"));
        ClassAccess access = TeacherSetup.initialize(ClassAccess.folder(shared.toString(), ClassAccess.NO_FINGERPRINT), "10b", TEACHER_PW);
        ClassAccess code = ClassAccess.parse(access.encode());
        Session teacher = Accounts.login(code, Accounts.TEACHER_USER, TEACHER_PW);
        var accounts = new Accounts(teacher);
        var anna = accounts.create("Anna Müller", null, null);
        accounts.create("Bob Beispiel", "s07", null);
        accounts.setDisabled("s07", true);
        accounts.resetPassword("s07");
        Session annaSession = Accounts.login(code, anna.user(), anna.startPassword());
        annaSession.changePassword(anna.startPassword(), "Anna-Neu-Passwort");
        noNames("Ordner", dump(folderBytes(shared)));
        check(new Accounts(teacher).list().stream().map(Accounts.Info::displayName).toList().equals(List.of("Anna Müller", "Bob Beispiel")),
                "Namen nach Sperren/Zurücksetzen/Passwortwechsel erhalten");
        ok("Gemeinsamer Ordner: Einrichten, Konten, keine Klarnamen in Dateien");
    }
}
