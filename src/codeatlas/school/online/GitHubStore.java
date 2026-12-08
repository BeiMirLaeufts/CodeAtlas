package codeatlas.school.online;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Klassenspeicher in einem GitHub-Repository (REST "Contents API", Version 2022-11-28). Die Basis-URL ist austauschbar
 * (Tests: lokaler Mock-Server). Proxy: die üblichen JDK-Systemeigenschaften (https.proxyHost usw.) gelten.
 * Dateien über 1 MB werden über die Blob-API gelesen; Schreiben ist auf 5 MB je Datei begrenzt.
 */
public final class GitHubStore implements ClassStore {
    public static final String DEFAULT_API = "https://api.github.com";
    public static final int MAX_WRITE_BYTES = 5 * 1024 * 1024;
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .proxy(ProxySelector.getDefault()).followRedirects(HttpClient.Redirect.NORMAL).build();

    private final String base;
    private final String owner;
    private final String repo;
    private final String token;
    private final String branch;
    private final Duration timeout;

    public GitHubStore(String apiBase, String owner, String repo, String token) {
        this(apiBase, owner, repo, token, null, Duration.ofSeconds(30));
    }

    public GitHubStore(String apiBase, String owner, String repo, String token, String branch, Duration timeout) {
        String url = apiBase == null || apiBase.isBlank() ? DEFAULT_API : apiBase.strip();
        this.base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.owner = owner;
        this.repo = repo;
        this.token = token == null ? "" : token;
        this.branch = branch;
        this.timeout = timeout;
    }

    @Override
    public String describe() {
        return "GitHub " + owner + "/" + repo;
    }

    @Override
    public String toString() {
        return describe();
    }

    // ---- Schnittstelle ----

    private String contentsPath(String path) {
        return "/repos/" + enc(owner) + "/" + enc(repo) + "/contents/" + encodePath(path);
    }

