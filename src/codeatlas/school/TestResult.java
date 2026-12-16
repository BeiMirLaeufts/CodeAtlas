package codeatlas.school;

/** Ergebnis eines einzelnen Tests mit verständlicher Erklärung. */
public record TestResult(String name, Status status, String message, String expected, String actual) {
    public enum Status {
        BESTANDEN("bestanden"), FALSCH("falsches Ergebnis"), FEHLER("Fehler beim Ausführen"),
        ZEITLIMIT("Zeitlimit überschritten"), NICHT_KOMPILIERT("nicht ausgeführt"),
        UNGEPRUEFT("Ausgabe erzeugt, Prüfung bei der Lehrkraft");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public boolean passed() {
        return status == Status.BESTANDEN;
    }
}
