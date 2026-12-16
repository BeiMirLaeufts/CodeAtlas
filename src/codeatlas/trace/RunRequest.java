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
 * @param maxSteps höchstens so viele Schritte werden aufgezeichnet (0 = Standard, {@value #DEFAULT_MAX_STEPS})
 * @param timeLimitSeconds Zeitlimit des Laufs in Sekunden (0 = Standard, {@value #DEFAULT_TIME_LIMIT_SECONDS})
 */
public record RunRequest(Map<String, String> files, String mainFile, String input, GraphSpec graph,
                         int maxSteps, int timeLimitSeconds) {
    public static final int DEFAULT_MAX_STEPS = 3000;
    public static final int DEFAULT_TIME_LIMIT_SECONDS = 20;

    public RunRequest {
        files = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(files));
        input = input == null ? "" : input;
        maxSteps = maxSteps <= 0 ? DEFAULT_MAX_STEPS : Math.min(maxSteps, 20_000);
        timeLimitSeconds = timeLimitSeconds <= 0 ? DEFAULT_TIME_LIMIT_SECONDS : Math.min(timeLimitSeconds, 120);
    }

    public RunRequest(Map<String, String> files, String mainFile, String input, GraphSpec graph) {
        this(files, mainFile, input, graph, 0, 0);
    }

    public RunRequest withLimits(int maxSteps, int timeLimitSeconds) {
        return new RunRequest(files, mainFile, input, graph, maxSteps, timeLimitSeconds);
    }

    public static RunRequest single(String source, String fileName, GraphSpec graph) {
        return new RunRequest(Map.of(fileName, source), fileName, "", graph);
    }
}
