package codeatlas.school.online;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLDecoder;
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
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Klassenspeicher auf einem WebDAV-Server (z. B. Schul-Nextcloud, Logineo NRW). Nur {@code java.net.http}:
 * PROPFIND (Depth 1) zum Auflisten, GET/PUT/DELETE für Dateien, MKCOL für Ordner. Version einer Datei = ETag;
 * beim Schreiben schützen {@code If-Match} bzw. {@code If-None-Match: *} vor gleichzeitigen Änderungen (412 =
 * Konflikt). Anmeldung mit Basic-Auth (App-Passwort, nicht das Haupt-Passwort).
 */
public final class WebDavStore implements ClassStore {
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .proxy(ProxySelector.getDefault()).followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final Pattern RESPONSE = Pattern.compile("<(?:[A-Za-z0-9]+:)?response\\b.*?</(?:[A-Za-z0-9]+:)?response>",
            Pattern.DOTALL);
    private static final Pattern HREF = Pattern.compile("<(?:[A-Za-z0-9]+:)?href>(.*?)</(?:[A-Za-z0-9]+:)?href>", Pattern.DOTALL);
    private static final Pattern ETAG = Pattern.compile("<(?:[A-Za-z0-9]+:)?getetag>(.*?)</(?:[A-Za-z0-9]+:)?getetag>", Pattern.DOTALL);
    private static final Pattern COLLECTION = Pattern.compile("<(?:[A-Za-z0-9]+:)?collection\\s*/>");

    private final URI base;
    private final String auth;
    private final Duration timeout = Duration.ofSeconds(30);

    public WebDavStore(String baseUrl, String user, String password) {
        String url = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        this.base = URI.create(url);
        this.auth = "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String describe() {
        return "WebDAV " + base.getHost();
    }

    @Override
    public String toString() {
        return describe();
    }

