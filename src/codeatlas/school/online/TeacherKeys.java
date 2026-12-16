package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

import codeatlas.school.Profile;

/** Lokale, passwortgeschützte Schlüsseldatei der Lehrkraft (~/.codeatlas/school/keys/owner__repo.teacher.json). */
final class TeacherKeys {
    private TeacherKeys() {}

    static Path file(String repoName) {
        return Profile.home().resolve("school").resolve("keys")
                .resolve(repoName.replace('/', '_') + ".teacher.json");
    }

    static void save(Path file, Crypto.Keys keys, String fingerprint, String password) throws IOException {
        byte[] salt = Crypto.random(16);
        int iterations = Security.iterations;
        byte[] master = Crypto.master(password, salt, iterations);
        byte[] wrapped = Crypto.aesEncrypt(Crypto.hmac(master, "wrap"), Crypto.utf8("ca-teacher\n" + fingerprint),
                keys.privateBlob());
        var map = new LinkedHashMap<String, Object>();
        map.put("format", 1);
        map.put("fingerprint", fingerprint);
        map.put("encPub", Crypto.b64(keys.encPublic()));
        map.put("signPub", Crypto.b64(keys.signPublic()));
        map.put("iterations", iterations);
        map.put("salt", Crypto.b64(salt));
        map.put("wrappedPrivate", Crypto.b64(wrapped));
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), ".schreiben", ".tmp");
        Files.writeString(temp, Json.write(map), StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(temp, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // z. B. Windows: Dateirechte des Benutzerordners gelten
        }
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Entschlüsselt die Schlüsseldatei; null bei falschem Passwort. */
    static Crypto.Keys load(Path file, String fingerprint, String password) throws IOException, LoginException {
        if (!Files.isRegularFile(file)) {
            throw new LoginException(LoginException.Reason.NO_TEACHER_KEY, "Auf diesem Rechner fehlt der Schlüssel der "
                    + "Lehrkraft. Bitte die Schlüsseldatei vom Einrichtungsrechner importieren.");
        }
        try {
            Map<String, Object> map = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            if (!fingerprint.equals(Json.str(map, "fingerprint"))) {
                throw new LoginException(LoginException.Reason.NO_TEACHER_KEY,
                        "Die Schlüsseldatei auf diesem Rechner gehört zu einer anderen Klasse.");
            }
            int iterations = (int) Json.num(map, "iterations", 0);
            if (iterations < Security.minIterations) throw new LoginException(LoginException.Reason.TAMPERED, "Schlüsseldatei ungültig.");
            byte[] master = Crypto.master(password, Crypto.unb64(Json.str(map, "salt")), iterations);
            byte[] blob = Crypto.aesDecrypt(Crypto.hmac(master, "wrap"), Crypto.utf8("ca-teacher\n" + fingerprint),
                    Crypto.unb64(Json.str(map, "wrappedPrivate")), 0);
            return Crypto.Keys.fromBlob(Crypto.unb64(Json.str(map, "encPub")), Crypto.unb64(Json.str(map, "signPub")), blob);
        } catch (Crypto.CryptoException | IllegalArgumentException exception) {
            return null;
        }
    }
}
