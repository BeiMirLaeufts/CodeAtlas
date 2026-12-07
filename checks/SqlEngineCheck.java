import codeatlas.sql.Database;
import codeatlas.sql.Database.Outcome;
import codeatlas.sql.Database.Stage;
import codeatlas.sql.Samples;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Abnahmetest der SQL-Engine: Ergebnisse, Pipeline-Stufen und deutsche Fehlermeldungen. */
public class SqlEngineCheck {
    private static int checks;

    public static void main(String[] args) {
        Database school = Samples.SCHULE.load();

        // Grundabfragen
        eq("SELECT * Zeilen", rows(school, "SELECT * FROM schueler"), 6);
        eq("WHERE", result(school, "SELECT name FROM schueler WHERE klasse = '10b' ORDER BY name"),
                "[Clara Wolf][David Roth][Felix Arnold]");
        eq("AND/OR/Klammern", result(school, "SELECT id FROM schueler WHERE (klasse = '10a' OR klasse = '10b') AND geburtsjahr < 2009 ORDER BY id"),
                "[3]");
        eq("LIKE", result(school, "SELECT name FROM schueler WHERE name LIKE '%er' ORDER BY name"), "[Anna Becker]");
        eq("BETWEEN/IN", result(school, "SELECT id FROM schueler WHERE geburtsjahr BETWEEN 2009 AND 2010 AND klasse IN ('10a') ORDER BY id"),
                "[1][2][5]");
        eq("ORDER BY DESC + LIMIT", result(school, "SELECT name FROM schueler ORDER BY name DESC LIMIT 2"), "[Felix Arnold][Emma Voigt]");
        eq("LIMIT OFFSET", result(school, "SELECT id FROM schueler ORDER BY id LIMIT 2 OFFSET 3"), "[4][5]");
        eq("DISTINCT", result(school, "SELECT DISTINCT klasse FROM schueler ORDER BY klasse"), "[10a][10b]");
        eq("Ausdruck+Alias", result(school, "SELECT geburtsjahr + 1 AS spaeter FROM schueler WHERE id = 1"), "[2010]");
        eq("ohne FROM", result(school, "SELECT 1 + 2 * 3, 'a' || 'b'"), "[7, ab]");

        // Joins
        eq("INNER JOIN", rows(school, "SELECT s.name, n.note FROM schueler s JOIN noten n ON n.schueler_id = s.id"), 10);
        eq("LEFT JOIN", rows(school, "SELECT s.name, n.note FROM schueler s LEFT JOIN noten n ON n.schueler_id = s.id"), 11);
        eq("LEFT JOIN NULL", result(school, "SELECT s.name, n.note FROM schueler s LEFT JOIN noten n ON n.schueler_id = s.id WHERE n.note IS NULL"),
                "[Felix Arnold, NULL]");
        eq("Drei Tabellen", result(school, "SELECT s.name, k.name FROM schueler s JOIN noten n ON n.schueler_id = s.id "
                + "JOIN kurse k ON k.id = n.kurs_id WHERE s.id = 4 ORDER BY k.name"), "[David Roth, Informatik][David Roth, Mathematik]");

        // Gruppierung
        eq("COUNT(*)", result(school, "SELECT COUNT(*) FROM schueler"), "[6]");
        eq("Aggregate", result(school, "SELECT MIN(note), MAX(note), SUM(note), AVG(note) FROM noten"), "[1, 4, 21, 2.1]");
        eq("GROUP BY", result(school, "SELECT klasse, COUNT(*) FROM schueler GROUP BY klasse ORDER BY klasse"), "[10a, 3][10b, 3]");
        eq("HAVING", result(school, "SELECT kurs_id, AVG(note) AS d FROM noten GROUP BY kurs_id HAVING COUNT(*) >= 4 ORDER BY kurs_id"),
                "[1, 2.25]");
        eq("COUNT DISTINCT", result(school, "SELECT COUNT(DISTINCT klasse) FROM schueler"), "[2]");
        eq("COUNT leere Menge", result(school, "SELECT COUNT(*), SUM(note) FROM noten WHERE note > 9"), "[0, NULL]");
        eq("ORDER BY Aggregat", result(school, "SELECT schueler_id FROM noten GROUP BY schueler_id ORDER BY AVG(note), schueler_id LIMIT 1"), "[3]");

        // Unterabfragen
        eq("Unterabfrage Wert", result(school, "SELECT name FROM schueler WHERE geburtsjahr = (SELECT MIN(geburtsjahr) FROM schueler)"), "[Clara Wolf]");
        eq("Unterabfrage IN", result(school, "SELECT name FROM kurse WHERE id IN (SELECT kurs_id FROM noten WHERE note = 4)"), "[Mathematik]");
        eq("EXISTS korreliert", result(school, "SELECT name FROM schueler s WHERE NOT EXISTS (SELECT 1 FROM noten n WHERE n.schueler_id = s.id)"),
                "[Felix Arnold]");

        // Pipeline
        Outcome o = last(school, "SELECT DISTINCT s.klasse FROM schueler s JOIN noten n ON n.schueler_id = s.id "
                + "WHERE n.note <= 2 GROUP BY s.klasse HAVING COUNT(*) > 3 ORDER BY s.klasse LIMIT 5");
        eq("Pipeline Fehler", o.error(), false);
        eq("Stufen", o.pipeline().stages().stream().map(Stage::name).collect(Collectors.joining(">")),
                "FROM>JOIN>WHERE>GROUP BY>HAVING>SELECT>DISTINCT>ORDER BY>LIMIT");
        Stage where = stage(o, "WHERE");
        eq("WHERE zeigt alle Zeilen", where.rows().size(), 10);
        eq("WHERE: herausfallend markiert", where.rows().size() - where.kept(), 3);
        Stage from = stage(o, "FROM");
        eq("FROM ohne Markierung", from.kept(), 6);
        Stage having = stage(o, "HAVING");
        eq("HAVING Gruppen", having.rows().size(), 2);
        eq("HAVING markiert", having.kept(), 1);
        Stage limit = stage(last(school, "SELECT id FROM schueler ORDER BY id LIMIT 4"), "LIMIT");
        eq("LIMIT markiert Rest", limit.rows().size() - limit.kept(), 2);
        Stage join = stage(last(school, "SELECT * FROM schueler s JOIN noten n ON n.schueler_id = s.id"), "JOIN");
        eq("INNER JOIN: Zeile ohne Partner fällt heraus", join.rows().size() - join.kept(), 1);
        eq("LEFT JOIN: bleibt", stage(last(school, "SELECT * FROM schueler s LEFT JOIN noten n ON n.schueler_id = s.id"), "JOIN").rows().size()
                - stage(last(school, "SELECT * FROM schueler s LEFT JOIN noten n ON n.schueler_id = s.id"), "JOIN").kept(), 0);

        // Schreibende Anweisungen
        Database db = new Database();
        run(db, "CREATE TABLE t (id INTEGER PRIMARY KEY, name TEXT NOT NULL, punkte REAL DEFAULT 1.5)");
        run(db, "INSERT INTO t (name) VALUES ('a'), ('b'), ('c')");
        eq("Auto-ID + Default", result(db, "SELECT id, punkte FROM t ORDER BY id"), "[1, 1.5][2, 1.5][3, 1.5]");
        Outcome upd = last(db, "UPDATE t SET punkte = punkte * 2, name = UPPER(name) WHERE id >= 2");
        eq("UPDATE Meldung", upd.message(), "2 Zeilen in 't' geändert.");
        eq("UPDATE Stufen", upd.pipeline().stages().stream().map(Stage::name).collect(Collectors.joining(">")), "FROM>WHERE>UPDATE");
        eq("UPDATE Wirkung", result(db, "SELECT name, punkte FROM t ORDER BY id"), "[a, 1.5][B, 3.0][C, 3.0]");
        eq("DELETE Meldung", last(db, "DELETE FROM t WHERE name = 'a'").message(), "1 Zeile aus 't' gelöscht.");
        eq("DELETE Wirkung", result(db, "SELECT COUNT(*) FROM t"), "[2]");
        eq("Skript mit mehreren Anweisungen", db.execute("INSERT INTO t (name) VALUES ('x;y'); SELECT name FROM t WHERE name = 'x;y'").size(), 2);
        run(db, "DROP TABLE t");
        eq("DROP", db.tableNames().size(), 0);

        // Export und Import
        String dump = school.dump();
        Database copy = Database.fromScript(dump);
        eq("Export/Import Tabellen", copy.tableNames(), school.tableNames());
        eq("Export/Import Zeilen", result(copy, "SELECT COUNT(*) FROM noten"), "[10]");
        Database fresh = Samples.BIBLIOTHEK.load();
        eq("Bibliothek lädt", fresh.tableNames().size(), 4);
        for (Samples sample : Samples.values()) {
            Database d = sample.load();
            for (Outcome out : d.execute(sample.query())) eq("Beispielabfrage " + sample, out.error(), false);
        }

        // Fehlermeldungen
        error(school, "SELCT * FROM schueler", "Meintest du SELECT?");
        error(school, "SELECT * FROM schueller", "Meintest du 'schueler'?");
        error(school, "SELECT nmae FROM schueler", "Meintest du 'name'?");
        error(school, "SELECT name FROM schueler WHERE klasse == '10a'", "einfachen =");
        error(school, "SELECT name, FROM schueler", "Wert oder Spaltenname erwartet");
        error(school, "SELECT name klasse FROM schueler WHERE", "unvollständig");
        error(school, "SELECT name FROM schueler WHERE klasse = '10a", "nicht beendet");
        error(school, "SELECT id FROM schueler s JOIN noten n ON n.schueler_id = s.id", "mehrdeutig");
        error(school, "SELECT * FROM schueler JOIN noten", "ON");
        error(school, "SELECT name FROM schueler WHERE COUNT(*) > 1", "HAVING");
        error(school, "SELECT name FROM schueler WHERE name = Anna", "Anna");
        error(school, "INSERT INTO kurse VALUES (1, 'Doppelt', 'x', 'y')", "eindeutig");
        error(school, "INSERT INTO kurse VALUES (9, 'Zuwenig')", "erwartet 4 Werte");
        error(school, "INSERT INTO kurse (id, name) VALUES (9, NULL)", "NULL");
        error(school, "INSERT INTO schueler (name, geburtsjahr) VALUES ('X', 'abc')", "passt nicht");
        error(school, "SELECT 1 / 0", "Division durch 0");
        error(school, "SELECT name FROM schueler WHERE id = (SELECT id FROM schueler)", "genau ein Wert");
        error(school, "SELECT foo(1)", "kennt dieses Lernwerkzeug nicht");
        error(school, "SELECT x.name FROM schueler", "kommt in dieser Abfrage nicht vor");
        error(school, "CREATE TABLE kurse (a INTEGER)", "gibt es schon");
        error(school, "DELETE FROM schueler WHERE", "unvollständig");
        error(school, "UPDATE schueler name = 'x'", "SET");

        // Nachbesserungen: Spaltennummern, Aliase, Rundung, Überschriften, Überlauf, Typaffinität
        eq("GROUP BY Spaltennummer", result(school, "SELECT note, COUNT(*) FROM noten GROUP BY 1 HAVING COUNT(*) > 1 ORDER BY 1"),
                "[1, 3][2, 4][3, 2]");
        error(school, "SELECT note FROM noten GROUP BY 5", "GROUP BY 5 passt nicht");
        error(school, "SELECT note FROM noten GROUP BY 0", "GROUP BY 0 passt nicht");
        eq("Alias in GROUP BY", result(school, "SELECT klasse AS k, COUNT(*) FROM schueler GROUP BY k ORDER BY k"), "[10a, 3][10b, 3]");
        eq("Alias in HAVING", result(school, "SELECT klasse, COUNT(*) AS c FROM schueler GROUP BY klasse HAVING c > 2 ORDER BY klasse"),
                "[10a, 3][10b, 3]");
        eq("Alias in ORDER BY (Ausdruck)", result(school, "SELECT name, geburtsjahr AS j FROM schueler ORDER BY j + 0 DESC, name LIMIT 1"),
                "[Emma Voigt, 2010]");
        error(school, "SELECT klasse AS k FROM schueler WHERE k = '10a'", "Aliase aus SELECT gelten in WHERE noch nicht");
        eq("ROUND halb weg von 0", result(school, "SELECT ROUND(-2.5), ROUND(2.5), ROUND(2.675, 2), ROUND(0.5)"), "[-3.0, 3.0, 2.67, 1.0]");
        eq("SUBSTR wie SQLite", result(school, "SELECT SUBSTR('hello', -3), SUBSTR('hello', 0, 2), SUBSTR('hello', 2, 3), SUBSTR('hello', 9)"),
                "[llo, h, ell, ]");
        eq("Überschrift mit Klammern", last(school, "SELECT (2 + 3) * 4, ROUND(3.14159, 2), 1e3").pipeline().columns().toString(),
                "[(2 + 3) * 4, ROUND(3.14159, 2), 1e3]");
        eq("Exponent-Literal", result(school, "SELECT 1e3, 2.5E-1"), "[1000.0, 0.25]");
        error(school, "SELECT 9223372036854775807 + 1", "Zahl zu groß");
        error(school, "SELECT -9223372036854775807 - 2", "Zahl zu groß");
        error(school, "SELECT 4611686018427387904 * 2", "Zahl zu groß");
        eq("Text/Zahl wie SQLite (Literale)", result(school, "SELECT '3' = 3, 3 = 3.0, 'a' > 1"), "[0, 1, 1]");
        eq("Affinität: Zahlenspalte gegen Text", result(school, "SELECT COUNT(*) FROM schueler WHERE geburtsjahr = '2009'"), "[4]");
        eq("Affinität: Textspalte gegen Zahl", result(school, "SELECT COUNT(*) FROM schueler WHERE klasse > 5"), "[0]");
        Database aff = new Database();
        run(aff, "CREATE TABLE t (a TEXT, b INTEGER)");
        run(aff, "INSERT INTO t VALUES ('10', 10), ('9', 9), ('x', 3)");
        eq("Affinität: TEXT-Spalte vergleicht als Text", result(aff, "SELECT a FROM t WHERE a > 5 ORDER BY a"), "[9][x]");
        eq("Affinität: INTEGER-Spalte vergleicht als Zahl", result(aff, "SELECT b FROM t WHERE b > '5' ORDER BY b"), "[9][10]");
        eq("Affinität: BETWEEN/IN", result(aff, "SELECT b FROM t WHERE b BETWEEN '4' AND '9' AND b IN ('9')"), "[9]");

        // Unterabfrage in FROM, UNION/INTERSECT/EXCEPT, GROUP_CONCAT, CAST, USING, NATURAL JOIN
        eq("Unterabfrage in FROM", result(school, "SELECT t.name FROM (SELECT name, klasse FROM schueler WHERE klasse = '10a') AS t ORDER BY t.name"),
                "[Anna Becker][Ben Schulz][Emma Voigt]");
        eq("Unterabfrage in FROM: Stufe", stage(last(school, "SELECT * FROM (SELECT id FROM kurse) k"), "FROM").rows().size(), 4);
        eq("UNION", result(school, "SELECT klasse FROM schueler UNION SELECT name FROM kurse WHERE id = 1 ORDER BY 1"), "[10a][10b][Informatik]");
        eq("UNION ALL", rows(school, "SELECT klasse FROM schueler UNION ALL SELECT klasse FROM schueler"), 12);
        eq("INTERSECT", result(school, "SELECT klasse FROM schueler INTERSECT SELECT '10a'"), "[10a]");
        eq("EXCEPT", result(school, "SELECT klasse FROM schueler EXCEPT SELECT '10a'"), "[10b]");
        eq("UNION Stufen", last(school, "SELECT id FROM kurse UNION SELECT id FROM schueler ORDER BY 1 LIMIT 3").pipeline().stages().stream()
                .map(Stage::name).collect(Collectors.joining(">")), "T1 FROM>T1 SELECT>T2 FROM>T2 SELECT>UNION>ORDER BY>LIMIT");
        error(school, "SELECT id, name FROM kurse UNION SELECT id FROM kurse", "gleich viele Spalten");
        eq("GROUP_CONCAT", result(school, "SELECT klasse, GROUP_CONCAT(name, '/') FROM schueler GROUP BY klasse ORDER BY klasse"),
                "[10a, Anna Becker/Ben Schulz/Emma Voigt][10b, Clara Wolf/David Roth/Felix Arnold]");
        eq("CAST", result(school, "SELECT CAST('12abc' AS INTEGER), CAST(3.7 AS INTEGER), CAST(5 AS TEXT), CAST('2.5' AS REAL)"), "[12, 3, 5, 2.5]");
        eq("JOIN USING", result(school, "SELECT * FROM schueler JOIN noten USING (id) ORDER BY id LIMIT 1"), "[1, Anna Becker, 10a, 2009, 1, 1, 1]");
        eq("NATURAL JOIN", result(school, "SELECT * FROM kurse NATURAL JOIN noten ORDER BY id LIMIT 1"), "[1, Informatik, Frau Kern, R101, 1, 1, 1]");
        error(school, "SELECT * FROM schueler JOIN noten USING (gibtsnicht)", "muss in beiden Tabellen vorkommen");
        error(school, "SELECT * FROM schueler FULL JOIN noten ON 1 = 1", "wird in CodeAtlas noch nicht unterstützt");
        error(school, "SELECT id FROM kurse WHERE id IN (SELECT id FROM kurse UNION SELECT id FROM kurse)", "innerhalb einer Unterabfrage");

        // Tiefe Verschachtelung darf nichts zum Absturz bringen
        String deep = "SELECT " + "(".repeat(5000) + "1" + ")".repeat(5000);
        error(school, deep, "zu tief verschachtelt");
        error(school, "SELECT " + "- ".repeat(5000) + "1", "zu tief verschachtelt");
        error(school, "SELECT " + "NOT ".repeat(5000) + "1", "zu tief verschachtelt");
        error(school, "SELECT 1 WHERE EXISTS (".repeat(400) + "SELECT 1" + ")".repeat(400), "zu tief verschachtelt");
        eq("Mäßige Verschachtelung geht", result(school, "SELECT " + "(".repeat(100) + "1" + ")".repeat(100)), "[1]");

        // Fehler dürfen die Datenbank nicht verändern
        eq("Rollback bei Fehler", result(school, "SELECT COUNT(*) FROM kurse"), "[4]");
        List<Outcome> partial = school.execute("SELECT 1; SELECT * FROM nix; SELECT 2");
        eq("Skript stoppt beim Fehler", partial.size(), 2);

        System.out.println("SQL-Engine-Check bestanden (" + checks + " Prüfungen).");
    }

