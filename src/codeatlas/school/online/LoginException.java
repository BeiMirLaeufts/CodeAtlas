package codeatlas.school.online;

/**
 * Anmeldung fehlgeschlagen. Bei falschem Benutzernamen oder Passwort immer dieselbe Meldung
 * ("Benutzername oder Passwort stimmt nicht"), damit man keine Benutzernamen erraten kann.
 */
public class LoginException extends Exception {
    public static final String GENERIC = "Benutzername oder Passwort stimmt nicht.";

    public enum Reason { WRONG_CREDENTIALS, DISABLED, LOCKED, TAMPERED, NO_TEACHER_KEY }

    private final Reason reason;

    public LoginException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
