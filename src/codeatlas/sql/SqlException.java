package codeatlas.sql;

/** Fehler beim Lesen oder Ausführen von SQL. Die Meldung ist immer ein verständlicher deutscher Text. */
public class SqlException extends RuntimeException {
    public SqlException(String message) {
        super(message);
    }
}
