package codeatlas.trace;

import codeatlas.model.GraphSpec;

import java.util.Map;

/**
 * Alles, was für einen Lauf gebraucht wird: die Dateien eines Projekts, die Main-Datei,
 * die Eingabe für System.in und der Testgraph.
 *
 * @param files relativer Pfad (z. B. "Main.java" oder "schule/Konto.java") zu Quelltext, in fester Reihenfolge
 * @param mainFile Pfad der Datei mit der main-Methode
 * @param input Text, der dem Programm über System.in zur Verfügung steht
 */
public record RunRequest(Map<String, String> files, String mainFile, String input, GraphSpec graph) {
    public RunRequest {
        files = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(files));
        input = input == null ? "" : input;
    }

    public static RunRequest single(String source, String fileName, GraphSpec graph) {
        return new RunRequest(Map.of(fileName, source), fileName, "", graph);
    }
}
