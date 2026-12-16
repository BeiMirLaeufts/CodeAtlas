package codeatlas.school.online;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import codeatlas.school.Profile;
import codeatlas.school.Role;

/**
 * Schüler-Konten und Anmeldung.
 * <ul>
 *   <li>Statisch: {@link #login} (alle Rollen), Passwort-Generator, Zugangsblätter.</li>
 *   <li>Mit einer Lehrkraft-{@link Session}: Konten anlegen, importieren, zurücksetzen, sperren, löschen, auflisten.</li>
 * </ul>
 * Startpasswörter stehen nur in den Rückgabewerten ({@link Created}) und werden nirgends gespeichert.
 */
public final class Accounts {
    /** Reservierter Benutzername der Lehrkraft beim Login. */
    public static final String TEACHER_USER = "lehrkraft";
    private static final String USER_PATTERN = "[a-z0-9][a-z0-9._-]{1,31}";
    private static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // ohne 0 O 1 I
    private static final Object ATTEMPTS_LOCK = new Object();

    private final Session teacher;

    public Accounts(Session teacher) {
        if (teacher.role() != Role.LEHRER) throw new IllegalArgumentException("Konten verwaltet nur die Lehrkraft.");
        this.teacher = teacher;
    }

    Session teacher() {
        return teacher;
    }

    /** Ein neu angelegtes Konto samt Startpasswort (nur hier sichtbar; toString zeigt es nicht). */
    public record Created(String user, String displayName, String startPassword) {
        @Override
        public String toString() {
            return "Konto " + user + " (" + displayName + ")";
        }
    }

    /** Ein vorhandenes Konto (ohne Geheimnisse). {@code valid} = Lehrkraft-Signatur stimmt. */
    public record Info(String user, String displayName, boolean disabled, boolean mustChangePassword, boolean valid) {}

    /** Ergebnis eines Listenimports: angelegte Konten und Hinweise je übersprungener Zeile. */
    public record ImportResult(List<Created> created, List<String> problems) {}

    // ---- Anmeldung ----

    /** Anmeldung über den Klassencode. Netzfehler: {@link StoreException} (kind OFFLINE ...). */
    public static Session login(ClassAccess access, String user, String password) throws IOException, LoginException {
        return login(access.openStore(), access.repoName(), access.fingerprint(), user, password);
    }

    /** Anmeldung über einen beliebigen Speicher (Tests, Ordner-Betrieb). {@code repoName} benennt die Klasse lokal. */
    public static Session login(ClassStore store, String repoName, String fingerprint, String user, String password)
            throws IOException, LoginException {
        String name = user == null ? "" : user.strip().toLowerCase(Locale.ROOT);
        if (name.isEmpty() || password == null || password.isEmpty()) {
            throw new LoginException(LoginException.Reason.WRONG_CREDENTIALS, LoginException.GENERIC);
        }
        String key = repoName + "|" + name;
        long lockedFor = lockedMillis(key);
        if (lockedFor > 0) {
            throw new LoginException(LoginException.Reason.LOCKED, "Zu viele Fehlversuche. Bitte in " + Math.max(1, (lockedFor + 59_999) / 60_000)
                    + " Minute(n) erneut versuchen. (Diese Sperre gilt nur auf diesem Rechner.)");
        }
        ClassInfo info = ClassInfo.load(store, fingerprint);
        Session session = name.equals(TEACHER_USER) ? teacherLogin(store, repoName, info, password)
                : studentLogin(store, repoName, info, name, password, key);
        if (session == null) throw fail(key);
        clearFailures(key);
        if (session.role() == Role.LEHRER) {
            try {
                new Accounts(session).migrateNames();
            } catch (IOException | RuntimeException exception) {
                // Migration beim nächsten Login erneut versuchen; Anmeldung nicht blockieren.
            }
        }
        return session;
    }

