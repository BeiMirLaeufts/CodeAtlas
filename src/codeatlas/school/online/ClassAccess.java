package codeatlas.school.online;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.CRC32;

/**
 * Zugang zu einer Klasse. Drei Speicherarten ({@link Kind}): GitHub-Repository (owner/repo + Token), gemeinsamer
 * Ordner (Pfad, z. B. Netzlaufwerk oder Nextcloud-Sync-Ordner) und WebDAV (Adresse, Benutzer, App-Passwort, z. B.
 * Schul-Nextcloud oder Logineo NRW). Dazu immer der Fingerprint des Lehrkraft-Schlüssels.
 * Als "Klassencode" ausgegeben: GitHub weiterhin als {@code CA1-<base64url>-<Prüfzeichen>} (ältere CodeAtlas-Versionen
 * lesen ihn), Ordner und WebDAV als {@code CA2-<base64url>-<Prüfzeichen>} mit der Art in der ersten Zeile.
 * Token und Passwort erscheinen nie in {@link #toString()}, nur in {@link #encode()}.
 */
public final class ClassAccess {
    /** Art des gemeinsamen Speichers. */
    public enum Kind {
        GITHUB("github", "GitHub-Repository"), FOLDER("ordner", "Gemeinsamer Ordner"), WEBDAV("webdav", "WebDAV-Server");

        final String code;
        public final String label;

        Kind(String code, String label) {
            this.code = code;
            this.label = label;
        }
    }

    private static final String PREFIX = "CA1-";
    private static final String PREFIX2 = "CA2-";
    private static final String CHECK_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    /** Platzhalter-Fingerprint vor dem Einrichten (Schlüssel gibt es dann noch nicht). */
    public static final String NO_FINGERPRINT = "x".repeat(16);

    private final Kind kind;
    private final String owner;
    private final String repo;
    private final String token;
    private final String fingerprint;
    private final String apiBase;
    private final String location; // Ordnerpfad oder WebDAV-Adresse
    private final String user;     // WebDAV-Benutzer

    public ClassAccess(String owner, String repo, String token, String fingerprint) {
        this(owner, repo, token, fingerprint, GitHubStore.DEFAULT_API);
    }

    private ClassAccess(String owner, String repo, String token, String fingerprint, String apiBase) {
        this.kind = Kind.GITHUB;
        this.owner = clean(owner, "Besitzer");
        this.repo = clean(repo, "Repository");
        this.token = checkSecret(token, "Das Token");
        this.fingerprint = checkFingerprint(fingerprint);
        this.apiBase = apiBase;
        this.location = "";
        this.user = "";
    }

    private ClassAccess(Kind kind, String location, String user, String secret, String fingerprint) {
        this.kind = kind;
        this.owner = "";
        this.repo = "";
        this.apiBase = "";
        this.fingerprint = checkFingerprint(fingerprint);
        if (location == null || location.isBlank() || location.indexOf('\n') >= 0 || location.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(kind == Kind.FOLDER ? "Der Ordner fehlt." : "Die WebDAV-Adresse fehlt.");
        }
        if (kind == Kind.WEBDAV) {
            String url = location.strip();
            if (!url.matches("(?i)https?://[^\\s/]+(/.*)?")) {
                throw new IllegalArgumentException("Die WebDAV-Adresse muss mit https:// beginnen.");
            }
            this.location = url.endsWith("/") ? url : url + "/";
            if (user == null || user.isBlank() || user.indexOf('\n') >= 0) throw new IllegalArgumentException("Der WebDAV-Benutzername fehlt.");
            this.user = user.strip();
            this.token = checkSecret(secret, "Das App-Passwort");
        } else {
            this.location = location.strip();
            this.user = "";
            this.token = "";
        }
    }

    /** Zugang über einen gemeinsamen Ordner (Netzlaufwerk, Sync-Ordner). */
    public static ClassAccess folder(String path, String fingerprint) {
        return new ClassAccess(Kind.FOLDER, path, "", "", fingerprint);
    }

    /** Zugang über WebDAV, z. B. {@code https://cloud.schule.de/remote.php/dav/files/lehrer/CodeAtlas-10a/}. */
    public static ClassAccess webdav(String url, String user, String appPassword, String fingerprint) {
        return new ClassAccess(Kind.WEBDAV, url, user, appPassword, fingerprint);
    }

    private static String checkSecret(String secret, String what) {
        if (secret == null || secret.isBlank() || secret.chars().anyMatch(c -> c <= ' ' || c > '~')) {
            throw new IllegalArgumentException(what + " fehlt oder enthält ungültige Zeichen.");
        }
        return secret;
    }

    private static String checkFingerprint(String fingerprint) {
        if (fingerprint == null || !fingerprint.matches("[A-Za-z0-9_-]{8,64}")) {
            throw new IllegalArgumentException("Der Schlüssel-Fingerprint fehlt oder ist ungültig.");
        }
        return fingerprint;
    }

    private static String clean(String value, String what) {
        if (value == null || !value.strip().matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException(what + " fehlt oder enthält ungültige Zeichen.");
        }
        return value.strip();
    }

    public Kind kind() {
        return kind;
    }

    public String owner() {
        return owner;
    }

    /** GitHub: Repository-Name; sonst eine kurze lokale Kennung (für Dateinamen). */
    public String repo() {
        return kind == Kind.GITHUB ? repo : repoName();
    }