    private static Outcome last(Database db, String sql) {
        List<Outcome> list = db.execute(sql);
        Outcome o = list.get(list.size() - 1);
        if (o.error()) throw new AssertionError("Unerwarteter SQL-Fehler bei: " + sql + "\n" + o.message());
        return o;
    }

    private static void run(Database db, String sql) { last(db, sql); }

    private static Stage stage(Outcome o, String name) {
        return o.pipeline().stages().stream().filter(s -> s.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("Stufe fehlt: " + name));
    }

    private static int rows(Database db, String sql) { return last(db, sql).pipeline().rows().size(); }

    private static String result(Database db, String sql) {
        return last(db, sql).pipeline().rows().stream().map(r -> "[" + Arrays.stream(r)
                .map(v -> v == null ? "NULL" : v instanceof Double d ? trim(d) : String.valueOf(v))
                .collect(Collectors.joining(", ")) + "]").collect(Collectors.joining());
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.format("%.1f", d) : String.valueOf(d);
    }

    private static void error(Database db, String sql, String expectedPart) {
        List<Outcome> list = db.execute(sql);
        Outcome o = list.get(list.size() - 1);
        if (!o.error()) throw new AssertionError("Fehler erwartet bei: " + sql);
        if (!o.message().contains(expectedPart)) {
            throw new AssertionError("Fehlermeldung bei '" + sql + "' enthält nicht '" + expectedPart + "':\n" + o.message());
        }
        checks++;
    }

    private static void eq(String what, Object actual, Object expected) {
        checks++;
        if (!String.valueOf(actual).equals(String.valueOf(expected))) {
            throw new AssertionError(what + ": erwartet <" + expected + ">, erhalten <" + actual + ">");
        }
    }
}
