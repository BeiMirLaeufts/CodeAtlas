package codeatlas.lesson;

import codeatlas.sql.Database;
import codeatlas.sql.Samples;

import java.util.Locale;

/**
 * Brücke zwischen der Abiturklasse DatabaseConnector (Standardpaket, im Schülerprogramm) und der eingebauten
 * SQL-Engine. Wählt anhand des Datenbanknamens eine Beispieldatenbank (Schule, Bibliothek, Leer); unbekannte
 * Namen ergeben die Schul-Datenbank. IP, Port, Benutzer und Passwort spielen keine Rolle.
 */
public final class AbiturSql {
    private final Database database;
    private String error;

    private AbiturSql(Database database) {
        this.database = database;
    }

    public static AbiturSql open(String name) {
        String key = name == null ? "" : name.strip().toUpperCase(Locale.ROOT);
        int dot = key.lastIndexOf('.');
        if (dot > 0) key = key.substring(0, dot);
        Samples sample = Samples.SCHULE;
        for (Samples candidate : Samples.values()) {
            if (candidate.name().equals(key)) sample = candidate;
        }
        return new AbiturSql(sample.load());
    }

    /**
     * Führt die Anweisung aus. Liefert bei einer Abfrage die Tabelle: Zeile 0 Spaltennamen, Zeile 1 Spaltentypen,
     * danach die Daten (NULL als null). Ohne Ergebnis oder bei Fehler null; der Fehler steht dann in error().
     */
    public String[][] execute(String sql) {
        error = null;
        if (sql == null || sql.isBlank()) {
            error = "Die SQL-Anweisung ist leer.";
            return null;
        }
        String[][] table = null;
        for (var outcome : database.execute(sql)) {
            if (outcome.error()) {
                error = outcome.message();
                return null;
            }
            table = outcome.pipeline() == null ? null : table(outcome.pipeline());
        }
        return table;
    }

    public String error() {
        return error;
    }

    private static String[][] table(Database.Pipeline pipeline) {
        int columns = pipeline.columns().size();
        var result = new String[pipeline.rows().size() + 2][columns];
        for (int c = 0; c < columns; c++) {
            result[0][c] = pipeline.columns().get(c);
            String type = "VARCHAR";
            for (Object[] row : pipeline.rows()) {
                if (c < row.length && row[c] != null) {
                    type = row[c] instanceof Number number
                            ? (number instanceof Double || number instanceof Float ? "DOUBLE" : "INTEGER")
                            : row[c] instanceof Boolean ? "BOOLEAN" : "VARCHAR";
                    break;
                }
            }
            result[1][c] = type;
        }
        for (int r = 0; r < pipeline.rows().size(); r++) {
            Object[] row = pipeline.rows().get(r);
            for (int c = 0; c < columns; c++) {
                result[r + 2][c] = c < row.length && row[c] != null ? Database.format(row[c]) : null;
            }
        }
        return result;
    }
}