    /** Ordnerpfad bzw. WebDAV-Adresse (leer bei GitHub). */
    public String location() {
        return location;
    }

    public String user() {
        return user;
    }

    /**
     * Lokale Kennung der Klasse (Schlüsseldatei, Cache): GitHub "owner/repo", sonst "ordner-…"/"webdav-…" mit einem
     * Kurz-Hash der Adresse.
     */
    public String repoName() {
        if (kind == Kind.GITHUB) return owner + "/" + repo;
        String hash = java.util.HexFormat.of().formatHex(Crypto.sha256(Crypto.utf8(location + "\n" + user)), 0, 6);
        return kind.code + "-" + hash;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public String apiBase() {
        return apiBase;
    }

    /** Gleicher Zugang, aber mit anderer API-Adresse (GitHub Enterprise, Tests). Die Adresse steht nicht im Klassencode. */
    public ClassAccess withApiBase(String base) {
        if (kind != Kind.GITHUB) return this;
        return new ClassAccess(owner, repo, token, fingerprint, base);
    }

    /** Gleicher Speicher mit anderem Fingerprint (nach dem Einrichten). */
    public ClassAccess withFingerprint(String newFingerprint) {
        return kind == Kind.GITHUB ? new ClassAccess(owner, repo, token, newFingerprint, apiBase)
                : new ClassAccess(kind, location, user, token, newFingerprint);
    }

    String token() {
        return token;
    }

    /** Öffnet den Speicher dieser Klasse. */
    public ClassStore openStore() {
        return switch (kind) {
            case GITHUB -> new GitHubStore(apiBase, owner, repo, token);
            case FOLDER -> new FolderStore(java.nio.file.Path.of(location));
            case WEBDAV -> new WebDavStore(location, user, token);
        };
    }

    /** Der Klassencode zum Weitergeben (enthält Token bzw. App-Passwort!). */
    public String encode() {
        if (kind == Kind.GITHUB) {
            String body = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    (owner + "\n" + repo + "\n" + token + "\n" + fingerprint).getBytes(StandardCharsets.UTF_8));
            return PREFIX + body + "-" + check(PREFIX + body);
        }
        String text = kind == Kind.FOLDER ? kind.code + "\n" + location + "\n" + fingerprint
                : kind.code + "\n" + location + "\n" + user + "\n" + token + "\n" + fingerprint;
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        return PREFIX2 + body + "-" + check(PREFIX2 + body);
    }

    /** Liest einen Klassencode (CA1 oder CA2); Leerzeichen und Zeilenumbrüche (aus dem Kopieren) sind erlaubt. */
    public static ClassAccess parse(String code) {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("Bitte den Klassencode eingeben.");
        String text = code.replaceAll("\\s+", "");
        String prefix = text.startsWith(PREFIX) ? PREFIX : text.startsWith(PREFIX2) ? PREFIX2 : null;
        if (prefix == null) {
            throw new IllegalArgumentException("Das ist kein CodeAtlas-Klassencode (er beginnt mit CA1- oder CA2-).");
        }
        int dash = text.lastIndexOf('-');
        if (dash <= prefix.length() - 1 || text.length() - dash - 1 != 4) {
            throw new IllegalArgumentException("Der Klassencode ist unvollständig. Bitte komplett kopieren.");
        }
        String body = text.substring(0, dash);
        if (!check(body).equalsIgnoreCase(text.substring(dash + 1))) {
            throw new IllegalArgumentException("Die Prüfziffer des Klassencodes stimmt nicht. Tippfehler oder unvollständig kopiert?");
        }
        String decoded;
        try {
            decoded = new String(Base64.getUrlDecoder().decode(body.substring(prefix.length())), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Der Klassencode ist beschädigt.");
        }
        String[] parts = decoded.split("\n", -1);
        if (prefix.equals(PREFIX)) {
            if (parts.length != 4) throw new IllegalArgumentException("Der Klassencode ist beschädigt.");
            return new ClassAccess(parts[0], parts[1], parts[2], parts[3]);
        }
        if (parts.length == 3 && parts[0].equals(Kind.FOLDER.code)) return folder(parts[1], parts[2]);
        if (parts.length == 5 && parts[0].equals(Kind.WEBDAV.code)) return webdav(parts[1], parts[2], parts[3], parts[4]);
        if (parts.length >= 1 && !parts[0].equals(Kind.FOLDER.code) && !parts[0].equals(Kind.WEBDAV.code)) {
            throw new IllegalArgumentException("Dieser Klassencode stammt aus einer neueren CodeAtlas-Version. Bitte CodeAtlas aktualisieren.");
        }
        throw new IllegalArgumentException("Der Klassencode ist beschädigt.");
    }

    private static String check(String text) {
        var crc = new CRC32();
        crc.update(text.getBytes(StandardCharsets.UTF_8));
        long value = crc.getValue();
        var out = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            out.append(CHECK_ALPHABET.charAt((int) (value & 31)));
            value >>= 5;
        }
        return out.toString();
    }

    /** Beschreibung ohne Geheimnisse. */
    public String describe() {
        return switch (kind) {
            case GITHUB -> "GitHub-Repository " + repoName();
            case FOLDER -> "Ordner " + location;
            case WEBDAV -> "WebDAV " + location.replaceFirst("(?i)^https?://", "");
        };
    }

    @Override
    public String toString() {
        return "Klasse " + (kind == Kind.GITHUB ? repoName() : describe());
    }
}
