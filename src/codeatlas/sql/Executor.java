package codeatlas.sql;

import codeatlas.sql.Ast.*;
import codeatlas.sql.Database.Column;
import codeatlas.sql.Database.Outcome;
import codeatlas.sql.Database.Pipeline;
import codeatlas.sql.Database.Stage;
import codeatlas.sql.Database.StageRow;
import codeatlas.sql.Database.Table;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Führt Anweisungen aus und zeichnet bei SELECT/UPDATE/DELETE die Verarbeitungsstufen auf. */
final class Executor {
    private static final int MAX_ROWS = 200_000;
    private static final Set<String> AGGREGATES = Set.of("COUNT", "SUM", "AVG", "MIN", "MAX");

    private record RC(String table, String name) {}

    private static final class Env {
        final List<RC> cols;
        final Object[] row;
        final List<Object[]> group;
        final Env outer;

        Env(List<RC> cols, Object[] row, List<Object[]> group, Env outer) {
            this.cols = cols;
            this.row = row;
            this.group = group;
            this.outer = outer;
        }
    }

    private record Result(List<String> columns, List<Object[]> rows, List<Stage> stages) {}

    private final Database db;

    Executor(Database db) {
        this.db = db;
    }

    Outcome run(Stmt stmt, String sql) {
        return switch (stmt) {
            case Select s -> {
                Result r = select(s, null, true);
                String count = r.rows.size() == 1 ? "1 Zeile" : r.rows.size() + " Zeilen";
                yield new Outcome(sql, "Abfrage ausgeführt: " + count + " im Ergebnis.",
                        new Pipeline(r.stages, r.columns, r.rows), false);
            }
            case CreateTable c -> new Outcome(sql, create(c), null, false);
            case DropTable d -> {
                if (db.table(d.name()) == null) {
                    if (d.ifExists()) yield new Outcome(sql, "Tabelle '" + d.name() + "' gab es nicht – nichts zu löschen.", null, false);
                    db.requireTable(d.name());
                }
                db.remove(d.name());
                yield new Outcome(sql, "Tabelle '" + d.name() + "' wurde gelöscht.", null, false);
            }
            case Insert i -> new Outcome(sql, insert(i), null, false);
            case Update u -> modify(u.table(), u.where(), sql, u, null);
            case Delete d -> modify(d.table(), d.where(), sql, null, d);
        };
    }

    // ------------------------------------------------------------- DDL / DML

    private String create(CreateTable c) {
        if (db.table(c.name()) != null) {
            if (c.ifNotExists()) return "Tabelle '" + c.name() + "' gibt es schon – nichts geändert.";
            throw new SqlException("Die Tabelle '" + c.name() + "' gibt es schon. Wähle einen anderen Namen oder lösche sie zuerst mit DROP TABLE "
                    + c.name() + ".");
        }
        var columns = new ArrayList<Column>();
        var seen = new LinkedHashSet<String>();
        for (ColumnDef def : c.columns()) {
            if (!seen.add(def.name().toLowerCase(Locale.ROOT))) {
                throw new SqlException("Die Spalte '" + def.name() + "' kommt in der Tabelle '" + c.name() + "' doppelt vor.");
            }
            Object defaultValue = def.defaultValue() == null ? null : eval(def.defaultValue(), new Env(List.of(), null, null, null));
            columns.add(new Column(def.name(), normalizeType(def.type()), def.primaryKey(), def.notNull() || def.primaryKey(),
                    def.unique(), defaultValue));
        }
        db.add(new Table(c.name(), columns));
        return "Tabelle '" + c.name() + "' wurde angelegt (" + columns.size() + (columns.size() == 1 ? " Spalte)." : " Spalten).");
    }

    private static String normalizeType(String type) {
        String t = type.toUpperCase(Locale.ROOT);
        if (t.startsWith("INT") || t.equals("BIGINT") || t.equals("SMALLINT") || t.equals("BOOLEAN") || t.equals("BOOL")) return "INTEGER";
        if (t.equals("REAL") || t.equals("FLOAT") || t.equals("DOUBLE") || t.equals("NUMERIC") || t.equals("DECIMAL")) return "REAL";
        return "TEXT";
    }

    private Object coerce(Object value, Column column, String table) {
        if (value instanceof Boolean b) value = b ? 1L : 0L;
        if (value == null) return null;
        switch (column.type()) {
            case "INTEGER" -> {
                if (value instanceof Long) return value;
                if (value instanceof Double d && d == Math.rint(d)) return d.longValue();
                if (value instanceof String s) {
                    try {
                        return Long.parseLong(s.strip());
                    } catch (NumberFormatException ignored) {
                        // fällt unten in die Fehlermeldung
                    }
                }
                throw new SqlException("Der Wert " + Text.literal(value) + " passt nicht in die Spalte '" + column.name()
                        + "' der Tabelle '" + table + "' (Typ INTEGER, also eine ganze Zahl).");
            }
            case "REAL" -> {
                if (value instanceof Number n) return n.doubleValue();
                if (value instanceof String s) {
                    try {
                        return Double.parseDouble(s.strip());
                    } catch (NumberFormatException ignored) {
                        // fällt unten in die Fehlermeldung
                    }
                }
                throw new SqlException("Der Wert " + Text.literal(value) + " passt nicht in die Spalte '" + column.name()
                        + "' der Tabelle '" + table + "' (Typ REAL, also eine Zahl).");
            }
            default -> {
                return value instanceof String ? value : Text.show(value);
            }
        }
    }