    private String refQuery() {
        return branch == null ? "" : "?ref=" + enc(branch);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<Stored> read(String path) throws IOException {
        ClassStore.checkPath(path);
        Reply reply = send("GET", contentsPath(path) + refQuery(), null);
        if (reply.status == 404) return Optional.empty();
        check(reply, "Lesen");
        Object json = Json.parse(reply.body);
        if (!(json instanceof Map<?, ?> raw)) return Optional.empty(); // Verzeichnis
        Map<String, Object> file = (Map<String, Object>) raw;
        String sha = Json.str(file, "sha");
        String content = Json.str(file, "content");
        if (content.isBlank() && Json.num(file, "size", 0) > 0) return Optional.of(new Stored(blob(sha), sha));
        return Optional.of(new Stored(Base64.getMimeDecoder().decode(content), sha));
    }

    @SuppressWarnings("unchecked")
    private byte[] blob(String sha) throws IOException {
        Reply reply = send("GET", "/repos/" + enc(owner) + "/" + enc(repo) + "/git/blobs/" + enc(sha), null);
        check(reply, "Lesen");
        return Base64.getMimeDecoder().decode(Json.str((Map<String, Object>) Json.parse(reply.body), "content"));
    }

    @Override
    public String write(String path, byte[] data, String message, String expectedVersion) throws IOException {
        ClassStore.checkPath(path);
        if (data.length > MAX_WRITE_BYTES) {
            throw new StoreException(StoreException.Kind.TOO_LARGE, "Die Datei ist zu groß (" + (data.length / 1024 / 1024)
                    + " MB). Erlaubt sind höchstens 5 MB je Datei.");
        }
        String sha = expectedVersion;
        if (ClassStore.ANY.equals(expectedVersion)) {
            Reply head = send("GET", contentsPath(path) + refQuery(), null);
            if (head.status == 404) sha = null;
            else {
                check(head, "Lesen");
                sha = jsonObject(head).map(file -> Json.str(file, "sha")).orElse(null);
            }
        }
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("message", message == null || message.isBlank() ? "CodeAtlas" : message);
        body.put("content", Base64.getEncoder().encodeToString(data));
        if (sha != null) body.put("sha", sha);
        if (branch != null) body.put("branch", branch);
        Reply reply = send("PUT", contentsPath(path), Json.write(body));
        if (reply.status == 409 || reply.status == 422 && reply.message().toLowerCase().contains("sha")
                || reply.status == 422 && reply.message().toLowerCase().contains("exist")) {
            throw new ConflictException("Die Datei wurde zwischenzeitlich geändert (" + path + ").");
        }
        check(reply, "Schreiben");
        return jsonObject(reply).map(root -> Json.str(Json.obj(root, "content"), "sha")).orElse("");
    }

    @Override
    public void delete(String path, String message, String expectedVersion) throws IOException {
        ClassStore.checkPath(path);
        String sha = expectedVersion;
        if (sha == null || ClassStore.ANY.equals(sha)) {
            Reply head = send("GET", contentsPath(path) + refQuery(), null);
            if (head.status == 404) return;
            check(head, "Lesen");
            sha = jsonObject(head).map(file -> Json.str(file, "sha")).orElse(null);
            if (sha == null) return;
        }
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("message", message == null || message.isBlank() ? "CodeAtlas" : message);
        body.put("sha", sha);
        if (branch != null) body.put("branch", branch);
        Reply reply = send("DELETE", contentsPath(path), Json.write(body));
        if (reply.status == 404) return;
        if (reply.status == 409 || reply.status == 422) {
            throw new ConflictException("Die Datei wurde zwischenzeitlich geändert (" + path + ").");
        }
        check(reply, "Löschen");
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Entry> list(String directory) throws IOException {
        if (!directory.isEmpty()) ClassStore.checkPath(directory);
        Reply reply = send("GET", contentsPath(directory).replaceAll("/$", "") + refQuery(), null);
        var result = new ArrayList<Entry>();
        if (reply.status == 404) return result;
        check(reply, "Lesen");
        if (Json.parse(reply.body) instanceof List<?> items) {
            for (Object item : items) {
                var map = (Map<String, Object>) item;
                result.add(new Entry(Json.str(map, "path"), "dir".equals(Json.str(map, "type")), Json.str(map, "sha")));
            }
        }
        return result;
    }

    // ---- Allgemeiner Aufruf für TeacherSetup ----

    /** Ruft einen beliebigen API-Pfad auf (z. B. "/user") und gibt das JSON-Objekt zurück. */
    Map<String, Object> api(String method, String apiPath, String jsonBody, String what) throws IOException {
        Reply reply = send(method, apiPath, jsonBody);
        check(reply, what);
        return jsonObject(reply).orElse(new java.util.LinkedHashMap<>());
    }

    // ---- HTTP ----

    private record Reply(int status, String body, java.net.http.HttpHeaders headers) {
        String message() {
            try {
                return Json.str(Json.parseObject(body), "message");
            } catch (RuntimeException exception) {
                return "";
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Optional<Map<String, Object>> jsonObject(Reply reply) {
        try {
            return Json.parse(reply.body) instanceof Map<?, ?> map ? Optional.of((Map<String, Object>) map) : Optional.empty();
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private Reply send(String method, String apiPath, String jsonBody) throws StoreException {
        for (int attempt = 0; ; attempt++) {
            var builder = HttpRequest.newBuilder(URI.create(base + apiPath)).timeout(timeout)
                    .header("Accept", "application/vnd.github+json").header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "CodeAtlas-Schulmodus");
            if (!token.isEmpty()) builder.header("Authorization", "Bearer " + token);
            if (jsonBody != null) {
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            try {
                HttpResponse<String> response = CLIENT.send(builder.build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() >= 500 && attempt == 0) {
                    pause(300);
                    continue;
                }
                return new Reply(response.statusCode(), response.body(), response.headers());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new StoreException(StoreException.Kind.OTHER, "Abgebrochen.");
            } catch (HttpTimeoutException exception) {
                if (attempt == 0 && method.equals("GET")) continue;
                throw new StoreException(StoreException.Kind.OFFLINE, "GitHub antwortet nicht (Zeitüberschreitung). "
                        + "Bitte die Internetverbindung prüfen und später erneut versuchen.");
            } catch (IOException exception) {
                throw new StoreException(StoreException.Kind.OFFLINE, "Keine Verbindung zu GitHub. "
                        + "Bitte die Internetverbindung prüfen (ggf. Proxy-Einstellungen der Schule).");
            } catch (IllegalArgumentException exception) {
                throw new StoreException(StoreException.Kind.OTHER, "Ungültige Adresse für GitHub.");
            }
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** Übersetzt Fehlerstatus in verständliche deutsche Meldungen (ohne Token). */
    private void check(Reply reply, String what) throws StoreException {
        int status = reply.status;
        if (status >= 200 && status < 300) return;
        String message = reply.message();
        String lower = message.toLowerCase();
        boolean limited = status == 429 || status == 403 && (lower.contains("rate limit")
                || "0".equals(reply.headers.firstValue("x-ratelimit-remaining").orElse("")));
        if (limited) {
            String when = reply.headers.firstValue("x-ratelimit-reset").map(value -> {
                try {
                    long wait = Long.parseLong(value) - System.currentTimeMillis() / 1000;
                    return " Bitte in etwa " + Math.max(1, (wait + 59) / 60) + " Minute(n) erneut versuchen.";
                } catch (NumberFormatException exception) {
                    return "";
                }
            }).orElse(" Bitte später erneut versuchen.");
            throw new StoreException(StoreException.Kind.RATE_LIMIT, "GitHub hat zu viele Anfragen gemeldet." + when);
        }
        switch (status) {
            case 401 -> throw new StoreException(StoreException.Kind.AUTH,
                    "GitHub lehnt das Token ab (ungültig, abgelaufen oder widerrufen). Die Lehrkraft muss einen neuen Klassencode ausgeben.");
            case 403 -> throw new StoreException(StoreException.Kind.FORBIDDEN,
                    "Das Token darf das nicht (" + what + "). Es braucht die Berechtigung \"Contents: Read and write\" für dieses Repository.");
            case 404 -> throw new StoreException(StoreException.Kind.NOT_FOUND,
                    "Repository oder Datei nicht gefunden, oder das Token hat keinen Zugriff auf dieses Repository.");
            case 413 -> throw new StoreException(StoreException.Kind.TOO_LARGE, "Die Datei ist zu groß für GitHub.");
            default -> {
                String detail = message.isBlank() ? "" : ": " + message.replace(token.isEmpty() ? "\0" : token, "***");
                throw new StoreException(status >= 500 ? StoreException.Kind.SERVER : StoreException.Kind.OTHER,
                        "GitHub-Fehler " + status + " beim " + what + detail);
            }
        }
    }

    private static String enc(String segment) {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String encodePath(String path) {
        var out = new StringBuilder();
        for (String part : path.split("/", -1)) {
            if (out.length() > 0) out.append('/');
            out.append(enc(part));
        }
        return out.toString();
    }
}
