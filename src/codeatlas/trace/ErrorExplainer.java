package codeatlas.trace;

import codeatlas.model.Problem;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Übersetzt Compiler- und Laufzeitfehler in kurze, schülergerechte deutsche Erklärungen.
 * Reine Textlogik ohne Abhängigkeit zu JDI oder Swing, damit sie einfach testbar bleibt.
 */
public final class ErrorExplainer {
    private static final Pattern THREAD_EXCEPTION = Pattern.compile(
            "(?m)^Exception in thread \"[^\"]*\" ([\\w.$]+)(?::[ ]?(.*))?$");
    private static final Pattern INDEX_LENGTH = Pattern.compile("Index (-?\\d+) out of bounds for length (\\d+)");
    private static final Pattern NULL_VARIABLE = Pattern.compile("because \"([^\"]+)\" is null");
    private static final Pattern NULL_METHOD = Pattern.compile("Cannot invoke \"([^\"]+)\"");
    private static final Pattern NULL_FIELD = Pattern.compile("Cannot (?:read|assign) field \"([^\"]+)\"");
    private static final Pattern NUMBER_INPUT = Pattern.compile("For input string: \"(.*)\"");

    private ErrorExplainer() {}

    /** Fehlertyp und Meldung aus der ersten "Exception in thread"-Zeile von stderr. */
    public record Parsed(String type, String detail) {}

    public static Parsed parseStackTrace(String stderr) {
        Matcher matcher = THREAD_EXCEPTION.matcher(stderr == null ? "" : stderr);
        if (matcher.find()) {
            return new Parsed(matcher.group(1), matcher.group(2) == null ? "" : matcher.group(2).strip());
        }
        return new Parsed("", "");
    }

