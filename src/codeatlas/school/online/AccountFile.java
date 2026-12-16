package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Inhalt von {@code accounts/<user>.json}. */
final class AccountFile {
    String user;
    String displayName = "";
    boolean disabled;
    boolean mustChange;
    int iterations;
    byte[] salt = new byte[0];
    byte[] authHash = new byte[0];
    byte[] encPub = new byte[0];
    byte[] signPub = new byte[0];
    byte[] wrapped = new byte[0];
    byte[] escrow = new byte[0];
    byte[] teacherSig = new byte[0];
    String created = "";
    String version; // Speicher-Version beim Lesen

    static String path(String user) {
        return "accounts/" + user + ".json";
    }

    /** Text, den die Lehrkraft signiert: Benutzer und öffentliche Schlüssel (Passwortwechsel ändert ihn nicht). */
    byte[] signedText() {
        return Crypto.utf8("ca-account-v1\n" + user + "\n" + Crypto.b64(encPub) + "\n" + Crypto.b64(signPub));
    }

    boolean signatureValid(ClassInfo info) {
        return Crypto.verify(info.signPub(), signedText(), teacherSig);
    }

    byte[] wrapAad() {
        return Crypto.utf8("ca-wrap\n" + user);
    }

    byte[] escrowAad() {
        return Crypto.utf8("ca-escrow\n" + user);
    }

    byte[] toBytes() {
        var map = new LinkedHashMap<String, Object>();
        map.put("format", 1);
        map.put("user", user);
        map.put("displayName", displayName);
        map.put("disabled", disabled);
        map.put("mustChangePassword", mustChange);
        map.put("kdf", "PBKDF2-HMAC-SHA256");
        map.put("iterations", iterations);
        map.put("salt", Crypto.b64(salt));
        map.put("authHash", Crypto.b64(authHash));
        map.put("encPub", Crypto.b64(encPub));
        map.put("signPub", Crypto.b64(signPub));
        map.put("wrappedPrivate", Crypto.b64(wrapped));
        map.put("escrow", Crypto.b64(escrow));
        map.put("teacherSignature", Crypto.b64(teacherSig));
        map.put("created", created.isEmpty() ? Instant.now().toString() : created);
        map.put("modified", Instant.now().toString());
        return Json.write(map).getBytes(StandardCharsets.UTF_8);
    }

    static Optional<AccountFile> read(ClassStore store, String user) throws IOException {
        Optional<ClassStore.Stored> stored = store.read(path(user));
        if (stored.isEmpty()) return Optional.empty();
        return Optional.of(parse(stored.get()));
    }

    static AccountFile parse(ClassStore.Stored stored) throws IOException {
        try {
            Map<String, Object> map = Json.parseObject(new String(stored.data(), StandardCharsets.UTF_8));
            var file = new AccountFile();
            file.user = Json.str(map, "user");
            file.displayName = Json.str(map, "displayName");
            file.disabled = Json.bool(map, "disabled");
            file.mustChange = Json.bool(map, "mustChangePassword");
            file.iterations = (int) Json.num(map, "iterations", 0);
            file.salt = Crypto.unb64(Json.str(map, "salt"));
            file.authHash = Crypto.unb64(Json.str(map, "authHash"));
            file.encPub = Crypto.unb64(Json.str(map, "encPub"));
            file.signPub = Crypto.unb64(Json.str(map, "signPub"));
            file.wrapped = Crypto.unb64(Json.str(map, "wrappedPrivate"));
            file.escrow = Crypto.unb64(Json.str(map, "escrow"));
            file.teacherSig = Crypto.unb64(Json.str(map, "teacherSignature"));
            file.created = Json.str(map, "created");
            file.version = stored.version();
            if (file.user.isEmpty()) throw new IllegalArgumentException("Benutzer fehlt");
            return file;
        } catch (IllegalArgumentException | Crypto.CryptoException exception) {
            throw new StoreException(StoreException.Kind.OTHER, "Eine Konto-Datei ist beschädigt.");
        }
    }
}