    private String insert(Insert ins) {
        Table table = db.requireTable(ins.table());
        int width = table.columns().size();
        int[] targets = new int[ins.columns() == null ? width : ins.columns().size()];
        if (ins.columns() == null) {
            for (int i = 0; i < width; i++) targets[i] = i;
        } else {
            for (int i = 0; i < targets.length; i++) {
                targets[i] = table.columnIndex(ins.columns().get(i));
                if (targets[i] < 0) {
                    throw new SqlException("Die Tabelle '" + table.name() + "' hat keine Spalte '" + ins.columns().get(i)
                            + "'. Vorhandene Spalten: " + columnNames(table) + ".");
                }
            }
        }
        int before = table.rows.size();
        try {
            for (List<Expr> values : ins.rows()) {
                if (values.size() != targets.length) {
                    throw new SqlException("Die Tabelle '" + table.name() + "' erwartet " + targets.length + " Werte"
                            + (ins.columns() == null ? " (eine pro Spalte: " + columnNames(table) + ")" : "")
                            + ", angegeben wurden aber " + values.size() + ". "
                            + (ins.columns() == null ? "Nenne entweder alle Werte oder schreibe die Spalten dazu: INSERT INTO "
                            + table.name() + " (Spalte1, Spalte2) VALUES (...)." : "Zu jeder genannten Spalte gehört genau ein Wert."));
                }
                Object[] row = new Object[width];
                boolean[] given = new boolean[width];
                for (int i = 0; i < targets.length; i++) {
                    row[targets[i]] = eval(values.get(i), new Env(List.of(), null, null, null));
                    given[targets[i]] = true;
                }
                for (int c = 0; c < width; c++) {
                    Column col = table.columns().get(c);
                    if (!given[c]) row[c] = col.defaultValue();
                    row[c] = coerce(row[c], col, table.name());
                    if (row[c] == null && col.primaryKey() && col.type().equals("INTEGER")) {
                        long max = 0;
                        for (Object[] existing : table.rows) if (existing[c] instanceof Long l) max = Math.max(max, l);
                        row[c] = max + 1;
                    }
                }
                table.rows.add(row);
                checkConstraints(table);
            }
        } catch (SqlException e) {
            while (table.rows.size() > before) table.rows.remove(table.rows.size() - 1);
            throw e;
        }
        int n = ins.rows().size();
        return n + (n == 1 ? " Zeile" : " Zeilen") + " in '" + table.name() + "' eingefügt.";
    }

    private void checkConstraints(Table table) {
        for (int c = 0; c < table.columns().size(); c++) {
            Column col = table.columns().get(c);
            Set<Object> seen = new java.util.HashSet<>();
            for (Object[] row : table.rows) {
                Object v = row[c];
                if (v == null && col.notNull()) {
                    throw new SqlException("Die Spalte '" + col.name() + "' in '" + table.name()
                            + "' darf nicht leer (NULL) sein" + (col.primaryKey() ? " – sie ist der Primärschlüssel." : " (NOT NULL)."));
                }
                if (v != null && (col.primaryKey() || col.unique()) && !seen.add(v)) {
                    throw new SqlException("Der Wert " + Text.literal(v) + " existiert in der Spalte '" + col.name() + "' der Tabelle '"
                            + table.name() + "' schon, die Spalte muss aber eindeutig sein ("
                            + (col.primaryKey() ? "Primärschlüssel" : "UNIQUE") + ").");
                }
            }
        }
    }

    private Outcome modify(String name, Expr where, String sql, Update update, Delete delete) {
        Table table = db.requireTable(name);
        var cols = new ArrayList<RC>();
        for (Column c : table.columns()) cols.add(new RC(table.name(), c.name()));
        var names = new ArrayList<String>();
        for (Column c : table.columns()) names.add(c.name());
        var stages = new ArrayList<Stage>();
        var from = new ArrayList<StageRow>();
        for (Object[] row : table.rows) from.add(new StageRow(row, false));
        stages.add(new Stage("FROM", "Ausgangspunkt ist die Tabelle '" + table.name() + "' mit " + table.rows.size()
                + (table.rows.size() == 1 ? " Zeile." : " Zeilen."), names, from));
        var matches = new ArrayList<Boolean>();
        var whereRows = new ArrayList<StageRow>();
        for (Object[] row : table.rows) {
            boolean hit = where == null || truthy(eval(where, new Env(cols, row, null, null)));
            matches.add(hit);
            whereRows.add(new StageRow(row, !hit));
        }
        if (where != null) {
            stages.add(new Stage("WHERE", "Die Bedingung " + render(where) + " wird für jede Zeile geprüft. Betroffen sind die Zeilen,"
                    + " die sie erfüllen; durchgestrichene Zeilen bleiben unverändert.", names, whereRows));
        }
        int affected = 0;
        for (boolean hit : matches) if (hit) affected++;
        String message;
        if (update != null) {
            int[] targets = new int[update.sets().size()];
            for (int i = 0; i < targets.length; i++) {
                targets[i] = table.columnIndex(update.sets().get(i).column());
                if (targets[i] < 0) {
                    throw new SqlException("Die Tabelle '" + table.name() + "' hat keine Spalte '" + update.sets().get(i).column()
                            + "'. Vorhandene Spalten: " + columnNames(table) + ".");
                }
            }
            var backup = new ArrayList<Object[]>();
            for (Object[] row : table.rows) backup.add(row.clone());
            try {
                for (int r = 0; r < table.rows.size(); r++) {
                    if (!matches.get(r)) continue;
                    Object[] row = table.rows.get(r);
                    Env env = new Env(cols, backup.get(r), null, null);
                    for (int i = 0; i < targets.length; i++) {
                        row[targets[i]] = coerce(eval(update.sets().get(i).value(), env), table.columns().get(targets[i]), table.name());
                    }
                }
                checkConstraints(table);
            } catch (SqlException e) {
                table.rows.clear();
                table.rows.addAll(backup);
                throw e;
            }
            message = affected + (affected == 1 ? " Zeile" : " Zeilen") + " in '" + table.name() + "' geändert.";
        } else {
            var keep = new ArrayList<Object[]>();
            for (int r = 0; r < table.rows.size(); r++) if (!matches.get(r)) keep.add(table.rows.get(r));
            table.rows.clear();
            table.rows.addAll(keep);
            message = affected + (affected == 1 ? " Zeile" : " Zeilen") + " aus '" + table.name() + "' gelöscht.";
        }
        var rows = new ArrayList<Object[]>(table.rows);
        var resultRows = new ArrayList<StageRow>();
        for (Object[] row : rows) resultRows.add(new StageRow(row.clone(), false));
        stages.add(new Stage(update != null ? "UPDATE" : "DELETE", "So sieht die Tabelle '" + table.name() + "' danach aus.", names, resultRows));
        return new Outcome(sql, message, new Pipeline(stages, names, rows), false);
    }

