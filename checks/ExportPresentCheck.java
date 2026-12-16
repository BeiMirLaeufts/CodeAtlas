package codeatlas.ui;

import codeatlas.lesson.Examples;
import codeatlas.model.GraphSpec;
import codeatlas.model.Trace;
import codeatlas.trace.TraceRunner;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Abnahme für Export (PNG/PDF, immer hell), Präsentationsmodus (Tasten, Ein-/Ausblenden, Esc) und
 * Vorhersage-Modus (Fragen aus echten Aufzeichnungen, Bewertung, Abstand). Mit Ordner-Argument: Screenshots.
 */
public class ExportPresentCheck {
    public static void main(String[] args) throws Exception {
        Path out = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("codeatlas-export");
        Files.createDirectories(out);
        predictions();
        var entry = new AtomicReference<Workbench>();
        SwingUtilities.invokeAndWait(() -> {
            Theme.apply();
            Workbench app = new Workbench();
            app.setSize(1380, 810);
            layout(app);
            button(app, "Code ausführen").doClick();
            entry.set(app);
        });
        Workbench app = entry.get();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        var finished = new AtomicReference<>(false);
        while (!finished.get() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> finished.set(!app.result().steps().isEmpty()
                    && find(app, JButton.class, b -> b.getText().equals("Code ausführen")) != null));
        }
        check(finished.get(), "Lauf nicht beendet");
        SwingUtilities.invokeAndWait(() -> {
            try {
                export(app, out);
                presentation(app, out);
                predictionUi(app);
                others(out);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
            app.shutdown();
        });
        System.out.println("OK — Export PNG (2x, hell) und PDF (Header/xref/Seiten), Präsentationsmodus "
                + "(Bild↑/↓, Pfeile, Leertaste, Esc), Vorhersagen aus echten Aufzeichnungen bewertet.");
        System.exit(0);
    }

    private static void export(Workbench app, Path out) throws Exception {
        if (Theme.isLight()) Theme.useLight(false, app);
        app.showStepForExport(12);
        layout(app);
        ExportMenu.selectView(app, "Graph");
        BufferedImage graph = ExportImages.render(app.visualPane());
        check(!Theme.isLight(), "Design nach dem Export nicht zurückgestellt");
        check(graph.getWidth() == app.visualPane().getWidth() * 2 && graph.getHeight() == app.visualPane().getHeight() * 2,
                "PNG nicht in doppelter Auflösung");
        check(bright(graph.getRGB(graph.getWidth() / 2, graph.getHeight() - 6)), "Export nicht im hellen Design");
        Path png = out.resolve("export_graph.png");
        ExportImages.writePng(graph, png);
        BufferedImage back = ImageIO.read(png.toFile());
        check(back != null && back.getWidth() == graph.getWidth(), "PNG ungültig");
        for (String[] view : new String[][]{{"Strukturen", "export_strukturen.png"}, {"Aufrufe", "export_aufrufe.png"}}) {
            ExportMenu.selectView(app, view[0]);
            ExportImages.writePng(ExportImages.render(app.visualPane()), out.resolve(view[1]));
        }
        ExportImages.writePng(ExportImages.render(app.codePane()), out.resolve("export_quellcode.png"));
        ExportImages.writePng(ExportImages.render(app.statePane()), out.resolve("export_variablen.png"));
        ExportMenu.selectView(app, "Graph");

        int before = app.stepIndex();
        List<BufferedImage> pages = ExportMenu.pages(app, 0, 9, 3);
        check(pages.size() == 4, "Bildserie: erwartet 4 Seiten, " + pages.size());
        check(app.stepIndex() == before, "Bildserie stellt den Schritt nicht zurück");
        check(!Theme.isLight(), "Bildserie stellt das Design nicht zurück");
        ExportImages.writePng(pages.get(1), out.resolve("export_ablauf_seite2.png"));
        check(!ExportMenu.excerpt(app, app.result().steps().get(3)).isEmpty(), "Code-Ausschnitt fehlt");
        Path pdf = out.resolve("export_ablauf.pdf");
        ExportImages.writePdf(pages, pdf);
        validatePdf(Files.readAllBytes(pdf), 4);
    }

