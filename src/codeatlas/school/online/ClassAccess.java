package codeatlas.school.online;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.CRC32;

/**
 * Zugang zu einer Klasse: Repository (owner/repo), ein auf dieses Repository begrenztes GitHub-Token und der
 * Fingerprint des Lehrkraft-Schlüssels. Als "Klassencode" ausgegeben: {@code CA1-<base64url>-<Prüfzeichen>}.
 * Das Token erscheint nie in {@link #toString()}, nur in {@link #encode()}.
 */
public final class ClassAccess {
    private static final String PREFIX = "CA1-";
    private static final String CHECK_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private final String owner;
    private final String repo;
    private final String token;
    private final String fingerprint;
    private final String apiBase;

    public ClassAccess(String owner, String repo, String token, String fingerprint) {
        this(owner, repo, token, fingerprint, GitHubStore.DEFAULT_API);
    }

    private ClassAccess(String owner, String repo, String token, String fingerprint, String apiBase) {
        this.owner = clean(owner, "Besitzer");
        this.repo = clean(repo, "Repository");
        if (token == null || token.isBlank() || token.chars().anyMatch(c -> c <= ' ' || c > '~')) {
            throw new IllegalArgumentException("Das Token fehlt oder enthält ungültige Zeichen.");
        }
        this.token = token;
        if (fingerprint == null || !fingerprint.matches("[A-Za-z0-9_-]{8,64}")) {
            throw new IllegalArgumentException("Der Schlüssel-Fingerprint fehlt oder ist ungültig.");
        }
        this.fingerprint = fingerprint;
        this.apiBase = apiBase;
    }

    private static String clean(String value, String what) {
        if (value == null || !value.strip().matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException(what + " fehlt oder enthält ungültige Zeichen.");
        }
        return value.strip();
    }

    public String owner() {
        return owner;
    }

    public String repo() {
        return repo;
    }

    /** "owner/repo". */
    public String repoName() {
        return owner + "/" + repo;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public String apiBase() {
        return apiBase;
    }

    /** Gleicher Zugang, aber mit anderer API-Adresse (GitHub Enterprise, Tests). Die Adresse steht nicht im Klassencode. */
    public ClassAccess withApiBase(String base) {
        return new ClassAccess(owner, repo, token, fingerprint, base);
    }

    String token() {
        return token;
    }

    /** Öffnet den GitHub-Speicher dieser Klasse. */
    public ClassStore openStore() {
        return new GitHubStore(apiBase, owner, repo, token);
    }

    /** Der Klassencode zum Weitergeben (enthält das Token!). */
    public String encode() {
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (owner + "\n" + repo + "\n" + token + "\n" + fingerprint).getBytes(StandardCharsets.UTF_8));
        return PREFIX + body + "-" + check(PREFIX + body);
    }

    /** Liest einen Klassencode; Leerzeichen und Zeilenumbrüche (aus dem Kopieren) sind erlaubt. */
    public static ClassAccess parse(String code) {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("Bitte den Klassencode eingeben.");
        String text = code.replaceAll("\\s+", "");
        if (!text.startsWith(PREFIX)) {
            throw new IllegalArgumentException("Das ist kein CodeAtlas-Klassencode (er beginnt mit CA1-).");
        }
        int dash = text.lastIndexOf('-');
        if (dash <= PREFIX.length() - 1 || text.length() - dash - 1 != 4) {
            throw new IllegalArgumentException("Der Klassencode ist unvollständig. Bitte komplett kopieren.");
        }
        String body = text.substring(0, dash);
        if (!check(body).equalsIgnoreCase(text.substring(dash + 1))) {
            throw new IllegalArgumentException("Die Prüfziffer des Klassencodes stimmt nicht. Tippfehler oder unvollständig kopiert?");
        }
        String decoded;
        try {
            decoded = new String(Base64.getUrlDecoder().decode(body.substring(PREFIX.length())), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Der Klassencode ist beschädigt.");
        }
        String[] parts = decoded.split("\n", -1);
        if (parts.length != 4) throw new IllegalArgumentException("Der Klassencode ist beschädigt.");
        return new ClassAccess(parts[0], parts[1], parts[2], parts[3]);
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

    @Override
    public String toString() {
        return "Klasse " + repoName();
    }
}
