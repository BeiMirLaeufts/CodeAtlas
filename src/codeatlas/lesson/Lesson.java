package codeatlas.lesson;

import codeatlas.model.GraphSpec;

public final class Lesson {
    private static Graph currentGraph;
    private static GraphSpec currentSpec;

    private Lesson() {}

    public static Graph graph(String[] args) {
        if (currentGraph == null) {
            currentGraph = new Graph(spec(args));
        }
        return currentGraph;
    }

    public static String start(String[] args) {
        return spec(args).start();
    }

    private static GraphSpec spec(String[] args) {
        if (currentSpec == null) {
            // Der Testgraph kommt über die Systemeigenschaft; args bleibt für das Programm leer.
            String encoded = System.getProperty("codeatlas.graph");
            if (encoded == null && args != null && args.length > 0) {
                encoded = args[0];
            }
            currentSpec = encoded == null || encoded.isBlank() ? GraphSpec.sample() : GraphSpec.decode(encoded);
        }
        return currentSpec;
    }
}
