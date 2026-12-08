package codeatlas.school.online;

/** Die Datei wurde zwischenzeitlich von jemand anderem geändert (oder existiert schon bzw. nicht mehr). */
public class ConflictException extends StoreException {
    public ConflictException(String message) {
        super(Kind.CONFLICT, message);
    }
}
