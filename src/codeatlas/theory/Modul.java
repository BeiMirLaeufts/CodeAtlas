package codeatlas.theory;

/** Die Lernmodule in Lernpfad-Reihenfolge. */
public enum Modul {
    AUTOMATEN("Endliche Automaten", "Zustände, Übergänge, Akzeptanz, NEA → DEA, Minimierung"),
    REGEX("Reguläre Ausdrücke", "Muster beschreiben und per Thompson-Konstruktion in einen Automaten übersetzen"),
    GRAMMATIK("Kontextfreie Grammatiken", "Ableitungen, Ableitungsbäume, Mehrdeutigkeit, CYK"),
    KELLER("Kellerautomaten", "Endlicher Automat mit Keller: aⁿbⁿ, Klammern, Palindrome – Konfigurationen Schritt für Schritt"),
    TURING("Turingmaschinen", "Band, Kopf, Übergangstabelle: das einfachste vollständige Rechenmodell"),
    KOMPLEXITAET("Komplexität & Berechenbarkeit", "Laufzeitwachstum messen, Grenzen des Berechenbaren (Halteproblem)");

    public final String title;
    public final String summary;

    Modul(String title, String summary) {
        this.title = title;
        this.summary = summary;
    }
}