    /** Erklärung zu einem javac-Fehlercode (z. B. "compiler.err.cant.resolve.location"). */
    public static String compile(String code, String message) {
        String c = code == null ? "" : code;
        if (c.contains("cant.resolve")) {
            return "Java kennt diesen Namen nicht. Häufige Ursachen: Tippfehler (Groß- und Kleinschreibung zählt!), "
                    + "die Variable wurde nicht deklariert oder liegt in einem anderen Block, oder ein import fehlt.";
        }
        if (c.contains("premature.eof")) {
            return "Die Datei endet zu früh. Wahrscheinlich fehlt irgendwo eine schließende geschweifte Klammer }.";
        }
        if (c.endsWith(".expected") || c.contains(".expected2") || c.contains(".expected3") || c.contains(".expected4")) {
            if (message != null && message.contains("';'")) {
                return "Am Ende einer Anweisung fehlt ein Semikolon ;. Schau am Ende der angezeigten Zeile "
                        + "oder der Zeile davor nach.";
            }
            return "An dieser Stelle fehlt ein Zeichen (zum Beispiel eine Klammer oder ein Semikolon). "
                    + "Prüfe, ob jede öffnende Klammer eine schließende hat.";
        }
        if (c.contains("not.stmt")) {
            return "Das ist keine vollständige Anweisung. Vielleicht fehlt eine Zuweisung (=) "
                    + "oder ein Methodenaufruf mit Klammern ().";
        }
        if (c.contains("illegal.start.of")) {
            return "Hier kann Java den Code nicht lesen. Meist ist davor eine Klammer oder ein Semikolon "
                    + "falsch gesetzt oder eine Anweisung steht außerhalb einer Methode.";
        }
        if (c.contains("missing.ret.stmt")) {
            return "Die Methode soll einen Wert zurückgeben, tut das aber nicht in jedem Fall. "
                    + "Prüfe, ob am Ende (und in jedem if-Zweig) ein return steht.";
        }
        if (c.contains("prob.found.req") || c.contains("incompatible")) {
            return "Die Datentypen passen nicht zusammen, zum Beispiel ein Text (String) in einer Zahl-Variablen "
                    + "oder eine Kommazahl (double) in einer ganzen Zahl (int). Prüfe die Typen links und rechts vom =.";
        }
        if (c.contains("var.might.not.have.been.initialized") || c.contains("var.not.initialized")) {
            return "Die Variable wird benutzt, bevor sie einen Wert bekommen hat. Gib ihr beim Anlegen einen Startwert.";
        }
        if (c.contains("unreported.exception")) {
            return "Diese Methode kann einen geprüften Fehler auslösen. Umgib den Aufruf mit try/catch "
                    + "oder erweitere die Methode um \"throws ...\".";
        }
        if (c.contains("cant.apply.symbol") || c.contains("cant.apply.symbols")) {
            return "Die Methode oder der Konstruktor wird mit falschen Argumenten aufgerufen: "
                    + "falsche Anzahl oder falsche Datentypen. Vergleiche mit der Definition.";
        }
        if (c.contains("already.defined")) {
            return "Dieser Name ist an dieser Stelle schon vergeben. Wähle einen anderen Namen "
                    + "oder lass die zweite Deklaration (den Typ davor) weg.";
        }
        if (c.contains("non-static.cant.be.ref")) {
            return "In einer statischen Methode (zum Beispiel main) kann man nicht direkt auf nicht-statische "
                    + "Variablen oder Methoden zugreifen. Erzeuge zuerst ein Objekt mit new oder mache das Mitglied static.";
        }
        if (c.contains("else.without.if")) {
            return "Ein else ohne passendes if. Meistens stimmt eine Klammer { } davor nicht oder ein Semikolon "
                    + "steht direkt hinter der if-Bedingung.";
        }
        if (c.contains("unclosed.str.lit") || c.contains("unclosed.char.lit")) {
            return "Ein Text in Anführungszeichen \"...\" wurde nicht geschlossen. Es fehlt das abschließende \".";
        }
        if (c.contains("class.public.should.be.in.file")) {
            return "Eine öffentliche Klasse muss genauso heißen wie ihre Datei (Groß- und Kleinschreibung beachten).";
        }
        if (c.contains("report.access") || c.contains("not.def.public.cant.access")) {
            return "Auf diese Variable oder Methode darf von außen nicht zugegriffen werden (private). "
                    + "Nutze eine öffentliche Methode (Getter) oder ändere die Sichtbarkeit.";
        }
        if (c.contains("cant.deref")) {
            return "Auf einfachen Werten wie int oder double gibt es keine Methoden. Der Punkt (.) funktioniert "
                    + "nur bei Objekten.";
        }
        if (c.contains("unreachable")) {
            return "Dieser Code kann nie erreicht werden, zum Beispiel weil davor schon ein return, break oder eine "
                    + "Endlosschleife steht.";
        }
        if (c.contains("operator.cant.be.applied")) {
            return "Dieser Operator passt nicht zu den Datentypen. Texte vergleicht man zum Beispiel mit equals(...) "
                    + "und nicht mit < oder -.";
        }
        if (c.contains("cant.assign.val")) {
            return "Eine final-Variable darf nur einmal einen Wert bekommen und kann danach nicht mehr geändert werden.";
        }
        if (c.contains("does.not.override.abstract")) {
            return "Die Klasse verspricht (implements/extends), alle Methoden zu liefern, "
                    + "implementiert aber nicht alle. Ergänze die fehlenden Methoden.";
        }
        return "Der Java-Compiler meldet hier einen Fehler. Lies die Meldung genau und prüfe die angezeigte Zeile "
                + "sowie die Zeile davor.";
    }