    static void validatePdf(byte[] bytes, int expectedPages) throws Exception {
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        check(text.startsWith("%PDF-1.4"), "PDF-Header fehlt");
        check(text.endsWith("%%EOF\n"), "PDF-Ende fehlt");
        Matcher start = Pattern.compile("startxref\n(\\d+)\n%%EOF\n$").matcher(text);
        check(start.find(), "startxref fehlt");
        int xref = Integer.parseInt(start.group(1));
        check(text.startsWith("xref\n", xref), "startxref zeigt nicht auf xref");
        Matcher head = Pattern.compile("xref\n0 (\\d+)\n").matcher(text.substring(xref));
        check(head.lookingAt(), "xref-Kopf fehlt");
        int size = Integer.parseInt(head.group(1));
        check(size == 3 + 3 * expectedPages, "Objektanzahl falsch: " + size);
        Matcher entries = Pattern.compile("(\\d{10}) 00000 n \n").matcher(text.substring(xref));
        int object = 1;
        while (entries.find()) {
            int offset = Integer.parseInt(entries.group(1));
            check(text.startsWith(object + " 0 obj", offset), "xref-Eintrag " + object + " falsch");
            object++;
        }
        check(object == size, "xref unvollständig");
        check(text.contains("/Count " + expectedPages), "Seitenzahl falsch");
        Matcher image = Pattern.compile("/Width (\\d+) /Height (\\d+).*?/Length (\\d+) >>\nstream\n", Pattern.DOTALL).matcher(text);
        check(image.find(), "Bild fehlt");
        int length = Integer.parseInt(image.group(3));
        BufferedImage jpeg = ImageIO.read(new ByteArrayInputStream(bytes, image.end(), length));
        check(jpeg != null && jpeg.getWidth() == Integer.parseInt(image.group(1))
                && jpeg.getHeight() == Integer.parseInt(image.group(2)), "eingebettetes JPEG passt nicht");
    }

    private static void presentation(Workbench app, Path out) throws Exception {
        Presentation mode = app.presentation();
        app.showStepForExport(0);
        double scale = Theme.scale();
        int font = app.project().fontSize();
        mode.toggle();
        check(mode.active() && !app.statePane().isVisible(), "Zustandsspalte nicht ausgeblendet");
        check(find(app, JButton.class, b -> b.getText().equals("Beispiele ▾")).isShowing() == false
                || !find(app, JButton.class, b -> b.getText().equals("Beispiele ▾")).getParent().isVisible(),
                "Werkzeugleiste nicht ausgeblendet");
        check(app.project().fontSize() >= Presentation.FONT && Theme.scale() >= Presentation.SCALE, "Schrift nicht groß");
        check(press(app, KeyEvent.VK_PAGE_DOWN) && app.stepIndex() == 1, "Bild↓ schaltet nicht weiter");
        check(press(app, KeyEvent.VK_SPACE) && app.stepIndex() == 2, "Leertaste schaltet nicht weiter");
        check(press(app, KeyEvent.VK_RIGHT) && app.stepIndex() == 3, "→ schaltet nicht weiter");
        check(press(app, KeyEvent.VK_PAGE_UP) && app.stepIndex() == 2, "Bild↑ schaltet nicht zurück");
        check(press(app, KeyEvent.VK_LEFT) && app.stepIndex() == 1, "← schaltet nicht zurück");
        check(press(app, KeyEvent.VK_END) && app.stepIndex() == app.result().steps().size() - 1, "Ende");
        check(press(app, KeyEvent.VK_HOME) && app.stepIndex() == 0, "Pos1");
        check(!press(app, KeyEvent.VK_A), "Fremde Taste verbraucht");
        app.showStepForExport(14);
        layout(app);
        shot(app, out.resolve("praesentation.png"));
        check(press(app, KeyEvent.VK_ESCAPE) && !mode.active(), "Esc beendet nicht");
        check(app.statePane().isVisible() && Math.abs(Theme.scale() - scale) < 0.01 && app.project().fontSize() == font,
                "Ansicht nach Esc nicht wiederhergestellt");
        check(!press(app, KeyEvent.VK_PAGE_DOWN), "Tasten wirken außerhalb des Modus");
        layout(app);
    }

    private static boolean press(Workbench app, int key) {
        var event = new KeyEvent(app, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, key, KeyEvent.CHAR_UNDEFINED);
        return app.presentation().handle(event);
    }

    private static void predictionUi(Workbench app) {
        Predictor predictor = app.predictor();
        predictor.enabled(true);
        var steps = app.result().steps();
        Predictor.Question question = null;
        for (int i = 0; i < steps.size() && question == null; i++) question = Predictor.question(steps, i);
        check(question != null, "Keine Frage in der BFS-Aufzeichnung");
        String right = app.answerPrediction(question, question.answer());
        String wrong = app.answerPrediction(question, "gibt es nicht");
        check(right.startsWith("Richtig") && wrong.startsWith("Nicht ganz") && wrong.contains("1 von 2"),
                "Rückmeldung/Trefferquote falsch: " + wrong);
        predictor.enabled(false);
    }

