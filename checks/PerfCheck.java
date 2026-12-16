package codeatlas.ui;

import codeatlas.model.GraphSpec;
import codeatlas.trace.RunRequest;
import codeatlas.trace.TraceRunner;

import javax.swing.*;
import java.awt.*;
import java.util.concurrent.atomic.AtomicReference;

/** Grobe Leistungsabnahme mit großzügigen Schwellen (darf auf langsamen Rechnern nicht flackern). */
public class PerfCheck {
    static final String LOOP = """
        import java.util.*;
        public class Main {
            record P(int x, String n) {}
            static class Node { int v; Node next; Node(int v){this.v=v;} }
            public static void main(String[] args) {
                int[] a = new int[20]; List<Integer> list = new ArrayList<>(); Map<String,Integer> m = new HashMap<>();
                Node head = null; String s = "hallo";
                for (int i = 0; i < 400; i++) {
                    a[i % 20] = i;
                    list.add(i);
                    if (list.size() > 10) list.remove(0);
                    m.put("k" + (i % 5), i);
                    Node n = new Node(i); n.next = head; head = n;
                    s = s + "";
                }
            }
        }
        """;

    static <T extends Component> T find(Container c, Class<T> type) {
        for (Component k : c.getComponents()) {
            if (type.isInstance(k)) return type.cast(k);
            if (k instanceof Container ct) {
                T r = find(ct, type);
                if (r != null) return r;
            }
        }
        return null;
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        var graph = GraphSpec.sample();
        long start = System.nanoTime();
        var result = new TraceRunner().run(RunRequest.single(LOOP, "Main.java", graph).withLimits(600, 60));
        double seconds = (System.nanoTime() - start) / 1e9;
        check(result.steps().size() == 600, "Aufzeichnung unvollständig: " + result.steps().size());
        check(seconds < 60, "600 Schritte brauchten " + seconds + " s");
        System.out.printf("Aufzeichnung: 600 Schritte in %.1f s%n", seconds);

        var ref = new AtomicReference<Workbench>();
        long[] ctor = new long[1];
        SwingUtilities.invokeAndWait(() -> {
            long t = System.nanoTime();
            Theme.apply();
            Workbench app = new Workbench();
            app.setSize(1380, 810);
            app.doLayout();
            ctor[0] = System.nanoTime() - t;
            ref.set(app);
        });
        check(ctor[0] < 5_000_000_000L, "Start dauert " + ctor[0] / 1_000_000 + " ms");
        System.out.printf("Start: %d ms%n", ctor[0] / 1_000_000);
        var app = ref.get();
        SwingUtilities.invokeAndWait(() -> {
            JButton run = null;
            run = findButton(app, "Code ausführen");
            run.doClick();
        });
        for (int i = 0; i < 300; i++) {
            Thread.sleep(100);
            var done = new boolean[1];
            SwingUtilities.invokeAndWait(() -> done[0] = findButton(app, "Code ausführen") != null);
            if (done[0]) break;
        }
        double[] average = new double[1];
        SwingUtilities.invokeAndWait(() -> {
            JSlider slider = find(app, JSlider.class);
            int n = slider.getMaximum();
            check(n > 25, "Keine Schritte auf der Zeitleiste");
            long t = System.nanoTime();
            for (int i = 0; i <= n; i++) {
                slider.setValue(i);
                app.paintAll(new java.awt.image.BufferedImage(1380, 810, 1).getGraphics());
            }
            average[0] = (System.nanoTime() - t) / 1e6 / (n + 1);
        });
        check(average[0] < 50, "Schrittwechsel im Mittel " + average[0] + " ms");
        System.out.printf("Schrittwechsel: %.1f ms im Mittel%n", average[0]);
        System.out.println("OK ? Leistung: Aufzeichnung, Start und Schrittwechsel innerhalb der Schwellen.");
        System.exit(0);
    }

    static JButton findButton(Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof JButton b && text.equals(b.getText())) return b;
            if (k instanceof Container ct) {
                JButton r = findButton(ct, text);
                if (r != null) return r;
            }
        }
        return null;
    }
}
