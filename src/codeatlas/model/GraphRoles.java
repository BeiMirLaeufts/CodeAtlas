package codeatlas.model;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Zuordnung von Variablen und Feldern des Schülerprogramms zu Rollen der Graphansicht.
 * Eine Rolle ohne Eintrag ist "automatisch" (Namenserkennung), "keine" schaltet sie ab.
 */
public final class GraphRoles {
    public enum Role {
        NODES("Knotenmenge", "Liste, Set oder Array der Knoten (Namen, Zahlen oder Knotenobjekte)", List.of()),
        EDGES("Kanten", "Kantenliste, Adjazenzliste oder Adjazenzmatrix, passend zum gewählten Format", List.of()),
        CURRENT("Aktueller Knoten / Kante", "Der Knoten (oder die Kante), den der Algorithmus gerade bearbeitet",
                List.of("node", "current", "aktuell", "knoten", "edge", "kante", "best")),
        VISITED("Besucht", "Set oder Liste besuchter Knoten, Map Knoten→true oder boolean-Array",
                List.of("visited", "besucht", "seen", "order", "reihenfolge", "markiert")),
        FRONTIER("Warteschlange / Stack", "Knoten, die als Nächstes drankommen (Reihenfolge wird nummeriert)",
                List.of("queue", "stack", "warteschlange", "stapel", "frontier", "open", "pq")),
        DISTANCE("Wert am Knoten (z. B. Distanz)", "Map Knoten→Zahl oder Array/Liste in Knotenreihenfolge",
                List.of("dist", "distance", "distanz", "abstand", "indegree", "eingangsgrad", "component",
                        "komponente")),
        MARKED_EDGES("Markierte Kanten (z. B. Spannbaum)", "Liste von Kanten, die grün hervorgehoben werden",
                List.of("tree", "mst", "baum", "spannbaum", "result", "ergebnis", "path", "pfad"));

        private final String label;
        private final String help;
        private final List<String> autoNames;

        Role(String label, String help, List<String> autoNames) {
            this.label = label;
            this.help = help;
            this.autoNames = autoNames;
        }

        public String label() {
            return label;
        }

        public String help() {
            return help;
        }

        /** Namen, bei denen die automatische Erkennung die Rolle zuordnet (in Rangfolge). */
        public List<String> autoNames() {
            return autoNames;
        }
    }

    public enum EdgeFormat {
        EDGE_LIST("Kantenliste (Kante/Objekt/\"A-B:3\")"),
        ADJACENCY_LIST("Adjazenzliste (Map oder Liste von Nachbarn)"),
        MATRIX("Adjazenzmatrix (int[][] / boolean[][])");

        private final String label;

        EdgeFormat(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Direction {
        AUTO("automatisch"), DIRECTED("gerichtet"), UNDIRECTED("ungerichtet");

        private final String label;

        Direction(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** Wert für "keine Zuordnung". */
    public static final String NONE = "-";
    public static final GraphRoles AUTO = new GraphRoles(Map.of(), EdgeFormat.EDGE_LIST, Direction.AUTO);

    private final Map<Role, String> variables;
    private final EdgeFormat format;
    private final Direction direction;

    public GraphRoles(Map<Role, String> variables, EdgeFormat format, Direction direction) {
        this.variables = variables.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(variables));
        this.format = format;
        this.direction = direction;
    }

    /** Eingestellter Variablenname, NONE oder null (automatisch). */
    public String binding(Role role) {
        return variables.get(role);
    }

    public EdgeFormat format() {
        return format;
    }

    public Direction direction() {
        return direction;
    }

    public GraphRoles with(Role role, String variable) {
        var copy = new EnumMap<Role, String>(Role.class);
        copy.putAll(variables);
        if (variable == null) copy.remove(role);
        else copy.put(role, variable);
        return new GraphRoles(copy, format, direction);
    }

    public GraphRoles withFormat(EdgeFormat format) {
        return new GraphRoles(variables, format, direction);
    }

    public GraphRoles withDirection(Direction direction) {
        return new GraphRoles(variables, format, direction);
    }

    /** Wahr, wenn Knoten oder Kanten aus dem Programm gelesen werden sollen. */
    public boolean derivesStructure() {
        return isBound(Role.NODES) || isBound(Role.EDGES);
    }

    private boolean isBound(Role role) {
        String name = variables.get(role);
        return name != null && !name.equals(NONE);
    }

    public Properties toProperties() {
        var properties = new Properties();
        for (var entry : variables.entrySet()) {
            properties.setProperty("rolle." + entry.getKey().name(), entry.getValue());
        }
        properties.setProperty("kantenformat", format.name());
        properties.setProperty("richtung", direction.name());
        return properties;
    }

    public static GraphRoles fromProperties(Properties properties) {
        var variables = new EnumMap<Role, String>(Role.class);
        for (Role role : Role.values()) {
            String name = properties.getProperty("rolle." + role.name());
            if (name != null && !name.isBlank()) variables.put(role, name.strip());
        }
        return new GraphRoles(variables, enumValue(EdgeFormat.class, properties.getProperty("kantenformat"),
                EdgeFormat.EDGE_LIST), enumValue(Direction.class, properties.getProperty("richtung"), Direction.AUTO));
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String name, E fallback) {
        if (name == null) return fallback;
        try {
            return Enum.valueOf(type, name.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return fallback;
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof GraphRoles roles && variables.equals(roles.variables)
                && format == roles.format && direction == roles.direction;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(variables, format, direction);
    }
}
