package codeatlas.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Eine kleine Datenbank im Arbeitsspeicher. Anweisungen werden über {@link #execute(String)} ausgeführt;
 * für SELECT, UPDATE und DELETE entsteht dabei eine {@link Pipeline}, die jede Verarbeitungsstufe zeigt.
 */
public final class Database {
    public record Column(String name, String type, boolean primaryKey, boolean notNull, boolean unique,
                         Object defaultValue) {}

    public static final class Table {
        private final String name;
        private final List<Column> columns;
        final List<Object[]> rows = new ArrayList<>();

        Table(String name, List<Column> columns) {
            this.name = name;
            this.columns = List.copyOf(columns);
        }

        public String name() { return name; }
        public List<Column> columns() { return columns; }
        public List<Object[]> rows() { return java.util.Collections.unmodifiableList(rows); }

        public int columnIndex(String column) {
            for (int i = 0; i < columns.size(); i++) {
                if (columns.get(i).name().equalsIgnoreCase(column)) return i;
            }
            return -1;
        }
    }

    private final TreeMap<String, Table> tables = new TreeMap<>();
    private final List<String> order = new ArrayList<>();

    public Database() {}

    /** Erzeugt eine Datenbank aus einem Skript (z. B. einer Beispieldatenbank). */
    public static Database fromScript(String script) {
        var db = new Database();
        for (Outcome outcome : db.execute(script)) {
            if (outcome.error()) throw new SqlException(outcome.message());
        }
        return db;
    }

    /** Anzeigeform eines Werts (NULL, Zahlen ohne Rundungsrauschen). */
    public static String format(Object value) {
        return Text.show(value);
    }

    public List<String> tableNames() {
        var names = new ArrayList<String>();
        for (String key : order) names.add(tables.get(key).name());
        return names;
    }

    public Table table(String name) {
        return tables.get(name.toLowerCase(Locale.ROOT));
    }

    Table requireTable(String name) {
        Table table = table(name);
        if (table != null) return table;
        String hint = "";
        String near = Text.closest(name, tableNames());
        if (near != null) hint = " Meintest du '" + near + "'?";
        String known = tables.isEmpty() ? " Es gibt noch keine Tabellen (lege eine mit CREATE TABLE an oder lade eine Beispieldatenbank)."
                : " Vorhandene Tabellen: " + String.join(", ", tableNames()) + ".";
        throw new SqlException("Die Tabelle '" + name + "' gibt es nicht." + known + hint);
    }

    void add(Table table) {
        String key = table.name().toLowerCase(Locale.ROOT);
        tables.put(key, table);
        order.add(key);
    }

    void remove(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        tables.remove(key);
        order.remove(key);
    }

    /**
     * Führt ein Skript aus. Syntaxfehler werden vor dem Ausführen gemeldet; ein Fehler zur Laufzeit beendet das
     * Skript, die Ergebnisse davor bleiben erhalten. Die Methode wirft nie eine SqlException, sondern liefert
     * Fehler als {@link Outcome} mit {@code error() == true}.
     */
    public List<Outcome> execute(String script) {
        var outcomes = new ArrayList<Outcome>();
        List<Ast.Stmt> statements;
        try {
            statements = Parser.parseScript(script);
        } catch (SqlException e) {
            outcomes.add(new Outcome(script.strip(), e.getMessage(), null, true));
            return outcomes;
        } catch (RuntimeException | StackOverflowError e) {
            outcomes.add(new Outcome(script.strip(), "Die Anweisung konnte nicht gelesen werden (" + describe(e) + ").", null, true));
            return outcomes;
        }
        List<String> texts = Parser.splitScript(script);
        var executor = new Executor(this);
        for (int i = 0; i < statements.size(); i++) {
            String sql = i < texts.size() ? texts.get(i) : "";
            try {
                outcomes.add(executor.run(statements.get(i), sql));
            } catch (SqlException e) {
                outcomes.add(new Outcome(sql, e.getMessage(), null, true));
                break;
            } catch (StackOverflowError e) {
                outcomes.add(new Outcome(sql, "Ausdruck zu tief verschachtelt: Die Anweisung ist zu stark verschachtelt.", null, true));
                break;
            } catch (RuntimeException e) {
                outcomes.add(new Outcome(sql, "Die Anweisung konnte nicht ausgeführt werden (" + describe(e) + ").", null, true));
                break;
            }
        }
        return outcomes;
    }

    private static String describe(Throwable e) {
        return e instanceof StackOverflowError ? "Ausdruck zu tief verschachtelt"
                : "interner Fehler: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " – " + e.getMessage());
    }

    /** Gibt die ganze Datenbank als SQL-Skript aus (CREATE TABLE und INSERT). */
    public String dump() {
        var sb = new StringBuilder("-- CodeAtlas SQL-Export\n");
        for (String name : tableNames()) {
            Table table = table(name);
            sb.append("\nCREATE TABLE ").append(table.name()).append(" (\n");
            sb.append(table.columns().stream().map(c -> "  " + c.name() + " " + c.type()
                    + (c.primaryKey() ? " PRIMARY KEY" : "") + (c.notNull() && !c.primaryKey() ? " NOT NULL" : "")
                    + (c.unique() && !c.primaryKey() ? " UNIQUE" : "")).collect(Collectors.joining(",\n")));
            sb.append("\n);\n");
            for (Object[] row : table.rows) {
                sb.append("INSERT INTO ").append(table.name()).append(" VALUES (");
                for (int i = 0; i < row.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(Text.literal(row[i]));
                }
                sb.append(");\n");
            }
        }
        return sb.toString();
    }

    /** Ergebnis einer einzelnen Anweisung. */
    public record Outcome(String sql, String message, Pipeline pipeline, boolean error) {}

    /** Eine Zeile einer Stufe; {@code dropped} markiert Zeilen, die in dieser Stufe herausfallen. */
    public record StageRow(Object[] values, boolean dropped) {}

    /** Eine Verarbeitungsstufe (z. B. WHERE) mit Zwischentabelle. */
    public record Stage(String name, String explanation, List<String> columns, List<StageRow> rows) {
        public int kept() {
            int n = 0;
            for (StageRow row : rows) if (!row.dropped()) n++;
            return n;
        }
    }

    /** Alle Stufen einer Anweisung plus das Endergebnis. */
    public record Pipeline(List<Stage> stages, List<String> columns, List<Object[]> rows) {}
}
