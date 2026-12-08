package codeatlas.sql;

import codeatlas.sql.Ast.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Zerlegt SQL-Text in Tokens und baut daraus den Syntaxbaum. Fehlermeldungen sind deutsch. */
final class Parser {
    private enum Kind { WORD, QUOTED, NUMBER, STRING, OP, END }

    private record Token(Kind kind, String text, int pos, int end) {
        boolean is(String keyword) { return kind == Kind.WORD && text.equalsIgnoreCase(keyword); }
        boolean op(String symbol) { return kind == Kind.OP && text.equals(symbol); }
    }

    private static final Set<String> RESERVED = Set.of("SELECT", "FROM", "WHERE", "GROUP", "BY", "HAVING", "ORDER",
            "LIMIT", "OFFSET", "JOIN", "INNER", "LEFT", "RIGHT", "OUTER", "CROSS", "ON", "AS", "AND", "OR", "NOT", "IN",
            "IS", "NULL", "LIKE", "BETWEEN", "UNION", "SET", "VALUES", "INSERT", "UPDATE", "DELETE", "CREATE", "DROP",
            "TABLE", "DISTINCT", "CASE", "WHEN", "THEN", "ELSE", "END", "EXISTS", "ASC", "DESC", "INTO", "INTERSECT", "EXCEPT",
            "NATURAL", "USING", "FULL");
    static final List<String> STATEMENTS = List.of("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE", "DROP");

    private final String text;
    private final List<Token> tokens = new ArrayList<>();
    private int at;
    private int depth;
    private static final int MAX_DEPTH = 150;

    private Parser(String text) {
        this.text = text;
        tokenize();
    }

    /** Liest ein Skript mit beliebig vielen durch Semikolon getrennten Anweisungen. */
    static List<Stmt> parseScript(String sql) {
        try {
            return parseScriptUnchecked(sql);
        } catch (StackOverflowError e) {
            throw new SqlException("Ausdruck zu tief verschachtelt: Die Anweisung enthält zu viele ineinander liegende Klammern oder Unterabfragen.");
        }
    }

    private static List<Stmt> parseScriptUnchecked(String sql) {
        var parser = new Parser(sql);
        var result = new ArrayList<Stmt>();
        while (true) {
            while (parser.peek().op(";")) parser.at++;
            if (parser.peek().kind == Kind.END) break;
            result.add(parser.statement());
            if (!parser.peek().op(";") && parser.peek().kind != Kind.END) {
                throw parser.error(parser.peek(), "Nach der Anweisung wurde ein Semikolon (;) oder das Ende erwartet, "
                        + "aber " + parser.describe(parser.peek()) + " gefunden. Fehlt vielleicht ein Komma oder ein Schlüsselwort davor?");
            }
        }
        return result;
    }

    /** Teilt ein Skript in einzelne Anweisungstexte (Semikolons in Texten und Kommentaren zählen nicht). */
    static List<String> splitScript(String sql) {
        var parser = new Parser(sql);
        var parts = new ArrayList<String>();
        int start = 0;
        for (Token token : parser.tokens) {
            if (token.op(";") || token.kind == Kind.END) {
                String part = sql.substring(start, Math.min(token.pos, sql.length())).strip();
                if (!part.isEmpty()) parts.add(part);
                start = token.pos + 1;
            }
        }
        return parts;
    }

    // ---------------------------------------------------------------- Tokens

