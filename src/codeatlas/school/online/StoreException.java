package codeatlas.school.online;

import java.io.IOException;

/** Fehler beim Zugriff auf den Klassenspeicher. Die Meldung ist deutsch und enthält nie ein Token oder Passwort. */
public class StoreException extends IOException {
    public enum Kind { AUTH, FORBIDDEN, NOT_FOUND, RATE_LIMIT, OFFLINE, TOO_LARGE, CONFLICT, SERVER, OTHER }

    private final Kind kind;

    public StoreException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public StoreException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
