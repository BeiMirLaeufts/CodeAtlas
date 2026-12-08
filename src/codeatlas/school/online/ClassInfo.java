package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Inhalt von {@code class.json}: Klassenname und die öffentlichen Lehrkraft-Schlüssel samt Fingerprint. */
record ClassInfo(String name, byte[] encPub, byte[] signPub, String fingerprint) {
    static final String PATH = "class.json";

    static ClassInfo create(String name, Crypto.Keys teacher) {
        return new ClassInfo(name, teacher.encPublic(), teacher.signPublic(),
                Crypto.fingerprint(teacher.encPublic(), teacher.signPublic()));
    }

    byte[] toBytes() {
        var map = new LinkedHashMap<String, Object>();
        map.put("format", 1);
        map.put("name", name);
        map.put("encPub", Crypto.b64(encPub));
        map.put("signPub", Crypto.b64(signPub));
        map.put("fingerprint", fingerprint);
        map.put("created", Instant.now().toString());
        return Json.write(map).getBytes(StandardCharsets.UTF_8);
    }

    /** Liest class.json und prüft, dass die Schlüssel zum erwarteten Fingerprint (aus dem Klassencode) passen. */
    static ClassInfo load(ClassStore store, String expectedFingerprint) throws IOException {
        Optional<ClassStore.Stored> stored = store.read(PATH);
        if (stored.isEmpty()) {
            throw new StoreException(StoreException.Kind.NOT_FOUND,
                    "Dieses Repository ist noch nicht für CodeAtlas eingerichtet (class.json fehlt).");
        }
        try {
            Map<String, Object> map = Json.parseObject(new String(stored.get().data(), StandardCharsets.UTF_8));
            byte[] enc = Crypto.unb64(Json.str(map, "encPub"));
            byte[] sign = Crypto.unb64(Json.str(map, "signPub"));
            String fingerprint = Crypto.fingerprint(enc, sign);
            if (!fingerprint.equals(expectedFingerprint)) {
                throw new StoreException(StoreException.Kind.OTHER, "Die Klassendaten im Repository passen nicht zum "
                        + "Klassencode (falscher Code oder das Repository wurde verändert). Bitte die Lehrkraft fragen.");
            }
            return new ClassInfo(Json.str(map, "name"), enc, sign, fingerprint);
        } catch (IllegalArgumentException | Crypto.CryptoException exception) {
            throw new StoreException(StoreException.Kind.OTHER, "Die Klassendaten (class.json) sind beschädigt.");
        }
    }
}
