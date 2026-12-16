package codeatlas.school.online;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.TreeSet;

/**
 * Zuweisung einer Aufgabe: alle Schüler oder nur bestimmte Benutzernamen ({@code tasks/<id>.assign.json}).
 * Das ist eine Sichtbarkeitsregel der App, <b>keine Zugriffskontrolle</b>: Wer den Klassencode hat, kann die
 * Schülerfassung jeder Aufgabe im Repository lesen.
 */
public record Assignment(boolean all, Set<String> users) {
    public Assignment {
        users = Set.copyOf(new TreeSet<>(users == null ? Set.of() : users));
    }

    public static Assignment everyone() {
        return new Assignment(true, Set.of());
    }

    public static Assignment only(Set<String> users) {
        return new Assignment(false, users);
    }

    public boolean includes(String user) {
        return all || users.contains(user);
    }

    byte[] toBytes() {
        var map = new LinkedHashMap<String, Object>();
        map.put("all", all);
        map.put("users", new java.util.ArrayList<>(new TreeSet<>(users)));
        return Json.write(map).getBytes(StandardCharsets.UTF_8);
    }

    static Assignment parse(byte[] data) {
        try {
            var map = Json.parseObject(new String(data, StandardCharsets.UTF_8));
            return new Assignment(Json.bool(map, "all"), Set.copyOf(Json.strings(map, "users")));
        } catch (RuntimeException exception) {
            return new Assignment(false, Set.of());
        }
    }
}