    private static void predictions() {
        GraphSpec graph = GraphSpec.sample();
        Trace.Result bfs = new TraceRunner().run(Examples.BFS.source(), "Main.java", graph);
        int nodes = 0;
        int values = 0;
        for (int i = 0; i < bfs.steps().size(); i++) {
            var question = Predictor.question(bfs.steps(), i);
            if (question == null) continue;
            var after = bfs.steps().get(i + 1);
            if (question.kind() == Predictor.Kind.NODE) {
                nodes++;
                check(question.answer().equals(after.graph().to()), "Knotenfrage passt nicht zur Aufzeichnung");
            } else {
                values++;
                check(question.subject().contains("[")
                        || after.variable(question.subject()).value().equals(question.answer()), "Wertfrage falsch");
            }
        }
        check(nodes > 0, "BFS: Knotenfragen fehlen");

        Trace.Result array = new TraceRunner().run(Examples.ARRAY.source(), "Main.java", graph);
        var predictor = new Predictor();
        predictor.enabled(true);
        predictor.gap(3);
        int last = -100;
        int asked = 0;
        for (int i = 0; i < array.steps().size(); i++) {
            var question = predictor.next(array.steps(), i);
            if (question == null) continue;
            check(i - last >= 3, "Abstand zwischen Fragen zu klein");
            last = i;
            asked++;
            check(predictor.grade(question, " " + question.answer() + " "), "Richtige Antwort abgelehnt");
            if (question.kind() == Predictor.Kind.VALUE) {
                var after = array.steps().get(i + 1);
                check(question.subject().contains("[") || after.variable(question.subject()).value().equals(question.answer()),
                        "Wertfrage falsch");
            }
        }
        check(asked > 0 && predictor.correct() == asked, "Array-Beispiel ohne Fragen");
        var off = new Predictor();
        check(off.next(array.steps(), 0) == null, "Ausgeschaltet darf nicht gefragt werden");
        check(Predictor.matches("\"A\"", "a") && Predictor.matches("6", "6.0") && Predictor.matches("2.5", "2,5")
                && !Predictor.matches("6", "7"), "Antwortvergleich");

        int withQuestions = 0;
        int total = 0;
        for (Examples example : Examples.values()) {
            Trace.Result run = new TraceRunner().run(example.source(), "Main.java",
                    example.graph() == null ? graph : example.graph());
            if (run.steps().size() < 3) continue;
            total++;
            boolean any = false;
            for (int i = 0; i < run.steps().size() && !any; i++) any = Predictor.question(run.steps(), i) != null;
            if (any) withQuestions++;
            else System.out.println("Keine Frage: " + example);
        }
        check(total > 5 && withQuestions == total, "Vorhersagen nicht für alle Beispiele: " + withQuestions + "/" + total);
        System.out.println("Vorhersage: Fragen in " + withQuestions + " von " + total + " Beispielen");
    }

    private static void others(Path out) throws Exception {
        var sql = new SqlPanel();
        sql.setSize(1380, 760);
        layout(sql);
        check(find(sql, JButton.class, b -> b.getText().equals("Als Bild speichern")) != null, "SQL: Knopf fehlt");
        var automaton = new AutomatonPanel(new codeatlas.theory.Progress(Files.createTempFile("ca-progress", ".txt")), () -> { });
        automaton.setSize(1380, 760);
        layout(automaton);
        check(find(automaton, JButton.class, b -> b.getText().equals("Als Bild speichern")) != null, "Automat: Knopf fehlt");
        ExportImages.writePng(ExportImages.render(automaton.canvas()), out.resolve("export_automat.png"));
        ExportImages.writePng(ExportImages.render(sql), out.resolve("export_sql.png"));
    }

    private static boolean bright(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return (r + g + b) / 3 > 200;
    }

    private static void shot(Component component, Path file) throws Exception {
        ExportImages.writePng(ExportImages.paint(component), file);
    }

    private static JButton button(Container parent, String title) {
        JButton found = find(parent, JButton.class, b -> b.getText().equals(title));
        if (found == null) throw new AssertionError("Schaltfläche fehlt: " + title);
        return found;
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
