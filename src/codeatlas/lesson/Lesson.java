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
            currentSpec = args.length == 0 ? GraphSpec.sample() : GraphSpec.decode(args[0]);
        }
        return currentSpec;
    }
}