    /** Erzeugt ein Problem für eine ungefangene Ausnahme. */
    public static Problem runtime(String type, String detail, String file, int line) {
        String simple = type.substring(type.lastIndexOf('.') + 1);
        String d = detail == null ? "" : detail;
        String text = switch (simple) {
            case "NullPointerException" -> nullPointer(d);
            case "ArrayIndexOutOfBoundsException" -> {
                Matcher m = INDEX_LENGTH.matcher(d);
                yield m.find() ? indexText("Feld (Array)", m.group(1), m.group(2))
                        : "Du greifst auf eine Position im Feld zu, die es nicht gibt. Gültig sind 0 bis Länge - 1.";
            }
            case "StringIndexOutOfBoundsException" -> {
                Matcher m = INDEX_LENGTH.matcher(d);
                if (m.find()) {
                    yield indexText("Text (String)", m.group(1), m.group(2));
                }
                yield "Du greifst auf eine Textposition zu, die es nicht gibt. Gültig sind 0 bis Länge - 1"
                        + (d.isEmpty() ? "." : " (" + d + ").");
            }
            case "IndexOutOfBoundsException" -> {
                Matcher m = INDEX_LENGTH.matcher(d);
                yield m.find() ? indexText("Liste", m.group(1), m.group(2))
                        : "Du greifst auf eine Listenposition zu, die es nicht gibt. Gültig sind 0 bis size() - 1.";
            }
            case "ArithmeticException" -> d.contains("by zero")
                    ? "Es wurde durch 0 geteilt. Das ist bei ganzen Zahlen nicht erlaubt. "
                    + "Prüfe vor dem Teilen, dass der Teiler nicht 0 ist."
                    : "Bei einer Rechnung ist ein Fehler aufgetreten: " + d;
            case "NumberFormatException" -> {
                Matcher m = NUMBER_INPUT.matcher(d);
                yield "Der Text " + (m.find() ? "\"" + m.group(1) + "\" " : "")
                        + "lässt sich nicht in eine Zahl umwandeln. Er darf nur Ziffern (und ggf. Minus bzw. Komma-Punkt) "
                        + "enthalten, keine Leerzeichen oder Buchstaben.";
            }
            case "ClassCastException" -> "Ein Objekt wurde in einen Typ umgewandelt (Cast), zu dem es nicht gehört. "
                    + "Prüfe vorher mit instanceof oder nutze den richtigen Typ.";
            case "NegativeArraySizeException" -> "Ein Feld kann keine negative Länge haben. Prüfe die Größe beim Anlegen.";
            case "StackOverflowError" -> "Der Aufrufstapel ist voll: Eine Methode ruft sich immer wieder selbst auf, "
                    + "ohne anzuhalten (endlose Rekursion). Prüfe, ob es einen Abbruchfall gibt "
                    + "und ob sich der Aufruf diesem Abbruchfall wirklich annähert.";
            case "OutOfMemoryError" -> "Der Speicher ist voll. Wahrscheinlich wächst eine Liste oder ein Feld "
                    + "ohne Ende, zum Beispiel in einer Endlosschleife.";
            case "InputMismatchException" -> "Die Eingabe hat nicht den erwarteten Typ, zum Beispiel Text, "
                    + "wo der Scanner eine Zahl lesen wollte. Prüfe den Inhalt im Tab \"Eingabe\".";
            case "NoSuchElementException" -> d.contains("No line found") || d.isEmpty() || d.contains("No such element")
                    ? "Das Programm wollte mehr Eingaben lesen, als im Tab \"Eingabe\" stehen "
                    + "(oder ein leeres Element wurde abgefragt). Ergänze Eingaben oder prüfe vorher mit hasNext()/isEmpty()."
                    : "Es wurde ein Element abgefragt, das nicht vorhanden ist: " + d;
            case "ConcurrentModificationException" -> "Eine Liste wurde verändert, während eine Schleife darüber lief. "
                    + "Nutze eine normale for-Schleife mit Index oder einen Iterator mit remove().";
            case "UnsupportedOperationException" -> "Diese Operation ist nicht erlaubt. Oft ist die Liste "
                    + "unveränderlich (zum Beispiel erzeugt mit List.of(...)).";
            case "IllegalArgumentException" -> "Einer Methode wurde ein ungültiger Wert übergeben"
                    + (d.isEmpty() ? "." : ": " + d);
            case "IllegalStateException" -> "Ein Objekt wurde in einem Zustand benutzt, in dem diese Aktion nicht "
                    + "erlaubt ist" + (d.isEmpty() ? "." : ": " + d);
            case "ArrayStoreException" -> "In ein Feld wurde ein Wert des falschen Typs gespeichert.";
            default -> "Das Programm wurde mit dem Fehler " + simple + " beendet"
                    + (d.isEmpty() ? "." : ": " + d) + " Suche die markierte Zeile und prüfe die Werte der Variablen.";
        };
        String title = simple + (d.isEmpty() ? "" : ": " + d);
        return new Problem(Problem.Kind.RUNTIME, file, line, title, text);
    }

