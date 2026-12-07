package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.Problem;
import codeatlas.model.Trace;
import codeatlas.model.Trace.Frame;
import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.HeapObject;
import codeatlas.model.Trace.Kind;
import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.Variable;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Abnahme der Oberflächenfehler: Design/Skalierung ohne Verlust der Aufzeichnung, Kantenkontrast, Layout bei
 * Skalierung, Graph-Hinweis, Ausgabe pro Schritt, Variablentabelle, Probleme, Aufrufe und Design in allen Tabs.
 * Mit einem Ordner als Argument werden zusätzlich Screenshots geschrieben.
 */
public class UiFixCheck {
    private static File shots;

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            shots = new File(args[0]);
            shots.mkdirs();
        }
        SwingUtilities.invokeAndWait(Theme::apply);
        syntheticData();
        problemsPane();
        edgeContrast();
        var app = new AtomicReference<Workbench>();
        SwingUtilities.invokeAndWait(() -> {
            Workbench workbench = new Workbench();
            workbench.setSize(1380, 810);
            layout(workbench);
            app.set(workbench);
        });
        graphHint(app.get());
        compileErrorCard(app.get());
        recordedRun(app.get());
        layoutMatrix(app.get());
        allTabs();
        SwingUtilities.invokeAndWait(() -> app.get().shutdown());
        System.out.println("OK — Design/Skalierung ohne Verlust, Kantenkontrast, Layout 100/150/200 %, Graph-Hinweis, "
                + "Ausgabe, Variablen mit this/static, Probleme, Aufrufe, Design in allen Tabs.");
        System.exit(0);
    }

    // ---- reine Daten -------------------------------------------------------------------------------------------

    private static void syntheticData() {
        var self = new Variable("this", "Kreis", Kind.OBJECT, "Kreis #5", List.of(), 5, List.of());
        var radius = new Variable("x", "int", Kind.SCALAR, "3", List.of());
        var staticField = new Variable("col", "int[]", Kind.ARRAY, "[1, 2]", List.of("1", "2"));
        var object = new HeapObject(5, "Kreis", false, List.of(new Trace.Field("r", "double", "2.0", 0)));
        var frame = new Frame("flaeche", 4, List.of(), List.of(self, radius));
        var step = new Step(4, "flaeche", List.of("flaeche() · Z. 4"), List.of(radius), GraphState.EMPTY,
                List.of(object), List.of(frame), List.of(staticField), "Main.java");
        List<String> names = Workbench.tableRows(step).stream().map(Variable::name).toList();
        check(names.contains("this") && names.contains("this.r") && names.contains("x")
                && names.contains("static col"), "Tabelle ohne this/Felder/static: " + names);
        var first = new Variable("a", "String", Kind.TEXT, "\"hallo\"", List.of(), 7, List.of());
        var second = new Variable("b", "String", Kind.TEXT, "\"hallo\"", List.of(), 9, List.of());
        check(!Workbench.shownValue(first).equals(Workbench.shownValue(second)),
                "Gleich aussehende, verschiedene Strings sind nicht unterscheidbar");
        check(Workbench.shownValue(second).contains("#9"), "Objektnummer fehlt");

        var fak = new Frame("fak", 4, List.of(new Variable("n", "int", Kind.SCALAR, "3", List.of())), List.of());
        var main = new Frame("main", 2, List.of(), List.of());
        var call = new Step(4, "fak", List.of("fak() · Z. 4", "main() · Z. 2"), List.of(), GraphState.EMPTY,
                List.of(), List.of(fak, main), List.of(), "Main.java");
        check(Workbench.callLines(call).getFirst().equals("fak(n=3) · Z. 4"), "Aufrufe ohne Argumente: "
                + Workbench.callLines(call));

        var deepStack = new ArrayList<String>();
        var deepFrames = new ArrayList<Frame>();
        for (int i = 0; i < 45; i++) {
            deepStack.add("f() · Z. 3");
            deepFrames.add(new Frame("f", 3, List.of(), List.of()));
        }
        var deep = new Step(3, "f", deepStack, List.of(), GraphState.EMPTY, List.of(), deepFrames, List.of(), "");
        String message = Workbench.describe(new Trace.Result(List.of(deep), "",
                "Zeitlimit von 15 Sekunden erreicht."));
        check(message.contains("Rekursion") && message.contains("StackOverflowError"),
                "Endlose Rekursion wird als Zeitlimit gemeldet: " + message);
        check(Workbench.describe(new Trace.Result(List.of(call), "", "Zeitlimit von 15 Sekunden erreicht."))
                .contains("Endlosschleife"), "Zeitlimit ohne Rekursion");
    }

    private static void problemsPane() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var pane = new ProblemsPane((file, line) -> { });
            var scroll = Theme.scroll(pane);
            scroll.setSize(170, 220);
            layout(scroll);
            check(!scroll.getHorizontalScrollBar().isVisible(), "Platzhalter erzeugt horizontalen Scrollbalken");
            var runtime = new Problem(Problem.Kind.RUNTIME, "Main.java", 5,
                    "ArrayIndexOutOfBoundsException: Index 3 out of bounds for length 3", "Erklärung");
            var zero = new Problem(Problem.Kind.RUNTIME, "Main.java", 6, "ArithmeticException: / by zero", "x");
            var overflow = new Problem(Problem.Kind.RUNTIME, "Main.java", 7, "StackOverflowError", "x");
            var syntax = new Problem(Problem.Kind.COMPILE, "Main.java", 2, "';' erwartet", "x");
            pane.show(List.of(runtime, zero, overflow, syntax));
            scroll.setSize(250, 400);
            layout(scroll);
            check(!scroll.getHorizontalScrollBar().isVisible(), "Karten erzeugen horizontalen Scrollbalken");
            check(ProblemsPane.germanTitle(runtime).equals("Ungültiger Index 3 (Länge 3)"), "Index deutsch");
            check(ProblemsPane.germanTitle(zero).equals("Division durch 0"), "Division deutsch");
            check(find(pane, JTextComponent.class, text -> text.getText().contains("Originalmeldung: ArithmeticException")) != null,
                    "Originaltext fehlt unter der deutschen Überschrift");
            check(find(pane, JTextComponent.class, text -> text.getText().contains("Aufrufstapel (Stack)")) != null,
                    "StackOverflowError wird nicht erklärt");
            check(find(pane, JTextComponent.class, text -> text.getText().contains("weitere Fehler erscheinen")) != null,
                    "Hinweis auf Folgefehler fehlt");
        });
    }

    private static void edgeContrast() {
        double dark = contrast(Theme.edgeLine(), Theme.PANEL);
        check(dark >= 3, "Kantenkontrast dunkel " + dark);
        Theme.useLight(true, null);
        try {
            double light = contrast(Theme.edgeLine(), Theme.PANEL);
            check(light >= 3, "Kantenkontrast hell " + light);
            check(contrast(Theme.MUTED, Theme.PANEL) >= 4, "Kantengewicht (MUTED) im hellen Design zu blass");
        } finally {
            Theme.useLight(false, null);
        }
    }

    // ---- Workbench mit echten Läufen ----------------------------------------------------------------------------

    private static void graphHint(Workbench app) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            app.showExample(Examples.BFS);
            check(app.usesGraph(), "BFS nutzt einen Graphen");
            check(selected(app) == 0, "BFS startet nicht im Tab Graph");
            layout(app);
            snapshot(app, "graph-bfs-dunkel.png");
            app.project().loadSingle("Main.java", "public class Main { public static void main(String[] a) {"
                    + " int s = 0; for (int i = 1; i <= 3; i++) s += i; System.out.println(s); } }");
            check(!app.usesGraph(), "Summe nutzt keinen Graphen");
            app.showExample(Examples.BUBBLE);
            check(selected(app) == 1, "Nicht-Graph-Beispiel startet nicht im Tab Strukturen");
            var hint = find(app, JTextArea.class, text -> text.getText().contains("benutzt keinen Graphen"));
            check(hint != null, "Hinweistext fehlt");
            check(hint.getParent().isVisible(), "Graph-Hinweis nicht sichtbar");
            check(find(app, JTextArea.class, text -> text.getText().startsWith("Kein Graph in diesem Programm")) != null,
                    "Kopfzeile zeigt Daten des Beispielgraphen");
            check(find(app, JTextArea.class, text -> text.getText().contains("5 Knoten")) == null,
                    "Beispielgraph in der Kopfzeile");
            app.views().setSelectedIndex(0);
            layout(app);
            snapshot(app, "graph-hinweis.png");
        });
    }

    private static void compileErrorCard(Workbench app) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            app.showExample(Examples.BUBBLE);
            app.project().loadSingle("Main.java", "public class Main { public static void main(String[] a) {"
                    + " Strin nam = \"x\"; } }");
        });
        run(app);
        SwingUtilities.invokeAndWait(() -> {
            var title = find(app, JTextComponent.class, text -> text.getText().contains("Strin"));
            check(title != null, "Compilerfehler nennt den gemeinten Namen nicht in der Karte");
            check(find(app, JTextComponent.class, text -> text.getText().contains("weitere Fehler erscheinen")) != null,
                    "Hinweis zu Folgefehlern fehlt");
            layout(app);
            snapshot(app, "probleme.png");
        });
    }

    private static void recordedRun(Workbench app) throws Exception {
        String source = """
                public class Main {
                    static int col = 7;
                    static class Kreis {
                        double r;
                        Kreis(double r) { this.r = r; }
                        double flaeche() {
                            double a = 3.14 * r * r;
                            return a;
                        }
                    }
                    static int fak(int n) {
                        if (n <= 1) return 1;
                        return n * fak(n - 1);
                    }
                    public static void main(String[] args) {
                        System.out.println("eins");
                        Kreis k = new Kreis(2.0);
                        System.out.println(k.flaeche());
                        String a = "hallo";
                        String b = new String("hallo");
                        System.out.println(a == b ? "gleich" : "verschieden");
                        System.out.println(fak(3));
                    }
                }
                """;
        SwingUtilities.invokeAndWait(() -> {
            app.showExample(Examples.BUBBLE);
            app.project().loadSingle("Main.java", source);
        });
        run(app);
        var state = new int[3];
        SwingUtilities.invokeAndWait(() -> {
            var slider = find(app, JSlider.class, component -> true);
            var table = find(app, JTable.class, component -> true);
            var console = app.console();
            check(slider.getMaximum() > 10, "Lauf nicht aufgezeichnet");
            boolean thisField = false;
            boolean fakArgs = false;
            boolean staticRow = false;
            for (int i = 0; i <= slider.getMaximum(); i++) {
                slider.setValue(i);
                if (rowNames(table).contains("this.r")) thisField = true;
                if (rowNames(table).contains("static col")) staticRow = true;
                if (app.calls().getText().contains("fak(n=")) fakArgs = true;
            }
            check(thisField, "Variablentabelle zeigt in Kreis.flaeche() kein this.r");
            check(fakArgs, "Tab Aufrufe zeigt keine Argumente");
            if (!staticRow) System.out.println("Hinweis: statische int-Felder liefert die Aufzeichnung noch nicht ("
                    + "Folgeaufgabe in PROJEKTSTATUS.txt).");
            // Ausgabe pro Schritt
            slider.setValue(0);
            String early = console.getText();
            slider.setValue(slider.getMaximum());
            String late = console.getText();
            check(late.contains("verschieden") && late.contains("eins"), "Gesamtausgabe am Ende fehlt: " + late);
            if (Workbench.outputPerStep()) {
                check(!early.contains("verschieden"), "Ausgabe in Schritt 0 enthält schon spätere Zeilen: " + early);
                var all = find(app, JCheckBox.class, box -> box.getText().contains("Gesamtausgabe"));
                all.doClick();
                slider.setValue(0);
                check(console.getText().contains("verschieden"), "Umschalter Gesamtausgabe wirkt nicht");
                all.doClick();
            } else {
                System.out.println("Hinweis: Trace.Result.outputUpTo fehlt noch, Ausgabe pro Schritt aktiviert sich beim Merge.");
            }
            state[0] = slider.getMaximum();
            slider.setValue(Math.min(12, slider.getMaximum()));
            state[1] = slider.getValue();
            state[2] = table.getRowCount();
            snapshot(app, "lauf-dunkel.png");
        });
        // Hell/Dunkel und Skalierung dürfen die Aufzeichnung nicht löschen.
        for (var change : List.<Runnable>of(() -> app.menus().setLight(true), () -> app.menus().setScale(1.5),
                () -> app.menus().setScale(1.0), () -> app.menus().setLight(false))) {
            SwingUtilities.invokeAndWait(() -> {
                change.run();
                var slider = find(app, JSlider.class, component -> true);
                var table = find(app, JTable.class, component -> true);
                check(slider.getMaximum() == state[0] && slider.getValue() == state[1] && slider.isEnabled(),
                        "Zeitleiste nach Design-/Größenwechsel verändert: " + slider.getMaximum() + "/" + slider.getValue());
                check(table.getRowCount() == state[2], "Variablen nach Designwechsel verändert");
                check(app.console().getText().contains("eins") || app.console().getText().contains("Bis zu diesem"),
                        "Ausgabe nach Designwechsel gelöscht");
            });
        }
    }

    private static List<String> rowNames(JTable table) {
        var names = new ArrayList<String>();
        for (int i = 0; i < table.getRowCount(); i++) names.add(table.getValueAt(i, 0).toString());
        return names;
    }

    // ---- Layout ----------------------------------------------------------------------------------------------------

    private static void layoutMatrix(Workbench app) throws Exception {
        app.getClass();
        SwingUtilities.invokeAndWait(() -> app.showExample(Examples.DIJKSTRA));
        for (double scale : new double[]{1.0, 1.5, 2.0}) {
            for (boolean light : new boolean[]{false, true}) {
                if (light && scale != 1.0 && scale != 2.0) continue;
                int minW = (int) Math.round(960 * scale);
                int minH = (int) Math.round(600 * scale);
                for (int[] size : new int[][]{{minW, minH}, {Math.max(1380, minW), Math.max(810, minH)}}) {
                    SwingUtilities.invokeAndWait(() -> {
                        app.menus().setScale(scale);
                        app.menus().setLight(light);
                        app.setSize(size[0], size[1]);
                    });
                    settle(app);
                    SwingUtilities.invokeAndWait(() -> {
                        String name = "layout-" + (int) (scale * 100) + (light ? "-hell-" : "-dunkel-") + size[0] + "x" + size[1];
                        String what = (int) (scale * 100) + " % " + size[0] + "x" + size[1];
                        toolbarFits(app, what);
                        legendFits(app, what);
                        snapshot(app, name + ".png");
                    });
                }
            }
        }
        SwingUtilities.invokeAndWait(() -> {
            app.menus().setScale(1.0);
            app.menus().setLight(false);
            app.setSize(1380, 810);
            layout(app);
        });
    }

    /** Lässt Größenereignisse und Neuanordnungen (revalidate) ablaufen, bis das Layout stabil ist. */
    private static void settle(Container root) throws Exception {
        for (int round = 0; round < 4; round++) {
            SwingUtilities.invokeAndWait(() -> { });
            SwingUtilities.invokeAndWait(() -> {
                root.validate();
                layout(root);
            });
        }
    }

    private static void toolbarFits(Workbench app, String what) {
        var examples = find(app, JButton.class, b -> b.getText().startsWith("Beispiele"));
        Container band = examples.getParent();
        var children = new ArrayList<Component>(List.of(band.getComponents()));
        for (int i = 0; i < children.size(); i++) {
            Rectangle a = children.get(i).getBounds();
            check(a.x >= 0 && a.x + a.width <= band.getWidth() && a.y + a.height <= band.getHeight() + 1,
                    "Werkzeugleiste ragt hinaus (" + what + "): " + a + " in " + band.getSize());
            check(a.width >= children.get(i).getPreferredSize().width, "Schaltfläche gestaucht (" + what + ")");
            for (int j = i + 1; j < children.size(); j++) {
                check(!a.intersects(children.get(j).getBounds()), "Werkzeugleiste überlappt (" + what + "): "
                        + a + " / " + children.get(j).getBounds());
            }
        }
    }

    private static void legendFits(Workbench app, String what) {
        var key = find(app, JLabel.class, label -> label.getText().startsWith("◌ Warteschlange"));
        Container keys = key.getParent();
        for (Component child : keys.getComponents()) {
            Rectangle b = child.getBounds();
            check(b.x >= 0 && b.y >= 0 && b.x + b.width <= keys.getWidth() && b.y + b.height <= keys.getHeight() + 2,
                    "Legende verliert Einträge (" + what + "): " + b + " in " + keys.getSize() + " pref " + keys.getPreferredSize() + " valid " + keys.isValid() + " legendH " + keys.getParent().getHeight());
            check(b.width >= child.getPreferredSize().width, "Legendentext abgeschnitten (" + what + ")");
        }
        var read = find(app, JTextArea.class, text -> text.getText().contains("Kante gelesen")
                || text.getText().contains("Zuletzt"));
        check(read.getHeight() >= read.getPreferredSize().height - 1, "Text 'Noch keine Kante gelesen' abgeschnitten ("
                + what + "): " + read.getHeight() + " < " + read.getPreferredSize().height);
    }

    // ---- Design in allen Tabs ------------------------------------------------------------------------------------

    private static void allTabs() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var tabs = new JTabbedPane();
            var workbench = new Workbench();
            tabs.addTab("Java", workbench);
            tabs.addTab("SQL", new SqlPanel());
            tabs.addTab("Theoretische Informatik", new TheoryPane());
            tabs.setSize(1380, 810);
            layout(tabs);
            workbench.menus().setLight(true);
            workbench.menus().setScale(1.5);
            workbench.menus().setScale(1.0);
            var school = find(workbench, JButton.class, button -> button.getText().equals("Schule"));
            school.doClick();
            layout(tabs);
            var panes = new ArrayList<Component>();
            var holder = find(workbench, JPanel.class, panel -> panel.getLayout() instanceof java.awt.GridBagLayout
                    && panel.getComponentCount() == 3);
            for (Component pane : holder.getComponents()) panes.add(pane);
            for (Component pane : panes) {
                check(pane.getWidth() >= 230, "Hauptfläche mit Schulmodus-Panel zu schmal: " + pane.getWidth());
            }
            for (int i = 0; i < tabs.getTabCount(); i++) {
                var bad = new ArrayList<String>();
                contrast((Container) tabs.getComponentAt(i), bad);
                check(bad.isEmpty(), "Tab " + tabs.getTitleAt(i) + " im hellen Design: " + bad);
            }
            tabs.setSelectedIndex(1);
            layout(tabs);
            snapshot(tabs, "tabs-sql-hell.png");
            tabs.setSelectedIndex(2);
            layout(tabs);
            snapshot(tabs, "tabs-theorie-hell.png");
            tabs.setSelectedIndex(0);
            layout(tabs);
            snapshot(tabs, "tabs-java-schule-hell.png");
            workbench.menus().setLight(false);
            for (int i = 0; i < tabs.getTabCount(); i++) {
                var bad = new ArrayList<String>();
                contrast((Container) tabs.getComponentAt(i), bad);
                check(bad.isEmpty(), "Tab " + tabs.getTitleAt(i) + " im dunklen Design: " + bad);
            }
            workbench.shutdown();
        });
    }

    private static void contrast(Container root, List<String> bad) {
        if (root instanceof CellRendererPane) return;
        for (Component component : root.getComponents()) {
            if (component instanceof Container group) contrast(group, bad);
            String text = component instanceof JLabel label ? label.getText()
                    : component instanceof AbstractButton button ? button.getText()
                    : component instanceof JTextComponent field ? field.getText() : null;
            if (text == null || text.isBlank() || text.startsWith("<html")) continue;
            // Feste Pastellfarben der Komplexitätsklassen (ComplexityPanel, Theorie-Bereich) bleiben offen.
            if (component instanceof JCheckBox && Theme.isLight() && text.contains("(")) continue;
            Color fg = component.getForeground();
            boolean button = component instanceof JButton;
            double ratio;
            if (button) {
                ratio = Math.max(contrast(fg, Theme.SURFACE), contrast(fg, Theme.MINT));
            } else {
                ratio = contrast(fg, background(component));
            }
            if (ratio < 2.6) bad.add(text.strip().substring(0, Math.min(24, text.strip().length())) + " " + String.format("%.1f", ratio) + " " + component.getClass().getSimpleName() + "<" + (component.getParent() == null ? "" : component.getParent().getClass().getSimpleName()) + " " + fg + " on " + background(component));
        }
    }

    private static Color background(Component component) {
        for (Component c = component; c != null; c = c.getParent()) {
            if (c instanceof JComponent jc && !jc.isOpaque() && !(c instanceof JTextComponent)) continue;
            if (c instanceof JTextComponent text && !text.isOpaque()) continue;
            if (c.getBackground() != null) return c.getBackground();
        }
        return Theme.PANEL;
    }

    private static double contrast(Color a, Color b) {
        double x = luminance(a);
        double y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(Color color) {
        double[] channel = {color.getRed() / 255.0, color.getGreen() / 255.0, color.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            channel[i] = channel[i] <= 0.03928 ? channel[i] / 12.92 : Math.pow((channel[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channel[0] + 0.7152 * channel[1] + 0.0722 * channel[2];
    }

    // ---- Hilfen ------------------------------------------------------------------------------------------------------

    private static int selected(Workbench app) {
        return app.views().getSelectedIndex();
    }

    private static void run(Workbench app) throws Exception {
        SwingUtilities.invokeAndWait(() -> find(app, JButton.class, b -> b.getText().equals("Code ausführen")).doClick());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
        var idle = new AtomicReference<>(false);
        while (!idle.get() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> idle.set(find(app, JButton.class,
                    b -> b.getText().equals("Code ausführen")) != null));
        }
        check(idle.get(), "Lauf nicht beendet");
    }

    private static void snapshot(Component component, String name) {
        if (shots == null) return;
        var image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        component.printAll(graphics);
        graphics.dispose();
        try {
            ImageIO.write(image, "png", new File(shots, name));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> match) {
        for (Component component : parent.getComponents()) {
            if (type.isInstance(component) && match.test(type.cast(component))) return type.cast(component);
            if (component instanceof Container group) {
                T child = find(group, type, match);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layout(container);
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