    private void tokenize() {
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '-' && i + 1 < n && text.charAt(i + 1) == '-') {
                while (i < n && text.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && text.charAt(i + 1) == '*') {
                int end = text.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '\'') {
                int start = i++;
                var sb = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char d = text.charAt(i);
                    if (d == '\'') {
                        if (i + 1 < n && text.charAt(i + 1) == '\'') { sb.append('\''); i += 2; continue; }
                        closed = true;
                        i++;
                        break;
                    }
                    sb.append(d);
                    i++;
                }
                if (!closed) throw errorAt(start, "Der Text ab hier ist nicht beendet. Es fehlt das schließende einfache Anführungszeichen (').");
                tokens.add(new Token(Kind.STRING, sb.toString(), start, i));
            } else if (c == '"' || c == '`') {
                int start = i++;
                int end = text.indexOf(c, i);
                if (end < 0) throw errorAt(start, "Der Name in Anführungszeichen ist nicht beendet (" + c + " fehlt).");
                tokens.add(new Token(Kind.QUOTED, text.substring(i, end), start, end + 1));
                i = end + 1;
            } else if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(text.charAt(i + 1)))) {
                int start = i;
                while (i < n && (Character.isDigit(text.charAt(i)) || text.charAt(i) == '.')) i++;
                if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
                    int j = i + 1;
                    if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) j++;
                    if (j < n && Character.isDigit(text.charAt(j))) {
                        while (j < n && Character.isDigit(text.charAt(j))) j++;
                        i = j;
                    }
                }
                tokens.add(new Token(Kind.NUMBER, text.substring(start, i), start, i));
            } else if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) i++;
                tokens.add(new Token(Kind.WORD, text.substring(start, i), start, i));
            } else {
                String two = i + 1 < n ? text.substring(i, i + 2) : "";
                if (Set.of("<>", "!=", "<=", ">=", "||", "==").contains(two)) {
                    tokens.add(new Token(Kind.OP, two, i, i + 2));
                    i += 2;
                } else if ("=<>+-*/%(),.;".indexOf(c) >= 0) {
                    tokens.add(new Token(Kind.OP, String.valueOf(c), i, i + 1));
                    i++;
                } else {
                    throw errorAt(i, "Das Zeichen '" + c + "' ist in SQL an dieser Stelle nicht erlaubt.");
                }
            }
        }
        tokens.add(new Token(Kind.END, "", n, n));
    }

    private SqlException errorAt(int pos, String message) {
        int line = 1;
        int col = 1;
        for (int i = 0; i < Math.min(pos, text.length()); i++) {
            if (text.charAt(i) == '\n') { line++; col = 1; } else col++;
        }
        return new SqlException("Syntaxfehler in Zeile " + line + ", Spalte " + col + ": " + message);
    }

    private SqlException error(Token token, String message) {
        return errorAt(token.pos, message);
    }

    private String describe(Token token) {
        return token.kind == Kind.END ? "das Ende des Skripts" : "'" + token.text + "'";
    }

    private void enter() {
        if (++depth > MAX_DEPTH) {
            throw error(peek(), "Ausdruck zu tief verschachtelt: Hier liegen mehr als " + MAX_DEPTH
                    + " Klammern oder Unterabfragen ineinander. Vereinfache den Ausdruck.");
        }
    }

    private Token peek() { return tokens.get(at); }

    private Token next() {
        Token token = tokens.get(at);
        if (token.kind != Kind.END) at++;
        return token;
    }

    private boolean accept(String keyword) {
        if (peek().is(keyword)) { at++; return true; }
        return false;
    }

    private boolean acceptOp(String symbol) {
        if (peek().op(symbol)) { at++; return true; }
        return false;
    }

    private void expect(String keyword) {
        if (!accept(keyword)) {
            throw error(peek(), "Hier wurde " + keyword + " erwartet, gefunden wurde aber " + describe(peek()) + "."
                    + hintFor(keyword));
        }
    }

    private String hintFor(String keyword) {
        return switch (keyword) {
            case "FROM" -> " Nach der Spaltenliste muss FROM <Tabelle> folgen (vielleicht fehlt ein Komma zwischen den Spalten?).";
            case "BY" -> " Es heißt GROUP BY bzw. ORDER BY.";
            case "INTO" -> " Es heißt INSERT INTO <Tabelle> ...";
            case "VALUES" -> " Es heißt INSERT INTO <Tabelle> VALUES (...).";
            case "SET" -> " Es heißt UPDATE <Tabelle> SET Spalte = Wert.";
            default -> "";
        };
    }

    private void expectOp(String symbol) {
        if (!acceptOp(symbol)) {
            throw error(peek(), "Hier wurde '" + symbol + "' erwartet, gefunden wurde aber " + describe(peek()) + ".");
        }
    }

    private String identifier(String what) {
        Token token = peek();
        if (token.kind == Kind.QUOTED || (token.kind == Kind.WORD && !RESERVED.contains(token.text.toUpperCase()))) {
            at++;
            return token.text;
        }
        if (token.kind == Kind.WORD) {
            throw error(token, what + " wurde erwartet, aber '" + token.text + "' ist ein SQL-Schlüsselwort. "
                    + "Setze den Namen in Anführungszeichen, wenn er wirklich so heißen soll.");
        }
        throw error(token, what + " wurde erwartet, gefunden wurde aber " + describe(token) + ".");
    }

    // ------------------------------------------------------------ Anweisungen

    private Stmt statement() {
        Token first = peek();
        if (first.is("SELECT")) return query();
        if (first.is("WITH")) throw error(first, "WITH (benannte Teilabfragen) wird in CodeAtlas noch nicht unterstützt. Nutze stattdessen eine Unterabfrage im FROM: SELECT ... FROM (SELECT ...) AS name.");
        if (first.is("INSERT")) return insert();
        if (first.is("UPDATE")) return update();
        if (first.is("DELETE")) return delete();
        if (first.is("CREATE")) return create();
        if (first.is("DROP")) return drop();
        String hint = "";
        if (first.kind == Kind.WORD) {
            String best = Text.closest(first.text.toUpperCase(), STATEMENTS);
            if (best != null) hint = " Meintest du " + best + "?";
        }
        throw error(first, "Eine Anweisung muss mit SELECT, INSERT, UPDATE, DELETE, CREATE oder DROP beginnen, "
                + "gefunden wurde " + describe(first) + "." + hint);
    }

    /** SELECT, gegebenenfalls mit UNION / INTERSECT / EXCEPT verbunden. */
    private Stmt query() {
        Select first = select();
        if (!isSetOp(peek())) return first;
        var parts = new ArrayList<Select>();
        var ops = new ArrayList<String>();
        parts.add(first);
        while (isSetOp(peek())) {
            Token op = next();
            String name = op.text.toUpperCase();
            if (name.equals("UNION") && accept("ALL")) name = "UNION ALL";
            Select prev = parts.get(parts.size() - 1);
            if (!prev.orderBy().isEmpty() || prev.limit() != null) {
                throw error(op, "ORDER BY und LIMIT gehören ans Ende der ganzen Abfrage, nicht vor " + name + ".");
            }
            ops.add(name);
            if (!peek().is("SELECT")) throw error(peek(), "Nach " + name + " muss eine weitere SELECT-Abfrage folgen.");
            parts.add(select());
        }
        Select last = parts.get(parts.size() - 1);
        parts.set(parts.size() - 1, new Select(last.distinct(), last.items(), last.from(), last.joins(), last.where(),
                last.groupBy(), last.having(), List.of(), null, null));
        return new Compound(parts, ops, last.orderBy(), last.limit(), last.offset());
    }

    private static boolean isSetOp(Token t) {
        return t.is("UNION") || t.is("INTERSECT") || t.is("EXCEPT");
    }

    /** Unterabfrage in Klammern (die öffnende Klammer ist schon gelesen). */
    private Select subquery() {
        enter();
        Select query = select();
        depth--;
        if (isSetOp(peek())) {
            throw error(peek(), peek().text.toUpperCase() + " wird innerhalb einer Unterabfrage in CodeAtlas noch nicht unterstützt. "
                    + "Es geht nur auf der obersten Ebene einer Abfrage.");
        }
        return query;
    }

    private Select select() {
        expect("SELECT");
        boolean distinct = accept("DISTINCT");
        if (!distinct) accept("ALL");
        var items = new ArrayList<Item>();
        do {
            items.add(selectItem());
        } while (acceptOp(","));
        TableRef from = null;
        var joins = new ArrayList<Join>();
        if (accept("FROM")) {
            from = tableRef();
            while (true) {
                if (acceptOp(",")) {
                    joins.add(new Join("CROSS", tableRef(), null, null, false));
                } else if (peek().is("JOIN") || peek().is("INNER") || peek().is("LEFT") || peek().is("CROSS")
                        || peek().is("RIGHT") || peek().is("NATURAL") || peek().is("FULL")) {
                    joins.add(join());
                } else {
                    break;
                }
            }
        } else {
            for (Item item : items) {
                if (item.star()) throw error(peek(), "SELECT * braucht eine Tabelle: Ergänze FROM <Tabelle>.");
            }
        }
        Expr where = accept("WHERE") ? expr() : null;
        var groupBy = new ArrayList<Expr>();
        if (accept("GROUP")) {
            expect("BY");
            do {
                groupBy.add(expr());
            } while (acceptOp(","));
        }
        Expr having = accept("HAVING") ? expr() : null;
        var orderBy = new ArrayList<Order>();
        if (accept("ORDER")) {
            expect("BY");
            do {
                Expr e = expr();
                boolean desc = false;
                if (accept("DESC")) desc = true;
                else accept("ASC");
                orderBy.add(new Order(e, desc));
            } while (acceptOp(","));
        }
        Expr limit = null;
        Expr offset = null;
        if (accept("LIMIT")) {
            limit = expr();
            if (accept("OFFSET")) offset = expr();
            else if (acceptOp(",")) {
                offset = limit;
                limit = expr();
            }
        }
        return new Select(distinct, items, from, joins, where, groupBy, having, orderBy, limit, offset);
    }

    private Item selectItem() {
        if (acceptOp("*")) return new Item(null, null, true, null, "*");
        if ((peek().kind == Kind.WORD || peek().kind == Kind.QUOTED) && tokens.get(at + 1).op(".")
                && tokens.get(at + 2).op("*")) {
            String table = next().text;
            at += 2;
            return new Item(null, null, true, table, table + ".*");
        }
        int startPos = peek().pos;
        Expr e = expr();
        String exprText = text.substring(startPos, tokens.get(at - 1).end);
        String alias = null;
        if (accept("AS")) alias = identifier("Ein Spaltenname nach AS");
        else if (peek().kind == Kind.QUOTED
                || (peek().kind == Kind.WORD && !RESERVED.contains(peek().text.toUpperCase()))) alias = next().text;
        return new Item(e, alias, false, null, exprText);
    }

    private TableRef tableRef() {
        if (acceptOp("(")) {
            if (!peek().is("SELECT")) {
                throw error(peek(), "In Klammern nach FROM wird eine Unterabfrage (SELECT ...) erwartet, gefunden wurde " + describe(peek()) + ".");
            }
            Select sub = subquery();
            expectOp(")");
            String alias = null;
            if (accept("AS")) alias = identifier("Ein Alias-Name nach AS");
            else if (peek().kind == Kind.QUOTED
                    || (peek().kind == Kind.WORD && !RESERVED.contains(peek().text.toUpperCase()))) alias = next().text;
            return new TableRef(null, alias, sub);
        }
        String name = identifier("Ein Tabellenname");
        String alias = null;
        if (accept("AS")) alias = identifier("Ein Alias-Name nach AS");
        else if (peek().kind == Kind.QUOTED
                || (peek().kind == Kind.WORD && !RESERVED.contains(peek().text.toUpperCase()))) alias = next().text;
        return new TableRef(name, alias, null);
    }

    private Join join() {
        String type = "INNER";
        boolean natural = accept("NATURAL");
        if (peek().is("FULL")) {
            throw error(peek(), "FULL JOIN wird in CodeAtlas noch nicht unterstützt. Nutze LEFT JOIN (und ggf. die Tabellen vertauscht).");
        }
        if (accept("LEFT")) {
            type = "LEFT";
            accept("OUTER");
        } else if (accept("INNER")) {
            type = "INNER";
        } else if (accept("CROSS")) {
            type = "CROSS";
        } else if (peek().is("RIGHT")) {
            throw error(peek(), "RIGHT JOIN wird nicht unterstützt. Vertausche die Tabellen und nutze LEFT JOIN.");
        }
        expect("JOIN");
        TableRef table = tableRef();
        Expr on = null;
        List<String> using = null;
        if (natural) {
            if (type.equals("CROSS")) throw error(peek(), "NATURAL und CROSS lassen sich nicht kombinieren.");
        } else if (!type.equals("CROSS")) {
            if (accept("USING")) {
                expectOp("(");
                using = new ArrayList<>();
                do {
                    using.add(identifier("Ein Spaltenname"));
                } while (acceptOp(","));
                expectOp(")");
            } else if (peek().is("ON")) {
                at++;
                on = expr();
            } else {
                throw error(peek(), "Nach JOIN " + table.label() + " fehlt die Bedingung: ON <Tabelle1>.<Spalte> = <Tabelle2>.<Spalte> "
                        + "oder USING (<gemeinsame Spalte>).");
            }
        }
        return new Join(type, table, on, using, natural);
    }

    private Stmt insert() {
        expect("INSERT");
        expect("INTO");
        String table = identifier("Ein Tabellenname");
        List<String> columns = null;
        if (acceptOp("(")) {
            columns = new ArrayList<>();
            do {
                columns.add(identifier("Ein Spaltenname"));
            } while (acceptOp(","));
            expectOp(")");
        }
        expect("VALUES");
        var rows = new ArrayList<List<Expr>>();
        do {
            expectOp("(");
            var row = new ArrayList<Expr>();
            do {
                row.add(expr());
            } while (acceptOp(","));
            expectOp(")");
            rows.add(row);
        } while (acceptOp(","));
        return new Insert(table, columns, rows);
    }

    private Stmt update() {
        expect("UPDATE");
        String table = identifier("Ein Tabellenname");
        expect("SET");
        var sets = new ArrayList<Assignment>();
        do {
            String column = identifier("Ein Spaltenname");
            expectOp("=");
            sets.add(new Assignment(column, expr()));
        } while (acceptOp(","));
        Expr where = accept("WHERE") ? expr() : null;
        return new Update(table, sets, where);
    }

    private Stmt delete() {
        expect("DELETE");
        expect("FROM");
        String table = identifier("Ein Tabellenname");
        Expr where = accept("WHERE") ? expr() : null;
        return new Delete(table, where);
    }

    private Stmt drop() {
        expect("DROP");
        expect("TABLE");
        boolean ifExists = false;
        if (accept("IF")) {
            expect("EXISTS");
            ifExists = true;
        }
        return new DropTable(identifier("Ein Tabellenname"), ifExists);
    }

    private Stmt create() {
        expect("CREATE");
        expect("TABLE");
        boolean ifNot = false;
        if (accept("IF")) {
            expect("NOT");
            expect("EXISTS");
            ifNot = true;
        }
        String name = identifier("Ein Tabellenname");
        expectOp("(");
        var columns = new ArrayList<ColumnDef>();
        var tablePk = new ArrayList<String>();
        do {
            if (peek().is("PRIMARY")) {
                at++;
                expect("KEY");
                expectOp("(");
                do {
                    tablePk.add(identifier("Ein Spaltenname"));
                } while (acceptOp(","));
                expectOp(")");
            } else if (peek().is("FOREIGN")) {
                at++;
                expect("KEY");
                skipParens();
                expect("REFERENCES");
                identifier("Ein Tabellenname");
                if (peek().op("(")) skipParens();
            } else if (peek().is("UNIQUE") && tokens.get(at + 1).op("(")) {
                at++;
                skipParens();
            } else {
                columns.add(columnDef());
            }
        } while (acceptOp(","));
        expectOp(")");
        if (columns.isEmpty()) throw error(peek(), "Eine Tabelle braucht mindestens eine Spalte.");
        for (String key : tablePk) {
            for (int i = 0; i < columns.size(); i++) {
                ColumnDef c = columns.get(i);
                if (c.name().equalsIgnoreCase(key)) {
                    columns.set(i, new ColumnDef(c.name(), c.type(), true, c.notNull(), c.unique(), c.defaultValue()));
                }
            }
        }
        return new CreateTable(name, columns, ifNot);
    }

    private void skipParens() {
        expectOp("(");
        int depth = 1;
        while (depth > 0) {
            Token token = next();
            if (token.kind == Kind.END) throw error(token, "Die Klammer wurde nicht geschlossen.");
            if (token.op("(")) depth++;
            if (token.op(")")) depth--;
        }
    }

    private ColumnDef columnDef() {
        String name = identifier("Ein Spaltenname");
        String type = "TEXT";
        if (peek().kind == Kind.WORD && !Set.of("PRIMARY", "NOT", "UNIQUE", "DEFAULT", "REFERENCES", "NULL")
                .contains(peek().text.toUpperCase())) {
            type = next().text.toUpperCase();
            if (peek().op("(")) skipParens();
        }
        boolean pk = false;
        boolean notNull = false;
        boolean unique = false;
        Expr def = null;
        while (true) {
            if (accept("PRIMARY")) {
                expect("KEY");
                pk = true;
                accept("AUTOINCREMENT");
            } else if (accept("NOT")) {
                expect("NULL");
                notNull = true;
            } else if (accept("NULL")) {
                // ausdrücklich NULL erlaubt: nichts zu tun
            } else if (accept("UNIQUE")) {
                unique = true;
            } else if (accept("DEFAULT")) {
                def = primary();
            } else if (accept("REFERENCES")) {
                identifier("Ein Tabellenname");
                if (peek().op("(")) skipParens();
            } else {
                break;
            }
        }
        return new ColumnDef(name, type, pk, notNull, unique, def);
    }

    // ------------------------------------------------------------- Ausdrücke

    Expr expr() {
        enter();
        try {
            return or();
        } finally {
            depth--;
        }
    }

    private Expr or() {
        Expr left = and();
        while (accept("OR")) left = new Bin("OR", left, and());
        return left;
    }

    private Expr and() {
        Expr left = not();
        while (accept("AND")) left = new Bin("AND", left, not());
        return left;
    }

    private Expr not() {
        if (peek().is("NOT") && !tokens.get(at + 1).is("EXISTS")) {
            at++;
            enter();
            try {
                return new Unary("NOT", not());
            } finally {
                depth--;
            }
        }
        return comparison();
    }

    private Expr comparison() {
        Expr left = concat();
        while (true) {
            Token token = peek();
            if (token.kind == Kind.OP && Set.of("=", "==", "<>", "!=", "<", ">", "<=", ">=").contains(token.text)) {
                at++;
                if (token.text.equals("==")) {
                    throw error(token, "In SQL vergleicht man mit einem einfachen = (nicht ==).");
                }
                String op = token.text.equals("!=") ? "<>" : token.text;
                left = new Bin(op, left, concat());
            } else if (accept("IS")) {
                boolean negated = accept("NOT");
                expect("NULL");
                left = new IsNull(left, negated);
            } else {
                boolean negated = false;
                int save = at;
                if (peek().is("NOT")) {
                    negated = true;
                    at++;
                }
                if (accept("BETWEEN")) {
                    Expr low = concat();
                    expect("AND");
                    left = new Between(left, low, concat(), negated);
                } else if (accept("IN")) {
                    expectOp("(");
                    if (peek().is("SELECT")) {
                        Select query = subquery();
                        expectOp(")");
                        left = new InSub(left, query, negated);
                    } else {
                        var values = new ArrayList<Expr>();
                        do {
                            values.add(expr());
                        } while (acceptOp(","));
                        expectOp(")");
                        left = new InList(left, values, negated);
                    }
                } else if (accept("LIKE")) {
                    left = new Like(left, concat(), negated);
                } else {
                    at = save;
                    return left;
                }
            }
        }
    }

    private Expr concat() {
        Expr left = additive();
        while (acceptOp("||")) left = new Bin("||", left, additive());
        return left;
    }

    private Expr additive() {
        Expr left = multiplicative();
        while (peek().op("+") || peek().op("-")) {
            String op = next().text;
            left = new Bin(op, left, multiplicative());
        }
        return left;
    }

    private Expr multiplicative() {
        Expr left = unary();
        while (peek().op("*") || peek().op("/") || peek().op("%")) {
            String op = next().text;
            left = new Bin(op, left, unary());
        }
        return left;
    }

    private Expr unary() {
        if (peek().op("-") || peek().op("+")) {
            boolean minus = next().text.equals("-");
            enter();
            try {
                Expr inner = unary();
                return minus ? new Unary("-", inner) : inner;
            } finally {
                depth--;
            }
        }
        return primary();
    }

    private Expr primary() {
        Token token = peek();
        switch (token.kind) {
            case NUMBER -> {
                at++;
                try {
                    if (token.text.contains(".") || token.text.contains("e") || token.text.contains("E")) {
                        return new Lit(Double.parseDouble(token.text));
                    }
                    try {
                        return new Lit(Long.parseLong(token.text));
                    } catch (NumberFormatException tooBig) {
                        return new Lit(Double.parseDouble(token.text)); // wie SQLite: zu große Ganzzahl wird REAL
                    }
                } catch (NumberFormatException e) {
                    throw error(token, "'" + token.text + "' ist keine gültige Zahl.");
                }
            }
            case STRING -> {
                at++;
                return new Lit(token.text);
            }
            case OP -> {
                if (token.op("(")) {
                    at++;
                    if (peek().is("SELECT")) {
                        Select query = subquery();
                        expectOp(")");
                        return new Sub(query);
                    }
                    Expr inner = expr();
                    expectOp(")");
                    return inner;
                }
                throw error(token, "Hier wurde ein Wert oder Spaltenname erwartet, gefunden wurde '" + token.text + "'.");
            }
            case END -> throw error(token, "Der Ausdruck ist unvollständig: Es fehlt ein Wert oder Spaltenname am Ende.");
            default -> {
            }
        }
        if (token.is("NULL")) { at++; return new Lit(null); }
        if (token.is("TRUE")) { at++; return new Lit(1L); }
        if (token.is("FALSE")) { at++; return new Lit(0L); }
        if (token.is("EXISTS") || (token.is("NOT") && tokens.get(at + 1).is("EXISTS"))) {
            boolean negated = accept("NOT");
            expect("EXISTS");
            expectOp("(");
            Select query = subquery();
            expectOp(")");
            return new Exists(query, negated);
        }
        if (token.is("CAST") && tokens.get(at + 1).op("(")) {
            at += 2;
            Expr inner = expr();
            expect("AS");
            if (peek().kind != Kind.WORD) throw error(peek(), "Nach AS wurde ein Typname erwartet (INTEGER, REAL oder TEXT).");
            String type = next().text.toUpperCase();
            if (peek().op("(")) skipParens();
            expectOp(")");
            return new Cast(inner, type);
        }
        if (token.is("CASE")) {
            at++;
            var conditions = new ArrayList<Expr>();
            var results = new ArrayList<Expr>();
            while (accept("WHEN")) {
                conditions.add(expr());
                expect("THEN");
                results.add(expr());
            }
            if (conditions.isEmpty()) throw error(peek(), "Nach CASE wurde WHEN <Bedingung> THEN <Wert> erwartet.");
            Expr otherwise = accept("ELSE") ? expr() : null;
            expect("END");
            return new CaseWhen(conditions, results, otherwise);
        }
        if (token.kind == Kind.WORD && RESERVED.contains(token.text.toUpperCase())) {
            throw error(token, "Hier wurde ein Wert oder Spaltenname erwartet, aber '" + token.text
                    + "' ist ein SQL-Schlüsselwort. Fehlt vielleicht etwas davor (z. B. ein Wert nach dem Operator)?");
        }
        at++;
        String name = token.text;
        if (peek().op("(") && token.kind == Kind.WORD) {
            at++;
            boolean distinct = accept("DISTINCT");
            if (acceptOp("*")) {
                expectOp(")");
                return new Func(name.toUpperCase(), List.of(), true, false);
            }
            var args = new ArrayList<Expr>();
            if (!peek().op(")")) {
                do {
                    args.add(expr());
                } while (acceptOp(","));
            }
            expectOp(")");
            return new Func(name.toUpperCase(), args, false, distinct);
        }
        if (peek().op(".")) {
            at++;
            String column = identifier("Ein Spaltenname nach dem Punkt");
            return new Col(name, column);
        }
        return new Col(null, name);
    }
}
