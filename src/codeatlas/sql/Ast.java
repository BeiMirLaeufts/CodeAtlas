package codeatlas.sql;

import java.util.List;

/** Syntaxbaum der unterstützten SQL-Teilmenge. */
final class Ast {
    private Ast() {}

    sealed interface Expr permits Lit, Col, Unary, Bin, Func, IsNull, Between, InList, InSub, Like, Exists, Sub, CaseWhen, Cast {}

    record Lit(Object value) implements Expr {}
    record Col(String table, String name) implements Expr {}
    record Unary(String op, Expr operand) implements Expr {}
    record Bin(String op, Expr left, Expr right) implements Expr {}
    record Func(String name, List<Expr> args, boolean star, boolean distinct) implements Expr {}
    record IsNull(Expr expr, boolean negated) implements Expr {}
    record Between(Expr expr, Expr low, Expr high, boolean negated) implements Expr {}
    record InList(Expr expr, List<Expr> values, boolean negated) implements Expr {}
    record InSub(Expr expr, Select query, boolean negated) implements Expr {}
    record Like(Expr expr, Expr pattern, boolean negated) implements Expr {}
    record Exists(Select query, boolean negated) implements Expr {}
    record Sub(Select query) implements Expr {}
    record Cast(Expr expr, String type) implements Expr {}
    record CaseWhen(List<Expr> conditions, List<Expr> results, Expr otherwise) implements Expr {}

    record Item(Expr expr, String alias, boolean star, String starTable, String text) {}
    record TableRef(String name, String alias, Select sub) {
        String label() { return alias != null ? alias : name != null ? name : "Unterabfrage"; }
    }
    record Join(String type, TableRef table, Expr on, List<String> using, boolean natural) {}
    record Order(Expr expr, boolean desc) {}

    sealed interface Stmt permits Select, Compound, CreateTable, DropTable, Insert, Update, Delete {}

    record Select(boolean distinct, List<Item> items, TableRef from, List<Join> joins, Expr where,
                  List<Expr> groupBy, Expr having, List<Order> orderBy, Expr limit, Expr offset) implements Stmt {}
    /** UNION / INTERSECT / EXCEPT: ops.get(i) verbindet das bisherige Ergebnis mit parts.get(i + 1). */
    record Compound(List<Select> parts, List<String> ops, List<Order> orderBy, Expr limit, Expr offset) implements Stmt {}
    record ColumnDef(String name, String type, boolean primaryKey, boolean notNull, boolean unique, Expr defaultValue) {}
    record CreateTable(String name, List<ColumnDef> columns, boolean ifNotExists) implements Stmt {}
    record DropTable(String name, boolean ifExists) implements Stmt {}
    record Insert(String table, List<String> columns, List<List<Expr>> rows) implements Stmt {}
    record Assignment(String column, Expr value) {}
    record Update(String table, List<Assignment> sets, Expr where) implements Stmt {}
    record Delete(String table, Expr where) implements Stmt {}
}