    private static Session teacherLogin(ClassStore store, String repoName, ClassInfo info, String password)
            throws IOException, LoginException {
        Crypto.Keys keys = TeacherKeys.load(TeacherKeys.file(repoName), info.fingerprint(), password);
        if (keys == null) return null;
        return new Session(Role.LEHRER, TEACHER_USER, "Lehrkraft", store, info, keys, repoName, false);
    }

    private static Session studentLogin(ClassStore store, String repoName, ClassInfo info, String user, String password,
                                        String key) throws IOException, LoginException {
        Optional<AccountFile> found = user.matches(USER_PATTERN) ? AccountFile.read(store, user) : Optional.empty();
        if (found.isEmpty()) {
            Crypto.master(password, new byte[16], Math.max(Security.iterations, 1)); // gleiche Rechenzeit wie bei echten Konten
            return null;
        }
        AccountFile account = found.get();
        if (!account.user.equals(user) || !account.signatureValid(info)) {
            throw new LoginException(LoginException.Reason.TAMPERED, "Dieses Konto wurde verändert oder ist ungültig. "
                    + "Bitte die Lehrkraft informieren.");
        }
        if (account.iterations < Security.minIterations) {
            throw new LoginException(LoginException.Reason.TAMPERED, "Dieses Konto ist unsicher gespeichert. "
                    + "Bitte die Lehrkraft informieren.");
        }
        byte[] master = Crypto.master(password, account.salt, account.iterations);
        if (!Crypto.equal(Crypto.hmac(master, "auth"), account.authHash)) return null;
        Crypto.Keys keys;
        try {
            byte[] blob = Crypto.aesDecrypt(Crypto.hmac(master, "wrap"), account.wrapAad(), account.wrapped, 0);
            keys = Crypto.Keys.fromBlob(account.encPub, account.signPub, blob);
        } catch (Crypto.CryptoException exception) {
            return null;
        }
        if (account.disabled) {
            throw new LoginException(LoginException.Reason.DISABLED, "Dieses Konto ist gesperrt. Bitte die Lehrkraft fragen.");
        }
        String own = account.nameForSelf(keys);
        return new Session(Role.SCHUELER, user, own.isEmpty() ? user : own, store, info, keys, repoName, account.mustChange);
    }

    private static LoginException fail(String key) {
        long delay = recordFailure(key);
        if (delay > 0) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        return new LoginException(LoginException.Reason.WRONG_CREDENTIALS, LoginException.GENERIC);
    }

    // ---- lokale Fehlversuche (nur auf diesem Rechner) ----

    private static Path attemptsFile() {
        return Profile.home().resolve("school").resolve("attempts.json");
    }

    private static Map<String, Object> loadAttempts() {
        try {
            Path file = attemptsFile();
            return Files.isRegularFile(file) ? Json.parseObject(Files.readString(file, StandardCharsets.UTF_8))
                    : new LinkedHashMap<>();
        } catch (IOException | RuntimeException exception) {
            return new LinkedHashMap<>();
        }
    }