    private static String columnNames(Table table) {
        return String.join(", ", table.columns().stream().map(Column::name).toList());
    }

    // ----------------------------------------------------------------- SELECT

    private record Out(Object[] values, Object[] keys, Object[] source) {}

    private Result select(Select s, Env outer, boolean trace) {
        var stages = new ArrayList<Stage>();
        boolean joined = !s.joins().isEmpty();
        List<RC> cols = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();

        // FROM
        if (s.from() == null) {
            rows.add(new Object[0]);
        } else {
            Table table = db.requireTable(s.from().name());
            for (Column c : table.columns()) cols.add(new RC(s.from().label(), c.name()));
            for (Object[] row : table.rows) rows.add(row);
            if (trace) {
                stages.add(new Stage("FROM", "Die Tabelle '" + table.name() + "' liefert alle " + rows.size()
                        + (rows.size() == 1 ? " Zeile" : " Zeilen") + " als Ausgangspunkt.", header(cols, joined), plain(rows)));
            }
        }

        // JOIN
        int joinNo = 0;
        for (Join join : s.joins()) {
            joinNo++;
            Table right = db.requireTable(join.table().name());
            var rightCols = new ArrayList<RC>();
            for (Column c : right.columns()) rightCols.add(new RC(join.table().label(), c.name()));
            var all = new ArrayList<>(cols);
            all.addAll(rightCols);
            var out = new ArrayList<Object[]>();
            var lost = new ArrayList<Object[]>();
            for (Object[] left : rows) {
                boolean matched = false;
                for (Object[] r : right.rows) {
                    Object[] combined = concat(left, r);
                    if (join.on() == null || truthy(eval(join.on(), new Env(all, combined, null, outer)))) {
                        out.add(combined);
                        matched = true;
                        if (out.size() > MAX_ROWS) {
                            throw new SqlException("Der JOIN erzeugt mehr als " + MAX_ROWS + " Zeilen. Fehlt eine ON-Bedingung?");
                        }
                    }
                }
                if (!matched) {
                    Object[] padded = concat(left, new Object[right.columns().size()]);
                    if (join.type().equals("LEFT")) out.add(padded);
                    else if (join.type().equals("INNER")) lost.add(padded);
                }
            }
            cols = all;
            rows = out;
            if (trace) {
                var shown = new ArrayList<StageRow>();
                for (Object[] row : out) shown.add(new StageRow(row, false));
                for (Object[] row : lost) shown.add(new StageRow(row, true));
                String what = switch (join.type()) {
                    case "LEFT" -> "LEFT JOIN: Jede Zeile der linken Seite bleibt erhalten. Findet sich kein Partner, werden die Spalten von '"
                            + join.table().label() + "' mit NULL aufgefüllt.";
                    case "CROSS" -> "Jede Zeile wird mit jeder Zeile von '" + join.table().label() + "' kombiniert (Kreuzprodukt).";
                    default -> "INNER JOIN: Zeilen werden mit '" + join.table().label() + "' verbunden, wenn " + render(join.on())
                            + " gilt. Zeilen ohne Partner fallen heraus (durchgestrichen).";
                };
                stages.add(new Stage(s.joins().size() > 1 ? "JOIN " + joinNo : "JOIN", what, header(cols, true), shown));
            }
        }

        // WHERE
        if (s.where() != null) {
            var kept = new ArrayList<Object[]>();
            var shown = new ArrayList<StageRow>();
            for (Object[] row : rows) {
                boolean ok = truthy(eval(s.where(), new Env(cols, row, null, outer)));
                if (ok) kept.add(row);
                shown.add(new StageRow(row, !ok));
            }
            rows = kept;
            if (trace) {
                stages.add(new Stage("WHERE", "Für jede Zeile wird " + render(s.where()) + " geprüft. "
                        + (shown.size() - kept.size()) + " von " + shown.size() + " Zeilen erfüllen die Bedingung nicht und fallen heraus (durchgestrichen).",
                        header(cols, joined), shown));
            }
        }

        // GROUP BY / Aggregate
        boolean grouped = !s.groupBy().isEmpty() || s.items().stream().anyMatch(i -> !i.star() && hasAggregate(i.expr()))
                || (s.having() != null) || s.orderBy().stream().anyMatch(o -> hasAggregate(o.expr()));
        List<List<Object[]>> groups = null;
        if (grouped) {
            var map = new LinkedHashMap<List<Object>, List<Object[]>>();
            if (s.groupBy().isEmpty()) {
                map.put(List.of(), new ArrayList<>(rows));
            } else {
                for (Object[] row : rows) {
                    var key = new ArrayList<Object>();
                    Env env = new Env(cols, row, null, outer);
                    for (Expr g : s.groupBy()) key.add(eval(g, env));
                    map.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
                }
            }
            groups = new ArrayList<>(map.values());
        }
        var aggregates = new ArrayList<Func>();
        if (grouped) {
            for (Item item : s.items()) if (!item.star()) collectAggregates(item.expr(), aggregates);
            collectAggregates(s.having(), aggregates);
            for (Order o : s.orderBy()) collectAggregates(o.expr(), aggregates);
        }
        List<String> groupHeader = new ArrayList<>();
        if (grouped && trace) {
            for (Expr g : s.groupBy()) groupHeader.add(render(g));
            groupHeader.add("Anzahl Zeilen");
            for (Func f : aggregates) groupHeader.add(render(f));
            var shown = new ArrayList<StageRow>();
            for (List<Object[]> group : groups) shown.add(new StageRow(groupRow(s, group, cols, aggregates, outer), false));
            String text = s.groupBy().isEmpty()
                    ? "Ohne GROUP BY bilden alle " + rows.size() + " Zeilen eine einzige Gruppe; die Aggregatfunktionen rechnen über diese Gruppe."
                    : "Zeilen mit gleichem Wert in " + String.join(", ", s.groupBy().stream().map(Executor::render).toList())
                    + " bilden eine Gruppe: " + groups.size() + (groups.size() == 1 ? " Gruppe." : " Gruppen.");
            stages.add(new Stage(s.groupBy().isEmpty() ? "AGGREGATION" : "GROUP BY", text, groupHeader, shown));
        }
        if (grouped && s.having() != null) {
            var kept = new ArrayList<List<Object[]>>();
            var shown = new ArrayList<StageRow>();
            for (List<Object[]> group : groups) {
                boolean ok = truthy(eval(s.having(), groupEnv(cols, group, outer)));
                if (ok) kept.add(group);
                if (trace) shown.add(new StageRow(groupRow(s, group, cols, aggregates, outer), !ok));
            }
            groups = kept;
            if (trace) {
                stages.add(new Stage("HAVING", "Jede Gruppe wird mit " + render(s.having()) + " geprüft. Gruppen, die die Bedingung nicht erfüllen, fallen heraus.",
                        groupHeader, shown));
            }
        }

        // SELECT
        var names = new ArrayList<String>();
        var evalPlan = new ArrayList<Object>();   // Expr oder Integer (Spaltenindex bei *)
        for (Item item : s.items()) {
            if (item.star()) {
                boolean any = false;
                for (int i = 0; i < cols.size(); i++) {
                    if (item.starTable() == null || cols.get(i).table().equalsIgnoreCase(item.starTable())) {
                        names.add(cols.get(i).name());
                        evalPlan.add(i);
                        any = true;
                    }
                }
                if (!any) {
                    throw new SqlException("Die Tabelle '" + item.starTable() + "' kommt in dieser Abfrage nicht vor, daher geht '"
                            + item.starTable() + ".*' nicht.");
                }
            } else {
                names.add(item.alias() != null ? item.alias() : item.expr() instanceof Col c ? c.name() : render(item.expr()));
                evalPlan.add(item.expr());
            }
        }
        var outs = new ArrayList<Out>();
        List<Object[]> sourceRows = rows;
        int units = grouped ? groups.size() : sourceRows.size();
        for (int u = 0; u < units; u++) {
            Env env = grouped ? groupEnv(cols, groups.get(u), outer) : new Env(cols, sourceRows.get(u), null, outer);
            Object[] values = new Object[evalPlan.size()];
            for (int i = 0; i < values.length; i++) {
                Object plan = evalPlan.get(i);
                values[i] = plan instanceof Integer idx ? (env.row == null ? null : env.row[idx]) : norm(eval((Expr) plan, env));
            }
            Object[] keys = new Object[s.orderBy().size()];
            for (int k = 0; k < keys.length; k++) keys[k] = orderKey(s.orderBy().get(k).expr(), names, values, env);
            outs.add(new Out(values, keys, env.row));
        }
        if (trace) {
            var shown = new ArrayList<StageRow>();
            for (Out o : outs) shown.add(new StageRow(o.values, false));
            stages.add(new Stage("SELECT", "Aus jeder " + (grouped ? "Gruppe" : "Zeile") + " werden nun die gewünschten Spalten berechnet: "
                    + String.join(", ", names) + ".", names, shown));
        }

        // DISTINCT
        if (s.distinct()) {
            var seen = new LinkedHashSet<List<Object>>();
            var kept = new ArrayList<Out>();
            var shown = new ArrayList<StageRow>();
            for (Out o : outs) {
                boolean fresh = seen.add(Arrays.asList(o.values));
                if (fresh) kept.add(o);
                shown.add(new StageRow(o.values, !fresh));
            }
            outs = kept;
            if (trace) {
                stages.add(new Stage("DISTINCT", "Doppelte Ergebniszeilen werden entfernt (durchgestrichen): "
                        + (shown.size() - kept.size()) + " Duplikate.", names, shown));
            }
        }

        // ORDER BY
        if (!s.orderBy().isEmpty()) {
            var sorted = new ArrayList<>(outs);
            Comparator<Out> cmp = (a, b) -> 0;
            for (int k = 0; k < s.orderBy().size(); k++) {
                final int key = k;
                boolean desc = s.orderBy().get(k).desc();
                Comparator<Out> part = (a, b) -> compareNullsFirst(a.keys[key], b.keys[key]);
                cmp = cmp.thenComparing(desc ? part.reversed() : part);
            }
            sorted.sort(cmp);
            outs = sorted;
            if (trace) {
                var shown = new ArrayList<StageRow>();
                for (Out o : outs) shown.add(new StageRow(o.values, false));
                stages.add(new Stage("ORDER BY", "Die Zeilen werden sortiert nach: " + String.join(", ", s.orderBy().stream()
                        .map(o -> render(o.expr()) + (o.desc() ? " absteigend" : " aufsteigend")).toList()) + ".", names, shown));
            }
        }

        // LIMIT
        if (s.limit() != null || s.offset() != null) {
            long limit = s.limit() == null ? Long.MAX_VALUE : intValue(s.limit(), "LIMIT", outer);
            long offset = s.offset() == null ? 0 : intValue(s.offset(), "OFFSET", outer);
            var kept = new ArrayList<Out>();
            var shown = new ArrayList<StageRow>();
            for (int i = 0; i < outs.size(); i++) {
                boolean ok = i >= offset && i - offset < limit;
                if (ok) kept.add(outs.get(i));
                shown.add(new StageRow(outs.get(i).values, !ok));
            }
            outs = kept;
            if (trace) {
                stages.add(new Stage("LIMIT", "Nur " + (s.limit() == null ? "alle" : "die ersten " + limit)
                        + (offset > 0 ? " nach Überspringen von " + offset : "") + " Zeilen bleiben; der Rest fällt heraus.", names, shown));
            }
        }

        var result = new ArrayList<Object[]>();
        for (Out o : outs) result.add(o.values);
        return new Result(names, result, stages);
    }

