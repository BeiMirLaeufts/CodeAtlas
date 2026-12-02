package codeatlas.model;

import javax.lang.model.SourceVersion;

public record TreeSpec(String root, String left, String right, String label, String focus) {
    public TreeSpec {
        root = identifier(root, "Wurzelvariable");
        left = identifier(left, "Linkes Kind");
        right = identifier(right, "Rechtes Kind");
        label = identifier(label, "Wert");
        focus = focus.strip();
        if (!focus.isEmpty()) {
            focus = identifier(focus, "Aktiver Knoten");
        }
        if (left.equals(right) || label.equals(left) || label.equals(right)) {
            throw new IllegalArgumentException("Linkes Kind, rechtes Kind und Wert brauchen verschiedene Feldnamen.");
        }
    }

    public static TreeSpec defaults() {
        return new TreeSpec("root", "left", "right", "value", "node");
    }

    private static String identifier(String name, String field) {
        String value = name.strip();
        if (!SourceVersion.isIdentifier(value) || SourceVersion.isKeyword(value)) {
            throw new IllegalArgumentException(field + " braucht einen gültigen Java-Namen.");
        }
        return value;
    }
}
