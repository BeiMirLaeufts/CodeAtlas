package codeatlas.school.online;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/** Kryptographische Bausteine: PBKDF2, AES-GCM, hybride Verschlüsselung (X25519 + HKDF + AES-GCM), Ed25519. */
final class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int X25519_PUB_LEN = 44;

    private Crypto() {}

    /** Entschlüsselung oder Prüfung ist fehlgeschlagen (falsches Passwort, Manipulation). */
    static final class CryptoException extends Exception {
        CryptoException(String message) {
            super(message);
        }
    }

    record Keys(KeyPair enc, KeyPair sign) {
        static Keys generate() {
            return new Keys(Crypto.keyPair("X25519"), Crypto.keyPair("Ed25519"));
        }

        byte[] encPublic() {
            return enc.getPublic().getEncoded();
        }

        byte[] signPublic() {
            return sign.getPublic().getEncoded();
        }

        /** Beide privaten Schlüssel (PKCS#8) hintereinander mit Längenpräfix. */
        byte[] privateBlob() {
            byte[] a = enc.getPrivate().getEncoded();
            byte[] b = sign.getPrivate().getEncoded();
            var out = new java.io.ByteArrayOutputStream();
            out.write(a.length >> 8);
            out.write(a.length);
            out.writeBytes(a);
            out.writeBytes(b);
            return out.toByteArray();
        }

        static Keys fromBlob(byte[] publicEnc, byte[] publicSign, byte[] blob) throws CryptoException {
            try {
                int len = (blob[0] & 0xff) << 8 | blob[1] & 0xff;
                byte[] a = Arrays.copyOfRange(blob, 2, 2 + len);
                byte[] b = Arrays.copyOfRange(blob, 2 + len, blob.length);
                return new Keys(new KeyPair(publicKey("X25519", publicEnc), privateKey("X25519", a)),
                        new KeyPair(publicKey("Ed25519", publicSign), privateKey("Ed25519", b)));
            } catch (RuntimeException | GeneralSecurityException exception) {
                throw new CryptoException("Schlüssel beschädigt.");
            }
        }
    }

    static KeyPair keyPair(String algorithm) {
        try {
            return KeyPairGenerator.getInstance(algorithm).generateKeyPair();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static PublicKey publicKey(String algorithm, byte[] encoded) throws GeneralSecurityException {
        return KeyFactory.getInstance(algorithm).generatePublic(new X509EncodedKeySpec(encoded));
    }

    static PrivateKey privateKey(String algorithm, byte[] encoded) throws GeneralSecurityException {
        return KeyFactory.getInstance(algorithm).generatePrivate(new PKCS8EncodedKeySpec(encoded));
    }

    // ---- Zufall, Kodierung ----

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    static int randomInt(int bound) {
        return RANDOM.nextInt(bound);
    }

    static String b64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    static byte[] unb64(String text) throws CryptoException {
        try {
            return Base64.getDecoder().decode(text);
        } catch (IllegalArgumentException exception) {
            throw new CryptoException("Ungültige Kodierung.");
        }
    }

    static boolean equal(byte[] a, byte[] b) {
        return MessageDigest.isEqual(a, b);
    }

    static byte[] sha256(byte[]... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (byte[] part : parts) digest.update(part);
            return digest.digest();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    // ---- Passwort ----

    /** PBKDF2-HMAC-SHA256 über das Passwort, 32 Byte Hauptschlüssel. */
    static byte[] master(String password, byte[] salt, int iterations) {
        char[] chars = password.toCharArray();
        var spec = new PBEKeySpec(chars, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\0');
        }
    }

    static byte[] hmac(byte[] key, String label) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(utf8(label));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    // ---- AES-GCM (Ausgabe: Nonce 12 Byte + Chiffrat + Tag) ----

    static byte[] aesEncrypt(byte[] key, byte[] aad, byte[] plain) {
        try {
            byte[] nonce = random(12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(aad);
            byte[] body = cipher.doFinal(plain);
            byte[] out = new byte[12 + body.length];
            System.arraycopy(nonce, 0, out, 0, 12);
            System.arraycopy(body, 0, out, 12, body.length);
            return out;
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static byte[] aesDecrypt(byte[] key, byte[] aad, byte[] blob, int offset) throws CryptoException {
        try {
            if (blob.length < offset + 12 + 16) throw new CryptoException("Daten zu kurz.");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, blob, offset, 12));
            cipher.updateAAD(aad);
            return cipher.doFinal(blob, offset + 12, blob.length - offset - 12);
        } catch (AEADBadTagException exception) {
            throw new CryptoException("Entschlüsselung fehlgeschlagen (falsches Passwort oder manipuliert).");
        } catch (GeneralSecurityException exception) {
            throw new CryptoException("Entschlüsselung fehlgeschlagen.");
        }
    }

    // ---- Hybrid: flüchtiger X25519-Schlüssel + HKDF-SHA256 + AES-256-GCM ----

    /** Ausgabe: flüchtiger öffentlicher Schlüssel (44 Byte) + Nonce + Chiffrat. */
    static byte[] seal(byte[] recipientPublic, byte[] aad, byte[] plain) throws CryptoException {
        try {
            KeyPair ephemeral = keyPair("X25519");
            byte[] ephPub = ephemeral.getPublic().getEncoded();
            byte[] key = deriveKey(ephemeral.getPrivate(), publicKey("X25519", recipientPublic), ephPub, recipientPublic);
            byte[] body = aesEncrypt(key, aad, plain);
            byte[] out = new byte[ephPub.length + body.length];
            System.arraycopy(ephPub, 0, out, 0, ephPub.length);
            System.arraycopy(body, 0, out, ephPub.length, body.length);
            return out;
        } catch (GeneralSecurityException exception) {
            throw new CryptoException("Verschlüsselung fehlgeschlagen (ungültiger Schlüssel).");
        }
    }

    static byte[] open(KeyPair recipient, byte[] aad, byte[] blob) throws CryptoException {
        try {
            if (blob.length < X25519_PUB_LEN + 28) throw new CryptoException("Daten zu kurz.");
            byte[] ephPub = Arrays.copyOfRange(blob, 0, X25519_PUB_LEN);
            byte[] key = deriveKey(recipient.getPrivate(), publicKey("X25519", ephPub), ephPub,
                    recipient.getPublic().getEncoded());
            return aesDecrypt(key, aad, blob, X25519_PUB_LEN);
        } catch (GeneralSecurityException exception) {
            throw new CryptoException("Entschlüsselung fehlgeschlagen.");
        }
    }

    private static byte[] deriveKey(PrivateKey own, PublicKey other, byte[] ephPub, byte[] recipientPub)
            throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(own);
        agreement.doPhase(other, true);
        byte[] secret = agreement.generateSecret();
        // HKDF-SHA256 (Extract mit Salt = SHA-256(ephPub|recipientPub), Expand ein Block)
        byte[] salt = sha256(ephPub, recipientPub);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(secret);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(utf8("CodeAtlas school v1"));
        mac.update((byte) 1);
        return mac.doFinal();
    }

    // ---- Signatur Ed25519 ----

    static byte[] sign(PrivateKey key, byte[] data) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(key);
            signature.update(data);
            return signature.sign();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static boolean verify(byte[] publicKey, byte[] data, byte[] sig) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(publicKey("Ed25519", publicKey));
            signature.update(data);
            return signature.verify(sig);
        } catch (GeneralSecurityException | RuntimeException exception) {
            return false;
        }
    }

    /** Kurzer Fingerprint zweier öffentlicher Schlüssel (16 Zeichen base64url). */
    static String fingerprint(byte[] encPub, byte[] signPub) {
        byte[] hash = sha256(utf8("ca-fp-v1"), encPub, signPub);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(hash, 12));
    }
}