    /** Hinweis, wenn der Lauf wegen des Schrittlimits oder des Zeitlimits abgebrochen wurde. */
    public static Problem limit(boolean timeLimit, int stackDepth, String file, int line) {
        return limit(timeLimit, stackDepth, file, line, "");
    }

    /** note: "stall" (hängt in einer Zeile), "thread" (main beendet, Thread läuft) oder leer. */
    public static Problem limit(boolean timeLimit, int stackDepth, String file, int line, String note) {
        if (note.equals("thread")) {
            return new Problem(Problem.Kind.LIMIT, file, line, "main ist beendet, ein Thread läuft noch",
                    "Die Methode main ist fertig, aber ein anderer Thread (zum Beispiel ein new Thread(...)) läuft weiter. "
                    + "Ein Java-Programm endet erst, wenn alle Threads fertig sind. Prüfe, ob der Thread je endet "
                    + "oder ob du ihn mit setDaemon(true) als Hintergrund-Thread starten möchtest.");
        }
        if (note.equals("stall")) {
            return new Problem(Problem.Kind.LIMIT, file, line, "Das Programm hängt in einer Zeile",
                    "Das Programm bleibt sehr lange in derselben Zeile. Vermutlich ist das eine Endlosschleife, "
                    + "bei der Bedingung und Schleifenkörper in einer Zeile stehen (zum Beispiel while (true) { i++; }). "
                    + "Prüfe, ob sich die Schleifenbedingung je ändert." + (line > 0 ? " Die Zeile ist Zeile " + line + "." : ""));
        }
        String where = line > 0 ? " Die letzte aufgezeichnete Zeile ist Zeile " + line + "." : "";
        if (stackDepth >= 40) {
            return new Problem(Problem.Kind.LIMIT, file, line, "Sehr tiefe Rekursion",
                    "Die Methode ruft sich sehr oft selbst auf (Aufrufstapel mit " + stackDepth + " Ebenen). "
                    + "Vermutlich ist das eine endlose Rekursion: Ein Abbruchfall fehlt oder wird nie erreicht (StackOverflowError)." + where);
        }
        return new Problem(Problem.Kind.LIMIT, file, line, timeLimit ? "Zeitlimit erreicht" : "Schrittlimit erreicht",
                "Das Programm braucht sehr viele Schritte. Wahrscheinlich gibt es eine Endlosschleife: Die "
                + "Schleifenbedingung wird nie falsch oder die Schleifenvariable verändert sich nicht. "
                + "(Bei sehr großen Aufgaben kann es auch einfach zu lang für die Aufzeichnung sein.)" + where);
    }

    private static String indexText(String what, String index, String length) {
        int len = Integer.parseInt(length);
        return "Du greifst auf Position " + index + " zu, aber das " + what + " hat nur " + len + " Element"
                + (len == 1 ? "" : "e") + ". " + (len == 0 ? "Es ist leer. "
                : "Erlaubt sind die Positionen 0 bis " + (len - 1) + ". ")
                + "Typischer Fehler: Schleife mit <= statt < oder Zählung ab 1 statt ab 0.";
    }

    private static String nullPointer(String detail) {
        Matcher variable = NULL_VARIABLE.matcher(detail);
        Matcher method = NULL_METHOD.matcher(detail);
        Matcher field = NULL_FIELD.matcher(detail);
        StringBuilder text = new StringBuilder("Eine Variable hat den Wert null, zeigt also auf kein Objekt, "
                + "und trotzdem wird etwas damit gemacht. ");
        if (variable.find()) {
            String name = variable.group(1).replace("<local", "lokale Variable ").replace(">", "");
            text.append("Betroffen ist: ").append(name).append(". ");
        }
        if (method.find()) {
            text.append("Aufgerufen wurde ").append(method.group(1)).append(". ");
        } else if (field.find()) {
            text.append("Zugegriffen wurde auf das Feld ").append(field.group(1)).append(". ");
        }
        text.append("Lege das Objekt vorher mit new an oder prüfe mit if (x != null).");
        return text.toString();
    }
}