    private long intValue(Expr e, String what, Env outer) {
        Object v = eval(e, new Env(List.of(), null, null, outer));
        if (v instanceof Long l && l >= 0) return l;
        throw new SqlException(what + " erwartet eine ganze Zahl ab 0, gefunden wurde " + Text.literal(v) + ".");
    }

    private Object orderKey(Expr expr, List<String> names, Object[] values, Env env) {
        if (expr instanceof Lit lit && lit.value() instanceof Long n) {
            if (n < 1 || n > values.length) {
                throw new SqlException("ORDER BY " + n + " passt nicht: Das Ergebnis hat nur " + values.length + " Spalten.");
            }
            return values[(int) (n - 1)];
        }
        if (expr instanceof Col c && c.table() == null) {
            for (int i = 0; i < names.size(); i++) if (names.get(i).equalsIgnoreCase(c.name())) return values[i];
        }
        return norm(eval(expr, env));
    }

    private Object[] groupRow(Select s, List<Object[]> group, List<RC> cols, List<Func> aggregates, Env outer) {
        Env env = groupEnv(cols, group, outer);
        var row = new ArrayList<Object>();
        for (Expr g : s.groupBy()) row.add(norm(eval(g, env)));
        row.add((long) group.size());
        for (Func f : aggregates) row.add(norm(eval(f, env)));
        return row.toArray();
    }

