package codeatlas.model;

/**
 * Ein Problem eines Laufs (Compilerfehler, Laufzeitfehler oder Abbruch durch ein Limit)
 * mit Ort im Projekt und einer schülergerechten Erklärung.
 *
 * @param file Pfad der Datei relativ zum Projekt ("" wenn unbekannt)
 * @param line Zeilennummer ab 1 (0 wenn unbekannt)
 */
public record Problem(Kind kind, String file, int line, String title, String explanation) {
    public enum Kind {
        COMPILE("Compilerfehler"), RUNTIME("Laufzeitfehler"), LIMIT("Abbruch");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public Problem {
        file = file == null ? "" : file;
        title = title == null ? "" : title;
        explanation = explanation == null ? "" : explanation;
    }

    public String location() {
        return (file.isEmpty() ? "" : file + ", ") + (line > 0 ? "Zeile " + line : "");
    }
}