    private static void storeAttempts(Map<String, Object> map) {
        try {
            Files.createDirectories(attemptsFile().getParent());
            Files.writeString(attemptsFile(), Json.write(map), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            // Nur ein Komfortschutz; ohne Schreibrecht entfällt die lokale Sperre.
        }
    }

    private static long lockedMillis(String key) {
        synchronized (ATTEMPTS_LOCK) {
            long until = Json.num(Json.obj(loadAttempts(), key), "until", 0);
            return Math.max(0, until - System.currentTimeMillis());
        }
    }

    /** Zählt einen Fehlversuch; Rückgabe: Wartezeit in ms. */
    private static long recordFailure(String key) {
        synchronized (ATTEMPTS_LOCK) {
            Map<String, Object> all = loadAttempts();
            Map<String, Object> entry = Json.obj(all, key);
            long count = Json.num(entry, "n", 0) + 1;
            var next = new LinkedHashMap<String, Object>();
            next.put("n", count);
            if (count >= Security.maxFailures) {
                next.put("until", System.currentTimeMillis() + Security.lockMillis);
                next.put("n", 0);
            }
            all.put(key, next);
            storeAttempts(all);
            return Math.min(8000, Security.failDelayMs << Math.min(count - 1, 4));
        }
    }

    private static void clearFailures(String key) {
        synchronized (ATTEMPTS_LOCK) {
            Map<String, Object> all = loadAttempts();
            if (all.remove(key) != null) storeAttempts(all);
        }
    }

    // ---- Passwörter ----

    /** Zufälliges, gut lesbares Startpasswort: drei Vierergruppen ohne verwechselbare Zeichen, z. B. K7MR-4TXC-9WQH (60 Bit). */
    public static String generatePassword() {
        var out = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) out.append('-');
            out.append(PASSWORD_ALPHABET.charAt(Crypto.randomInt(PASSWORD_ALPHABET.length())));
        }
        return out.toString();
    }

    /** Setzt Salt, Hash und verpackten Schlüssel neu (Schlüssel bleiben gleich). */
    static void setPassword(AccountFile account, String password, byte[] privateBlob) {
        account.iterations = Security.iterations;
        account.salt = Crypto.random(16);
        byte[] master = Crypto.master(password, account.salt, account.iterations);
        account.authHash = Crypto.hmac(master, "auth");
        account.wrapped = Crypto.aesEncrypt(Crypto.hmac(master, "wrap"), account.wrapAad(), privateBlob);
    }

    // ---- Verwaltung durch die Lehrkraft ----

    /**
     * Legt ein Schülerkonto an.
     *
     * @param user          Benutzername (a-z, 0-9, Punkt, Strich; 2 bis 32 Zeichen) oder null: nächstes freies Pseudonym (s01, s02, …)
     * @param startPassword Startpasswort (mindestens 8 Zeichen) oder null: wird erzeugt
     * @throws IllegalArgumentException Name ungültig oder schon vergeben
     */
    public Created create(String displayName, String user, String startPassword) throws IOException {
        String name = displayName == null ? "" : displayName.strip();
        if (name.isEmpty() || name.length() > 80 || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Bitte einen Namen (höchstens 80 Zeichen) angeben.");
        }
        String id = user == null || user.isBlank() ? suggestUser(name, existingUsers()) : user.strip().toLowerCase(Locale.ROOT);
        if (!id.matches(USER_PATTERN) || id.equals(TEACHER_USER)) {
            throw new IllegalArgumentException("Der Benutzername \"" + id + "\" ist ungültig (erlaubt: Kleinbuchstaben a-z, Ziffern, . _ -, 2 bis 32 Zeichen).");
        }
        String password = startPassword == null || startPassword.isEmpty() ? generatePassword() : startPassword;
        if (password.length() < Security.MIN_PASSWORD) {
            throw new IllegalArgumentException("Das Passwort muss mindestens " + Security.MIN_PASSWORD + " Zeichen lang sein.");
        }
        Crypto.Keys keys = Crypto.Keys.generate();
        var account = new AccountFile();
        account.user = id;
        account.displayName = name;
        account.mustChange = true;
        account.encPub = keys.encPublic();
        account.signPub = keys.signPublic();
        setPassword(account, password, keys.privateBlob());
        try {
            account.escrow = Crypto.seal(teacher.info().encPub(), account.escrowAad(), keys.privateBlob());
        } catch (Crypto.CryptoException exception) {
            throw new IOException("Treuhandkopie des Schlüssels fehlgeschlagen.");
        }
        account.teacherSig = Crypto.sign(teacher.keys().sign().getPrivate(), account.signedText());
        try {
            teacher.store().write(AccountFile.path(id), account.toBytes(teacher.info().encPub()), "CodeAtlas: Konto angelegt", null);
        } catch (ConflictException exception) {
            throw new IllegalArgumentException("Den Benutzernamen \"" + id + "\" gibt es schon.");
        }
        return new Created(id, name, password);
    }

    /** Setzt ein neues zufälliges Startpasswort; das Konto muss beim nächsten Login ein neues wählen. */
    public Created resetPassword(String user) throws IOException {
        String password = generatePassword();
        var result = new Created[1];
        teacher.store().update(AccountFile.path(user), "CodeAtlas: Konto aktualisiert", current -> {
            if (current.isEmpty()) throw new IllegalArgumentException("Das Konto \"" + user + "\" gibt es nicht.");
            try {
                AccountFile account = AccountFile.parse(new ClassStore.Stored(current.get(), ""));
                byte[] blob = Crypto.open(teacher.keys().enc(), account.escrowAad(), account.escrow);
                setPassword(account, password, blob);
                account.mustChange = true;
                result[0] = new Created(account.user, account.nameFor(teacher.keys()), password);
                return Optional.of(account.toBytes(teacher.info().encPub()));
            } catch (Crypto.CryptoException | IOException exception) {
                throw new IllegalStateException("Das Konto lässt sich nicht zurücksetzen (Treuhandkopie unlesbar).");
            }
        });
        return result[0];
    }

    public void setDisabled(String user, boolean disabled) throws IOException {
        teacher.store().update(AccountFile.path(user), "CodeAtlas: Konto aktualisiert", current -> {
            if (current.isEmpty()) throw new IllegalArgumentException("Das Konto \"" + user + "\" gibt es nicht.");
            try {
                AccountFile account = AccountFile.parse(new ClassStore.Stored(current.get(), ""));
                account.disabled = disabled;
                return Optional.of(account.toBytes(teacher.info().encPub()));
            } catch (IOException exception) {
                throw new IllegalStateException(exception.getMessage());
            }
        });
    }

    /** Löscht das Konto (Abgaben und Rückmeldungen bleiben im Repository erhalten). */
    public void delete(String user) throws IOException {
        teacher.store().delete(AccountFile.path(user), "CodeAtlas: Konto gelöscht", ClassStore.ANY);
    }

    /**
     * Datenschutz-Migration: Konten im alten Format (Anzeigename im Klartext) werden neu geschrieben, der Name
     * verschlüsselt (an Lehrkraft und Konto) und der Klartext entfernt. Läuft automatisch nach jedem Lehrkraft-Login.
     *
     * @return Zahl der umgestellten Konten
     */
    public int migrateNames() throws IOException {
        int changed = 0;
        for (ClassStore.Entry entry : teacher.store().list("accounts")) {
            if (entry.directory() || !entry.name().endsWith(".json")) continue;
            boolean[] did = new boolean[1];
            teacher.store().update(entry.path(), "CodeAtlas: Konto aktualisiert", current -> {
                if (current.isEmpty()) return null;
                try {
                    AccountFile account = AccountFile.parse(new ClassStore.Stored(current.get(), ""));
                    if (!account.legacyName) return null;
                    did[0] = true;
                    return Optional.of(account.toBytes(teacher.info().encPub()));
                } catch (IOException damaged) {
                    return null;
                }
            });
            if (did[0]) changed++;
        }
        return changed;
    }

    public List<Info> list() throws IOException {
        var result = new ArrayList<Info>();
        for (ClassStore.Entry entry : teacher.store().list("accounts")) {
            if (entry.directory() || !entry.name().endsWith(".json")) continue;
            Optional<ClassStore.Stored> stored = teacher.store().read(entry.path());
            if (stored.isEmpty()) continue;
            try {
                AccountFile account = AccountFile.parse(stored.get());
                result.add(new Info(account.user, account.nameFor(teacher.keys()), account.disabled, account.mustChange,
                        account.signatureValid(teacher.info())));
            } catch (IOException exception) {
                result.add(new Info(entry.name().replace(".json", ""), "(beschädigt)", false, false, false));
            }
        }
        result.sort(java.util.Comparator.comparing(Info::user));
        return result;
    }

    private Set<String> existingUsers() throws IOException {
        var users = new HashSet<String>();
        for (ClassStore.Entry entry : teacher.store().list("accounts")) {
            if (entry.name().endsWith(".json")) users.add(entry.name().substring(0, entry.name().length() - 5));
        }
        return users;
    }

    /**
     * Importiert eine Klassenliste. Eine Zeile je Person: {@code Anzeigename[;Benutzername[;Startpasswort]]}
     * (Trenner Semikolon oder Tabulator; Kommas gehören zum Namen). Kopfzeile, leere Zeilen und {@code #}-Zeilen werden
     * übersprungen. Fehlerhafte oder doppelte Zeilen landen als Hinweis in {@code problems}.
     */
    public ImportResult importList(String text) throws IOException {
        var created = new ArrayList<Created>();
        var problems = new ArrayList<String>();
        int lineNo = 0;
        for (String raw : text.replace("﻿", "").split("\\R")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("[;\t]", -1);
            if (lineNo == 1 && parts[0].strip().matches("(?i)name|anzeigename|sch(ü|ue)ler(in)?")) continue;
            String name = parts[0].strip();
            String user = parts.length > 1 ? parts[1].strip() : "";
            String password = parts.length > 2 ? parts[2].strip() : "";
            try {
                created.add(create(name, user.isEmpty() ? null : user, password.isEmpty() ? null : password));
            } catch (IllegalArgumentException exception) {
                problems.add("Zeile " + lineNo + ": " + exception.getMessage());
            }
        }
        return new ImportResult(created, problems);
    }

    /**
     * Vorschlag für eine Benutzerkennung: ein Pseudonym ohne Bezug zum Namen ("s01", "s02", …), die nächste freie
     * Nummer. Die Kennung ist für alle mit Klassencode lesbar; Klarnamen gehören dort nicht hinein. Der Name wird
     * nur noch für die Signatur der Methode übergeben und nicht verwendet.
     */
    public static String suggestUser(String displayName, Set<String> taken) {
        for (int n = 1; ; n++) {
            String candidate = n < 100 ? String.format(Locale.ROOT, "s%02d", n) : "s" + n;
            if (!taken.contains(candidate)) return candidate;
        }
    }

    // ---- Zugangsblätter ----

    /** Zugangsblatt als Text, ein Block je Person (zum Drucken und Zerschneiden). Enthält den Klassencode samt Token! */
    public static String accessSheet(List<Created> accounts, ClassAccess access) {
        var out = new StringBuilder();
        String code = access.encode();
        for (Created account : accounts) {
            out.append("CodeAtlas Schulmodus – Zugangsdaten\n")
                    .append("Name:          ").append(account.displayName()).append('\n')
                    .append("Benutzername:  ").append(account.user()).append('\n')
                    .append("Startpasswort: ").append(account.startPassword()).append('\n')
                    .append("Klassencode:   ").append(code).append('\n')
                    .append("Beim ersten Anmelden wählst du ein eigenes Passwort. Gib diesen Zettel nicht weiter.\n")
                    .append("------------------------------------------------------------\n");
        }
        return out.toString();
    }

    /** Zugangsblatt als CSV (Semikolon, UTF-8 mit BOM für Excel): Name;Benutzername;Startpasswort;Klassencode. */
    public static String accessSheetCsv(List<Created> accounts, ClassAccess access) {
        var out = new StringBuilder("﻿Name;Benutzername;Startpasswort;Klassencode\n");
        String code = access.encode();
        for (Created account : accounts) {
            out.append(cell(account.displayName())).append(';').append(raw(account.user())).append(';')
                    .append(raw(account.startPassword())).append(';').append(raw(code)).append('\n');
        }
        return out.toString();
    }

    private static String cell(String text) {
        return csv(!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0 ? "'" + text : text);
    }

    private static String raw(String text) {
        return csv(text);
    }

    private static String csv(String text) {
        String flat = text.replace("\r", " ").replace("\n", " ");
        return flat.contains(";") || flat.contains("\"") ? "\"" + flat.replace("\"", "\"\"") + "\"" : flat;
    }
}