    private URI uri(String path, boolean directory) {
        var out = new StringBuilder();
        if (!path.isEmpty()) {
            for (String part : path.split("/")) {
                if (out.length() > 0) out.append('/');
                out.append(URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"));
            }
            if (directory) out.append('/');
        }
        return base.resolve(out.toString());
    }

    private record Reply(int status, byte[] body, String etag) {}

    private Reply send(String method, URI uri, byte[] body, String... headers) throws IOException {
        var builder = HttpRequest.newBuilder(uri).timeout(timeout).header("Authorization", auth)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        for (int i = 0; i + 1 < headers.length; i += 2) builder.header(headers[i], headers[i + 1]);
        try {
            HttpResponse<byte[]> response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new Reply(response.statusCode(), response.body(), response.headers().firstValue("ETag").orElse(null));
        } catch (HttpTimeoutException exception) {
            throw new StoreException(StoreException.Kind.OFFLINE, "Der WebDAV-Server antwortet nicht (Zeitüberschreitung).", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new StoreException(StoreException.Kind.OFFLINE, "Abgebrochen.", exception);
        } catch (IOException exception) {
            throw new StoreException(StoreException.Kind.OFFLINE, "Keine Verbindung zum WebDAV-Server. Internet und Adresse prüfen.", exception);
        }
    }

    private static void check(Reply reply, String what) throws StoreException {
        int s = reply.status;
        if (s >= 200 && s < 300) return;
        String prefix = "WebDAV (" + what + "): ";
        switch (s) {
            case 401 -> throw new StoreException(StoreException.Kind.AUTH, prefix + "Benutzername oder App-Passwort stimmt nicht.");
            case 403 -> throw new StoreException(StoreException.Kind.FORBIDDEN, prefix + "Kein Zugriff auf diesen Ordner.");
            case 404, 409 -> throw new StoreException(StoreException.Kind.NOT_FOUND, prefix + "Ordner nicht gefunden.");
            case 412 -> throw new ConflictException("Die Datei wurde zwischenzeitlich geändert.");
            case 413, 507 -> throw new StoreException(StoreException.Kind.TOO_LARGE, prefix + "Datei zu groß oder Speicher voll.");
            default -> throw new StoreException(s >= 500 ? StoreException.Kind.SERVER : StoreException.Kind.OTHER,
                    prefix + "Der Server meldet Fehler " + s + ".");
        }
    }

    private static String clean(String etag) {
        if (etag == null) return null;
        String value = etag.strip();
        if (value.startsWith("W/")) value = value.substring(2);
        return value.replace("\"", "").replace("&quot;", "");
    }

    private static String quoted(String version) {
        return "\"" + version + "\"";
    }

    @Override
    public Optional<Stored> read(String path) throws IOException {
        ClassStore.checkPath(path);
        Reply reply = send("GET", uri(path, false), null);
        if (reply.status == 404) return Optional.empty();
        check(reply, "Lesen");
        String version = clean(reply.etag);
        return Optional.of(new Stored(reply.body, version != null ? version : FolderStore.versionOf(reply.body)));
    }

    @Override
    public String write(String path, byte[] data, String message, String expectedVersion) throws IOException {
        ClassStore.checkPath(path);
        if (data.length > GitHubStore.MAX_WRITE_BYTES) {
            throw new StoreException(StoreException.Kind.TOO_LARGE, "Die Datei ist größer als 5 MB.");
        }
        ensureParents(path);
        Reply reply;
        if (ANY.equals(expectedVersion)) {
            reply = send("PUT", uri(path, false), data);
        } else if (expectedVersion == null) {
            reply = send("PUT", uri(path, false), data, "If-None-Match", "*");
            if (reply.status == 412) throw new ConflictException("Die Datei gibt es schon.");
        } else {
            reply = send("PUT", uri(path, false), data, "If-Match", quoted(expectedVersion));
            if (reply.status == 412 || reply.status == 404) throw new ConflictException("Die Datei wurde zwischenzeitlich geändert.");
        }
        check(reply, "Schreiben");
        String etag = clean(reply.etag);
        if (etag != null) return etag;
        Reply head = send("HEAD", uri(path, false), null);
        etag = clean(head.etag);
        return etag != null ? etag : FolderStore.versionOf(data);
    }

    private void ensureParents(String path) throws IOException {
        int slash = path.lastIndexOf('/');
        if (slash < 0) return;
        String dir = path.substring(0, slash);
        Reply probe = send("PROPFIND", uri(dir, true), null, "Depth", "0");
        if (probe.status == 207 || probe.status == 200) return;
        String sofar = "";
        for (String part : dir.split("/")) {
            sofar = sofar.isEmpty() ? part : sofar + "/" + part;
            Reply made = send("MKCOL", uri(sofar, true), null);
            if (made.status != 201 && made.status != 405) check(made, "Ordner anlegen");
        }
    }

    @Override
    public void delete(String path, String message, String expectedVersion) throws IOException {
        ClassStore.checkPath(path);
        Reply reply = expectedVersion == null || ANY.equals(expectedVersion) ? send("DELETE", uri(path, false), null)
                : send("DELETE", uri(path, false), null, "If-Match", quoted(expectedVersion));
        if (reply.status == 404) return;
        check(reply, "Löschen");
    }

    /** Löscht einen (leeren oder vollen) Ordner. Fehlender Ordner: kein Fehler. */
    void deleteDirectory(String path) throws IOException {
        ClassStore.checkPath(path);
        Reply reply = send("DELETE", uri(path, true), null);
        if (reply.status == 404) return;
        check(reply, "Löschen");
    }

    @Override
    public List<Entry> list(String directory) throws IOException {
        if (!directory.isEmpty()) ClassStore.checkPath(directory);
        URI dir = uri(directory, true);
        byte[] body = """
                <?xml version="1.0" encoding="utf-8"?>
                <d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getetag/></d:prop></d:propfind>
                """.getBytes(StandardCharsets.UTF_8);
        Reply reply = send("PROPFIND", dir, body, "Depth", "1", "Content-Type", "application/xml; charset=utf-8");
        var result = new ArrayList<Entry>();
        if (reply.status == 404) return result;
        check(reply, "Auflisten");
        String self = dir.getRawPath();
        Matcher responses = RESPONSE.matcher(new String(reply.body, StandardCharsets.UTF_8));
        while (responses.find()) {
            String block = responses.group();
            Matcher href = HREF.matcher(block);
            if (!href.find()) continue;
            String raw = href.group(1).strip().replace("&amp;", "&");
            String hrefPath = raw.matches("(?i)https?://.*") ? URI.create(raw).getRawPath() : raw;
            boolean isDir = COLLECTION.matcher(block).find();
            String trimmed = hrefPath.endsWith("/") ? hrefPath.substring(0, hrefPath.length() - 1) : hrefPath;
            String selfTrimmed = self.endsWith("/") ? self.substring(0, self.length() - 1) : self;
            if (trimmed.equals(selfTrimmed)) continue;
            String name = URLDecoder.decode(trimmed.substring(trimmed.lastIndexOf('/') + 1).replace("+", "%2B"), StandardCharsets.UTF_8);
            if (name.isEmpty() || name.startsWith(".schreiben")) continue;
            Matcher etag = ETAG.matcher(block);
            String version = isDir ? "" : etag.find() ? clean(etag.group(1)) : "";
            result.add(new Entry(directory.isEmpty() ? name : directory + "/" + name, isDir, version));
        }
        result.sort(java.util.Comparator.comparing(Entry::path));
        return result;
    }
}
