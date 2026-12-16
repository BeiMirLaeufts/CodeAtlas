package codeatlas.school.online;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import codeatlas.school.Profile;
import codeatlas.school.Role;

/**
 * Angemeldete Person (Ergebnis von {@link Accounts#login}). Hält den entschlüsselten privaten Schlüssel nur im
 * Arbeitsspeicher. {@link #backend()} liefert den Zugriff auf Aufgaben, Abgaben und Rückmeldungen.
 */
public final class Session {
    private final Role role;
    private final String user;
    private final String displayName;
    private final ClassStore store;
    private final ClassInfo info;
    private final Crypto.Keys keys;
    private final String repoName;
    private boolean mustChange;

    Session(Role role, String user, String displayName, ClassStore store, ClassInfo info, Crypto.Keys keys,
            String repoName, boolean mustChange) {
        this.role = role;
        this.user = user;
        this.displayName = displayName;
        this.store = store;
        this.info = info;
        this.keys = keys;
        this.repoName = repoName;
        this.mustChange = mustChange;
    }

    public Role role() {
        return role;
    }

    /** Benutzername (bei der Lehrkraft {@link Accounts#TEACHER_USER}). */
    public String user() {
        return user;
    }

    public String displayName() {
        return displayName;
    }

    public String className() {
        return info.name();
    }

    public String repoName() {
        return repoName;
    }

    public ClassStore store() {
        return store;
    }

    /** Wahr nach einem Start- oder zurückgesetzten Passwort: die Oberfläche soll {@link #changePassword} verlangen. */
    public boolean mustChangePassword() {
        return mustChange;
    }

    ClassInfo info() {
        return info;
    }

    Crypto.Keys keys() {
        return keys;
    }

    /** Ablage dieser Sitzung; zwischengespeicherte Daten liegen unter ~/.codeatlas/school/online/&lt;Klasse&gt;/&lt;Benutzer&gt;/. */
    public OnlineBackend backend() {
        return new OnlineBackend(this, Profile.home().resolve("school").resolve("online")
                .resolve(repoName.replace('/', '_')).resolve(user));
    }

    /**
     * Ändert das eigene Passwort (Schlüssel werden neu verpackt, die Schlüssel selbst bleiben gleich).
     *
     * @throws LoginException altes Passwort falsch
     * @throws IllegalArgumentException neues Passwort zu kurz oder unverändert
     */
    public void changePassword(String oldPassword, String newPassword) throws IOException, LoginException {
        if (newPassword == null || newPassword.length() < Security.MIN_PASSWORD) {
            throw new IllegalArgumentException("Das neue Passwort muss mindestens " + Security.MIN_PASSWORD + " Zeichen lang sein.");
        }
        if (newPassword.equals(oldPassword)) throw new IllegalArgumentException("Das neue Passwort muss anders sein als das alte.");
        if (newPassword.equalsIgnoreCase(user)) throw new IllegalArgumentException("Das Passwort darf nicht dem Benutzernamen gleichen.");
        if (role == Role.LEHRER) {
            Path file = TeacherKeys.file(repoName);
            if (TeacherKeys.load(file, info.fingerprint(), oldPassword) == null) {
                throw new LoginException(LoginException.Reason.WRONG_CREDENTIALS, "Das alte Passwort stimmt nicht.");
            }
            TeacherKeys.save(file, keys, info.fingerprint(), newPassword);
            return;
        }
        var failure = new LoginException[1];
        try {
            changeStudentPassword(oldPassword, newPassword, failure);
        } catch (java.io.UncheckedIOException wrapped) {
            throw wrapped.getCause();
        }
        if (failure[0] != null) throw failure[0];
        mustChange = false;
    }

    private void changeStudentPassword(String oldPassword, String newPassword, LoginException[] failure) throws IOException {
        store.update(AccountFile.path(user), "CodeAtlas: Konto aktualisiert", current -> {
            if (current.isEmpty()) {
                failure[0] = new LoginException(LoginException.Reason.WRONG_CREDENTIALS, LoginException.GENERIC);
                return null;
            }
            try {
                AccountFile account = AccountFile.parse(new ClassStore.Stored(current.get(), ""));
                byte[] master = Crypto.master(oldPassword, account.salt, account.iterations);
                if (!Crypto.equal(Crypto.hmac(master, "auth"), account.authHash)) {
                    failure[0] = new LoginException(LoginException.Reason.WRONG_CREDENTIALS, "Das alte Passwort stimmt nicht.");
                    return null;
                }
                Accounts.setPassword(account, newPassword, keys.privateBlob());
                account.mustChange = false;
                return Optional.of(account.toBytes(info.encPub()));
            } catch (IOException exception) {
                throw new java.io.UncheckedIOException(exception);
            }
        });
    }

    @Override
    public String toString() {
        return "Sitzung " + user + " (" + role + ") in " + repoName;
    }

    /** Hilfe für Tests: gleicher privater Schlüssel? */
    boolean sameKeys(Session other) {
        return Arrays.equals(keys.privateBlob(), other.keys.privateBlob());
    }
}