    private static Env groupEnv(List<RC> cols, List<Object[]> group, Env outer) {
        return new Env(cols, group.isEmpty() ? null : group.get(0), group, outer);
    }

    private static List<String> header(List<RC> cols, boolean qualified) {
        var names = new ArrayList<String>();
        for (RC c : cols) names.add(qualified ? c.table() + "." + c.name() : c.name());
        return names;
    }

    private static List<StageRow> plain(List<Object[]> rows) {
        var out = new ArrayList<StageRow>();
        for (Object[] row : rows) out.add(new StageRow(row, false));
        return out;
    }

    private static Object[] concat(Object[] a, Object[] b) {
        Object[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    // -------------------------------------------------------------- Ausdrücke

    private static boolean hasAggregate(Expr e) {
        var found = new ArrayList<Func>();
        collectAggregates(e, found);
        return !found.isEmpty();
    }

    private static void collectAggregates(Expr e, List<Func> out) {
        switch (e) {
            case null -> { }
            case Func f -> {
                if (AGGREGATES.contains(f.name()) && (f.star() || f.args().size() == 1)) {
                    if (out.stream().noneMatch(x -> x.equals(f))) out.add(f);
                } else {
                    f.args().forEach(a -> collectAggregates(a, out));
                }
            }
            case Unary u -> collectAggregates(u.operand(), out);
            case Bin b -> { collectAggregates(b.left(), out); collectAggregates(b.right(), out); }
            case IsNull n -> collectAggregates(n.expr(), out);
            case Between b -> { collectAggregates(b.expr(), out); collectAggregates(b.low(), out); collectAggregates(b.high(), out); }
            case InList l -> { collectAggregates(l.expr(), out); l.values().forEach(v -> collectAggregates(v, out)); }
            case InSub i -> collectAggregates(i.expr(), out);
            case Like l -> { collectAggregates(l.expr(), out); collectAggregates(l.pattern(), out); }
            case CaseWhen c -> {
                c.conditions().forEach(x -> collectAggregates(x, out));
                c.results().forEach(x -> collectAggregates(x, out));
                collectAggregates(c.otherwise(), out);
            }
            default -> { }
        }
    }

    static String render(Expr e) {
        return switch (e) {
            case Lit l -> Text.literal(l.value());
            case Col c -> c.table() == null ? c.name() : c.table() + "." + c.name();
            case Unary u -> (u.op().equals("NOT") ? "NOT " : u.op()) + render(u.operand());
            case Bin b -> render(b.left()) + " " + b.op() + " " + render(b.right());
            case Func f -> f.name() + "(" + (f.star() ? "*" : (f.distinct() ? "DISTINCT " : "")
                    + String.join(", ", f.args().stream().map(Executor::render).toList())) + ")";
            case IsNull n -> render(n.expr()) + (n.negated() ? " IS NOT NULL" : " IS NULL");
            case Between b -> render(b.expr()) + (b.negated() ? " NOT" : "") + " BETWEEN " + render(b.low()) + " AND " + render(b.high());
            case InList l -> render(l.expr()) + (l.negated() ? " NOT" : "") + " IN (" + String.join(", ", l.values().stream().map(Executor::render).toList()) + ")";
            case InSub i -> render(i.expr()) + (i.negated() ? " NOT" : "") + " IN (SELECT …)";
            case Like l -> render(l.expr()) + (l.negated() ? " NOT" : "") + " LIKE " + render(l.pattern());
            case Exists x -> (x.negated() ? "NOT " : "") + "EXISTS (SELECT …)";
            case Sub s -> "(SELECT …)";
            case CaseWhen c -> "CASE …";
        };
    }

    private static boolean truthy(Object v) {
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.doubleValue() != 0;
        return false;
    }

    private static Object norm(Object v) {
        return v instanceof Boolean b ? (Object) (b ? 1L : 0L) : v;
    }

    private Object eval(Expr e, Env env) {
        switch (e) {
            case Lit l -> { return l.value(); }
            case Col c -> { return column(c, env); }
            case Unary u -> {
                Object v = eval(u.operand(), env);
                if (u.op().equals("NOT")) return v == null ? null : (Object) !truthy(v);
                if (v == null) return null;
                Number n = number(v, "-");
                return n instanceof Long l ? (Object) (-l) : (Object) (-n.doubleValue());
            }
            case Bin b -> { return binary(b, env); }
            case Func f -> { return function(f, env); }
            case IsNull n -> {
                boolean isNull = eval(n.expr(), env) == null;
                return n.negated() != isNull;
            }
            case Between b -> {
                Object v = eval(b.expr(), env);
                Object lo = eval(b.low(), env);
                Object hi = eval(b.high(), env);
                if (v == null || lo == null || hi == null) return null;
                boolean in = compare(v, lo) >= 0 && compare(v, hi) <= 0;
                return b.negated() != in;
            }
            case InList l -> {
                Object v = eval(l.expr(), env);
                if (v == null) return null;
                boolean unknown = false;
                for (Expr item : l.values()) {
                    Object x = eval(item, env);
                    if (x == null) unknown = true;
                    else if (compare(v, x) == 0) return !l.negated();
                }
                return unknown ? null : (Object) l.negated();
            }
            case InSub i -> {
                Object v = eval(i.expr(), env);
                Result r = select(i.query(), env, false);
                if (r.columns.size() != 1) {
                    throw new SqlException("Die Unterabfrage bei IN darf nur eine Spalte liefern, sie liefert aber " + r.columns.size() + ".");
                }
                if (v == null) return null;
                boolean unknown = false;
                for (Object[] row : r.rows) {
                    if (row[0] == null) unknown = true;
                    else if (compare(v, row[0]) == 0) return !i.negated();
                }
                return unknown ? null : (Object) i.negated();
            }
            case Like l -> {
                Object v = eval(l.expr(), env);
                Object p = eval(l.pattern(), env);
                if (v == null || p == null) return null;
                var regex = new StringBuilder();
                for (char ch : Text.show(p).toCharArray()) {
                    if (ch == '%') regex.append(".*");
                    else if (ch == '_') regex.append('.');
                    else regex.append(Pattern.quote(String.valueOf(ch)));
                }
                boolean match = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.UNICODE_CASE)
                        .matcher(Text.show(v)).matches();
                return l.negated() != match;
            }
            case Exists x -> {
                boolean any = !select(x.query(), env, false).rows.isEmpty();
                return x.negated() != any;
            }
            case Sub s -> {
                Result r = select(s.query(), env, false);
                if (r.columns.size() != 1) {
                    throw new SqlException("Eine Unterabfrage als Wert darf nur eine Spalte liefern, sie liefert aber " + r.columns.size() + ".");
                }
                if (r.rows.size() > 1) {
                    throw new SqlException("Die Unterabfrage liefert " + r.rows.size() + " Zeilen, an dieser Stelle ist aber genau ein Wert nötig. "
                            + "Nutze IN statt = oder begrenze die Unterabfrage (z. B. mit einem Aggregat wie MAX).");
                }
                return r.rows.isEmpty() ? null : norm(r.rows.get(0)[0]);
            }
            case CaseWhen c -> {
                for (int i = 0; i < c.conditions().size(); i++) {
                    if (truthy(eval(c.conditions().get(i), env))) return eval(c.results().get(i), env);
                }
                return c.otherwise() == null ? null : eval(c.otherwise(), env);
            }
        }
    }

    private Object column(Col c, Env env) {
        for (Env scope = env; scope != null; scope = scope.outer) {
            int found = -1;
            for (int i = 0; i < scope.cols.size(); i++) {
                RC rc = scope.cols.get(i);
                if (rc.name().equalsIgnoreCase(c.name()) && (c.table() == null || rc.table().equalsIgnoreCase(c.table()))) {
                    if (found >= 0) {
                        throw new SqlException("Die Spalte '" + c.name() + "' ist mehrdeutig, sie kommt in mehreren Tabellen vor. "
                                + "Schreibe den Tabellennamen davor, z. B. " + scope.cols.get(found).table() + "." + c.name() + ".");
                    }
                    found = i;
                }
            }
            if (found >= 0) return scope.row == null ? null : scope.row[found];
        }
        var known = new ArrayList<String>();
        var tableNames = new LinkedHashSet<String>();
        for (Env scope = env; scope != null; scope = scope.outer) {
            for (RC rc : scope.cols) {
                known.add(rc.name());
                tableNames.add(rc.table());
            }
        }
        if (c.table() != null && tableNames.stream().noneMatch(t -> t.equalsIgnoreCase(c.table()))) {
            throw new SqlException("Die Tabelle '" + c.table() + "' kommt in dieser Abfrage nicht vor (im FROM stehen: "
                    + String.join(", ", tableNames) + "). Hast du einen Alias vergeben? Dann musst du ihn verwenden.");
        }
        if (known.isEmpty()) {
            throw new SqlException("Die Spalte '" + c.name() + "' gibt es hier nicht, weil die Abfrage keine Tabelle (FROM) hat. "
                    + "Falls du einen Text meinst: Texte stehen in einfachen Anführungszeichen, z. B. 'Anna'.");
        }
        String near = Text.closest(c.name(), known);
        throw new SqlException("Die Spalte '" + c.name() + "' gibt es hier nicht. Verfügbare Spalten: "
                + String.join(", ", new LinkedHashSet<>(known)) + "."
                + (near != null ? " Meintest du '" + near + "'?" : " Falls du einen Text meinst: Texte stehen in einfachen Anführungszeichen, z. B. 'Anna'."));
    }

    private Object binary(Bin b, Env env) {
        String op = b.op();
        if (op.equals("AND") || op.equals("OR")) {
            Object l = eval(b.left(), env);
            Boolean lv = l == null ? null : truthy(l);
            if (op.equals("AND") && Boolean.FALSE.equals(lv)) return false;
            if (op.equals("OR") && Boolean.TRUE.equals(lv)) return true;
            Object r = eval(b.right(), env);
            Boolean rv = r == null ? null : truthy(r);
            if (op.equals("AND")) {
                if (Boolean.FALSE.equals(rv)) return false;
                return lv == null || rv == null ? null : (Object) true;
            }
            if (Boolean.TRUE.equals(rv)) return true;
            return lv == null || rv == null ? null : (Object) false;
        }
        Object l = eval(b.left(), env);
        Object r = eval(b.right(), env);
        if (l == null || r == null) return null;
        switch (op) {
            case "=": return compare(l, r) == 0;
            case "<>": return compare(l, r) != 0;
            case "<": return compare(l, r) < 0;
            case ">": return compare(l, r) > 0;
            case "<=": return compare(l, r) <= 0;
            case ">=": return compare(l, r) >= 0;
            case "||": return Text.show(l) + Text.show(r);
            default: break;
        }
        Number x = number(l, op);
        Number y = number(r, op);
        boolean ints = x instanceof Long && y instanceof Long;
        switch (op) {
            case "+": return ints ? (Object) (x.longValue() + y.longValue()) : (Object) (x.doubleValue() + y.doubleValue());
            case "-": return ints ? (Object) (x.longValue() - y.longValue()) : (Object) (x.doubleValue() - y.doubleValue());
            case "*": return ints ? (Object) (x.longValue() * y.longValue()) : (Object) (x.doubleValue() * y.doubleValue());
            case "/", "%":
                if (y.doubleValue() == 0) throw new SqlException("Division durch 0 ist nicht möglich.");
                if (op.equals("%")) return ints ? (Object) (x.longValue() % y.longValue()) : (Object) (x.doubleValue() % y.doubleValue());
                return ints ? (Object) (x.longValue() / y.longValue()) : (Object) (x.doubleValue() / y.doubleValue());
            default: throw new SqlException("Unbekannter Operator " + op);
        }
    }

    private static Number number(Object v, String op) {
        if (v instanceof Boolean b) return b ? 1L : 0L;
        if (v instanceof Number n) return n;
        try {
            String s = String.valueOf(v).strip();
            return s.contains(".") ? (Number) Double.parseDouble(s) : (Number) Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new SqlException("Mit dem Text '" + v + "' kann man nicht rechnen (Operator " + op + "). Zahlen stehen ohne Anführungszeichen.");
        }
    }

    static int compare(Object a, Object b) {
        if (a instanceof Boolean x) a = x ? 1L : 0L;
        if (b instanceof Boolean y) b = y ? 1L : 0L;
        if (a instanceof Number x && b instanceof Number y) {
            if (x instanceof Long p && y instanceof Long q) return Long.compare(p, q);
            return Double.compare(x.doubleValue(), y.doubleValue());
        }
        if (a instanceof Number && b instanceof String s) {
            try {
                return compare(a, s.contains(".") ? (Object) Double.parseDouble(s.strip()) : (Object) Long.parseLong(s.strip()));
            } catch (NumberFormatException ignored) {
                return -1; // Zahlen sortieren vor Text (wie SQLite)
            }
        }
        if (a instanceof String && b instanceof Number) return -compare(b, a);
        return Text.show(a).compareTo(Text.show(b));
    }

    private static int compareNullsFirst(Object a, Object b) {
        if (a == null || b == null) return a == b ? 0 : a == null ? -1 : 1;
        return compare(a, b);
    }

    private Object function(Func f, Env env) {
        String name = f.name();
        if (AGGREGATES.contains(name) && (f.star() || f.args().size() == 1)) {
            if (env.group == null) {
                throw new SqlException(name + " ist eine Aggregatfunktion und darf hier nicht stehen (z. B. nicht in WHERE oder verschachtelt). "
                        + "Bedingungen auf Aggregate gehören in HAVING.");
            }
            return aggregate(f, env);
        }
        var args = new ArrayList<Object>();
        for (Expr a : f.args()) args.add(eval(a, env));
        int n = args.size();
        switch (name) {
            case "UPPER": need(name, n, 1); return args.get(0) == null ? null : Text.show(args.get(0)).toUpperCase();
            case "LOWER": need(name, n, 1); return args.get(0) == null ? null : Text.show(args.get(0)).toLowerCase();
            case "LENGTH": need(name, n, 1); return args.get(0) == null ? null : (Object) (long) Text.show(args.get(0)).length();
            case "TRIM": need(name, n, 1); return args.get(0) == null ? null : Text.show(args.get(0)).strip();
            case "ABS": {
                need(name, n, 1);
                if (args.get(0) == null) return null;
                Number x = number(args.get(0), "ABS");
                return x instanceof Long l ? (Object) Math.abs(l) : (Object) Math.abs(x.doubleValue());
            }
            case "ROUND": {
                if (n < 1 || n > 2) throw new SqlException("ROUND erwartet 1 oder 2 Werte: ROUND(Zahl) oder ROUND(Zahl, Nachkommastellen).");
                if (args.get(0) == null) return null;
                double x = number(args.get(0), "ROUND").doubleValue();
                long digits = n == 2 ? number(args.get(1), "ROUND").longValue() : 0;
                double scale = Math.pow(10, digits);
                return Math.round(x * scale) / scale;
            }
            case "COALESCE", "IFNULL": {
                for (Object a : args) if (a != null) return a;
                return null;
            }
            case "NULLIF": need(name, n, 2); return args.get(0) != null && args.get(1) != null && compare(args.get(0), args.get(1)) == 0 ? null : args.get(0);
            case "SUBSTR", "SUBSTRING": {
                if (n < 2 || n > 3) throw new SqlException("SUBSTR erwartet SUBSTR(Text, Start) oder SUBSTR(Text, Start, Länge).");
                if (args.get(0) == null) return null;
                String s = Text.show(args.get(0));
                int start = Math.max(1, (int) number(args.get(1), name).longValue()) - 1;
                if (start >= s.length()) return "";
                int end = n == 3 ? Math.min(s.length(), start + (int) number(args.get(2), name).longValue()) : s.length();
                return end <= start ? "" : s.substring(start, end);
            }
            case "REPLACE": {
                need(name, n, 3);
                if (args.contains(null)) return null;
                return Text.show(args.get(0)).replace(Text.show(args.get(1)), Text.show(args.get(2)));
            }
            default:
                throw new SqlException("Die Funktion " + name + " kennt dieses Lernwerkzeug nicht. Möglich sind COUNT, SUM, AVG, MIN, MAX, "
                        + "UPPER, LOWER, LENGTH, TRIM, ABS, ROUND, COALESCE, IFNULL, NULLIF, SUBSTR, REPLACE.");
        }
    }

    private static void need(String name, int got, int expected) {
        if (got != expected) {
            throw new SqlException(name + " erwartet genau " + expected + (expected == 1 ? " Wert" : " Werte") + ", angegeben wurden " + got + ".");
        }
    }

    private Object aggregate(Func f, Env env) {
        if (f.star()) {
            if (!f.name().equals("COUNT")) throw new SqlException(f.name() + "(*) gibt es nicht – nur COUNT(*).");
            return (long) env.group.size();
        }
        var values = new ArrayList<Object>();
        for (Object[] row : env.group) {
            Object v = eval(f.args().get(0), new Env(env.cols, row, null, env.outer));
            if (v != null) values.add(norm(v));
        }
        if (f.distinct()) values = new ArrayList<>(new LinkedHashSet<>(values));
        switch (f.name()) {
            case "COUNT": return (long) values.size();
            case "MIN", "MAX": {
                Object best = null;
                for (Object v : values) {
                    if (best == null || (f.name().equals("MIN") ? compare(v, best) < 0 : compare(v, best) > 0)) best = v;
                }
                return best;
            }
            default: break;
        }
        if (values.isEmpty()) return null;
        boolean ints = true;
        double sum = 0;
        long isum = 0;
        for (Object v : values) {
            Number x = number(v, f.name());
            if (x instanceof Long l) isum += l;
            else ints = false;
            sum += x.doubleValue();
        }
        if (f.name().equals("SUM")) return ints ? (Object) isum : (Object) sum;
        return sum / values.size();
    }
}
