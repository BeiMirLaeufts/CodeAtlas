package codeatlas.school;

/** Die Verbindung zwischen Schulmodus und dem Editor der Hauptoberfläche. */
public interface SchoolHost {
    /** Aktueller Quellcode im Editor. */
    String source();

    /** Dateiname des Editors, z. B. Main.java. */
    String fileName();

    /** Ersetzt den Editorinhalt (die Hauptoberfläche fragt bei ungespeicherten Änderungen nach). */
    void loadSource(String source, String fileName);

    /** Gibt false zurück, wenn die Nutzerin das Ersetzen des Editorinhalts ablehnt. */
    boolean confirmReplace();
}
