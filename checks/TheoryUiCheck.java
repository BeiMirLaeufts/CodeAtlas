package codeatlas.ui;

import codeatlas.theory.Automaton;
import codeatlas.theory.Progress;
import codeatlas.theory.TheoryExamples;
import codeatlas.theory.Modul;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Oberflächentest des Lernbereichs »Theoretische Informatik« ohne Bildschirmserver. */
public class TheoryUiCheck {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path file = Files.createTempFile("theorie", ".properties");
        Files.delete(file);
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    run(file, args.length > 0 ? args[0] : null);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException r && r.getCause() != null) cause = r.getCause();
            throw new AssertionError(cause.toString(), cause);
        } finally {
            Files.deleteIfExists(file);
        }
        System.out.println("OK — Theorie-Oberfläche: " + checks + " Prüfungen (Tabs, Automaten bauen und simulieren, NEA→DEA, Minimierung, Regex, Grammatik/Baum/Mehrdeutigkeit, Kellerautomat (Keller, Konfigurationsbaum, Bauen), Turingmaschine, Komplexität, Aufgabenrückmeldung, Fortschritt).");
        System.exit(0);
    }

    private static void run(Path progressFile, String screenshots) throws Exception {
        Theme.apply();
        var progress = new Progress(progressFile);
        var pane = new TheoryPane(progress);
        pane.setSize(1380, 810);
        layoutAll(pane);
        check(pane.tabs().getTabCount() == 8, "Lernpfad, 6 Module und Glossar als Tabs");

        // ---- Automaten ----
        var automata = pane.automata();
        check(automata.automaton().states().size() == 2 && automata.automaton().isDeterministic(), "Beispiel DEA geladen");
        automata.wordField().setText("1001");
        automata.timeline().go(automata.timeline().last());
        check(automata.statusLabel().getText().contains("akzeptiert ✓"), "Simulation akzeptiert 1001: " + automata.statusLabel().getText());
        automata.wordField().setText("10");
        automata.timeline().go(1);
        check(automata.statusLabel().getText().contains("aktiv: {gerade}"), "Zustand nach 1: " + automata.statusLabel().getText());
        automata.timeline().go(automata.timeline().last());
        check(automata.statusLabel().getText().contains("verworfen ✗"), "10 hat ungerade viele 0");
        pane.tabs().setSelectedIndex(1);
        layoutAll(pane);
        paint(pane, screenshots, "1-automaten.png");

        // Automat per Maus bauen: zwei Zustände, ein Übergang
        button(automata, "Neu").doClick();
        check(automata.automaton().states().isEmpty(), "Neu leert den Editor");
        var canvas = automata.canvas();
        canvas.setSize(520, 320);
        canvas.setTool(AutomatonCanvas.Tool.ZUSTAND);
        mouse(canvas, MouseEvent.MOUSE_PRESSED, 100, 100);
        mouse(canvas, MouseEvent.MOUSE_PRESSED, 300, 100);
        check(automata.automaton().states().size() == 2, "Zwei Zustände per Klick");
        canvas.setTool(AutomatonCanvas.Tool.UEBERGANG);
        AutomatonCanvas.symbolPrompt = (parent, question) -> "a,b";
        mouse(canvas, MouseEvent.MOUSE_PRESSED, 100, 100);
        mouse(canvas, MouseEvent.MOUSE_RELEASED, 300, 100);
        check(automata.automaton().transitions().size() == 2, "Übergang mit zwei Zeichen gezogen");
        canvas.setTool(AutomatonCanvas.Tool.ENDZUSTAND);
        mouse(canvas, MouseEvent.MOUSE_PRESSED, 300, 100);
        check(automata.automaton().accepting().contains("q1"), "Endzustand gesetzt");
        canvas.setTool(AutomatonCanvas.Tool.VERSCHIEBEN);
        mouse(canvas, MouseEvent.MOUSE_PRESSED, 300, 100);
        mouse(canvas, MouseEvent.MOUSE_DRAGGED, 340, 160);
        mouse(canvas, MouseEvent.MOUSE_RELEASED, 340, 160);
        check(automata.automaton().position("q1")[0] == 340, "Zustand gezogen");
        automata.wordField().setText("ab");
        automata.timeline().go(automata.timeline().last());
        check(automata.statusLabel().getText().contains("akzeptiert ✓") || automata.statusLabel().getText().contains("verworfen"), "Gebauter Automat simuliert");
        check(automata.automaton().toText().contains("q0 -a-> q1"), "Modelltext aktualisiert");

        // NEA → DEA
        var examples = findCombo(automata);
        examples.setSelectedIndex(1);
        check(!automata.automaton().isDeterministic(), "NEA-Beispiel");
        button(automata, "NEA → DEA starten").doClick();
        var subsetTimeline = findTimelines(automata).get(1);
        subsetTimeline.go(subsetTimeline.last());
        check(subsetTimeline.last() == 6, "Potenzmengenkonstruktion: 6 Schritte, " + subsetTimeline.last());
        layoutAll(pane);
        paint(pane, screenshots, "1b-potenzmenge.png");
        button(automata, "DEA übernehmen").doClick();
        check(automata.automaton().isDeterministic() && automata.automaton().states().size() == 3, "DEA übernommen");
        button(automata, "Zurück zum Original").doClick();
        check(!automata.automaton().isDeterministic(), "Original wiederhergestellt");
        examples.setSelectedIndex(4);
        button(automata, "Minimieren").doClick();
        check(automata.automaton().states().size() == 2, "Minimierung 4 → 2");

        // Aufgabenrückmeldung inkl. Gegenbeispiel und Fortschritt
        examples.setSelectedIndex(0);
        var tasks = automata.tasks();
        tasks.select("auto-gerade0");
        button(tasks, "Mein Modell prüfen").doClick();
        check(tasks.feedbackText().startsWith("✓"), "Aufgabe gelöst: " + tasks.feedbackText());
        check(progress.isDone("auto-gerade0"), "Fortschritt gespeichert");
        check(new Progress(progressFile).isDone("auto-gerade0"), "Fortschritt liegt auf Platte");
        check(pane.learn().overallLabel().getText().contains("1 von"), "Lernpfad aktualisiert: " + pane.learn().overallLabel().getText());
        examples.setSelectedIndex(3);
        tasks.select("auto-gerade0");
        button(tasks, "Mein Modell prüfen").doClick();
        check(tasks.feedbackText().startsWith("✗") && tasks.feedbackText().contains("Gegenbeispiel"), "Gegenbeispiel: " + tasks.feedbackText());
        automata.selectTab(3);
        layoutAll(pane);
        paint(pane, screenshots, "1c-aufgaben.png");
        automata.selectTab(0);

        // ---- Regex ----
        var regex = pane.regex();
        regex.expressionField().setText("(a|b)*abb");
        regex.rebuild();
        check(regex.nfa() != null && regex.nfa().states().size() > 10, "Thompson-Automat gebaut");
        regex.wordField().setText("babb");
        regex.timeline().go(regex.timeline().last());
        check(regex.statusLabel().getText().contains("gehört zur Sprache ✓"), "Wortproblem ja: " + regex.statusLabel().getText());
        regex.wordField().setText("bab");
        regex.timeline().go(regex.timeline().last());
        check(regex.statusLabel().getText().contains("gehört nicht zur Sprache"), "Wortproblem nein");
        check(regex.verdicts().getText().contains("abb   ✓"), "Wortliste ausgewertet");
        regex.expressionField().setText("(ab");
        regex.rebuild();
        check(regex.errorLabel().getText().contains("Fehler"), "Syntaxfehler gemeldet: " + regex.errorLabel().getText());
        regex.expressionField().setText("a(a|b)*");
        regex.tasks().select("regex-a-bis-b");
        button(regex.tasks(), "Mein Modell prüfen").doClick();
        check(regex.tasks().feedbackText().contains("Gegenbeispiel"), "Regex-Gegenbeispiel: " + regex.tasks().feedbackText());
        regex.expressionField().setText("(a|b)*abb");
        regex.rebuild();
        pane.tabs().setSelectedIndex(2);
        layoutAll(pane);
        paint(pane, screenshots, "2-regex.png");

        // ---- Grammatik ----
        var grammar = pane.grammar();
        grammar.rulesArea().setText("S -> aSb | ε");
        grammar.wordField().setText("aabb");
        grammar.derive();
        grammar.timeline().go(grammar.timeline().last());
        check(grammar.statusLabel().getText().contains("fertig: aabb"), "Linksableitung: " + grammar.statusLabel().getText());
        check(grammar.derivationText().getText().contains("aaSbb"), "Satzformen angezeigt");
        grammar.timeline().go(2);
        pane.tabs().setSelectedIndex(3);
        layoutAll(pane);
        paint(pane, screenshots, "3-grammatik-schritt.png");
        check(grammar.treeCanvas().visibleNodes >= 3 && grammar.treeCanvas().visibleNodes < 9, "Baum wächst schrittweise: " + grammar.treeCanvas().visibleNodes);
        grammar.rulesArea().setText("E -> E+E | E*E | a");
        grammar.wordField().setText("a+a*a");
        grammar.derive();
        check(grammar.treeCount() == 2, "Mehrdeutigkeit: zwei Bäume");
        grammar.wordField().setText("a+*");
        grammar.derive();
        check(grammar.statusLabel().getText().contains("nicht ableitbar"), "Nicht ableitbar: " + grammar.statusLabel().getText());
        check(grammar.cykText().getText().contains("nicht zur Sprache"), "CYK erklärt Ablehnung");
        grammar.rulesArea().setText("S -> SS | (S) | ε");
        grammar.ambiguity();
        check(grammar.treeCount() == 2 && grammar.statusLabel().getText().contains("Mehrdeutig"), "Mehrdeutigkeit gefunden: " + grammar.statusLabel().getText());
        grammar.wordField().setText("aabb");
        grammar.rulesArea().setText("S -> aSb | ε");
        grammar.tasks().select("gram-anbn");
        button(grammar.tasks(), "Mein Modell prüfen").doClick();
        check(grammar.tasks().feedbackText().startsWith("✓"), "Grammatikaufgabe gelöst");
        grammar.derive();
        pane.tabs().setSelectedIndex(3);
        layoutAll(pane);
        paint(pane, screenshots, "3-grammatik.png");

        // ---- Kellerautomaten ----
        var pda = pane.pushdown();
        check(pda.automaton().isDeterministic() && pda.automaton().states().size() == 4, "aⁿbⁿ-Beispiel geladen");
        pda.wordField().setText("aabb");
        check(pda.run().accepted() && pda.timeline().last() == 5, "Lauf aabb: " + pda.timeline().last());
        pda.timeline().go(2);
        check(pda.stackView().stack().equals("AA#") && pda.statusLabel().getText().contains("(q0, bb, AA#)"),
                "Keller nach aa: " + pda.statusLabel().getText());
        check(pda.sequenceArea().getText().contains("▶ ⊢ (q0, bb, AA#)"), "Konfigurationsfolge markiert");
        pane.tabs().setSelectedIndex(4);
        layoutAll(pane);
        paint(pane, screenshots, "4-keller-schritt.png");
        pda.timeline().go(pda.timeline().last());
        check(pda.statusLabel().getText().contains("akzeptiert ✓"), pda.statusLabel().getText());
        pda.wordField().setText("aab");
        pda.timeline().go(pda.timeline().last());
        check(pda.statusLabel().getText().contains("verworfen ✗"), "aab verworfen: " + pda.statusLabel().getText());
        // Nichtdeterministisches Beispiel: Konfigurationsbaum
        pda.examples().setSelectedIndex(3);
        check(!pda.automaton().isDeterministic(), "wwᴿ ist NKA");
        pda.wordField().setText("abba");
        check(pda.run().accepted() && pda.treeArea().getText().contains("✓ akzeptiert") && pda.treeArea().getText().contains("✗"),
                "Konfigurationsbaum: " + pda.treeArea().getText());
        pda.selectTab(1);
        pda.timeline().go(3);
        layoutAll(pane);
        paint(pane, screenshots, "4-keller-baum.png");
        // Bauen per Maus: Zustände, Übergang mit Beschriftung »a, X / YX«
        button(pda, "Neu").doClick();
        var pcanvas = pda.canvas();
        pcanvas.setTool(AutomatonCanvas.Tool.ZUSTAND);
        mouse(pcanvas, MouseEvent.MOUSE_PRESSED, 80, 80);
        mouse(pcanvas, MouseEvent.MOUSE_PRESSED, 300, 80);
        check(pda.automaton().states().size() == 2, "Zwei Zustände gebaut");
        pcanvas.setTool(AutomatonCanvas.Tool.UEBERGANG);
        AutomatonCanvas.symbolPrompt = (parent, question) -> question.contains("a, # / A#") ? "a, # / A#; ε, # / #" : null;
        mouse(pcanvas, MouseEvent.MOUSE_PRESSED, 80, 80);
        mouse(pcanvas, MouseEvent.MOUSE_DRAGGED, 200, 80);
        mouse(pcanvas, MouseEvent.MOUSE_RELEASED, 300, 80);
        check(pda.automaton().transitions().size() == 2 && pda.automaton().transitions().getFirst().push().equals("A#"),
                "Übergänge per Maus: " + pda.automaton().transitions());
        var errors = new java.util.ArrayList<String>();
        AutomatonCanvas.errorSink = (parent, message) -> errors.add(message);
        AutomatonCanvas.symbolPrompt = (parent, question) -> "a # A#";
        mouse(pcanvas, MouseEvent.MOUSE_PRESSED, 80, 80);
        mouse(pcanvas, MouseEvent.MOUSE_RELEASED, 300, 80);
        check(errors.size() == 1 && errors.getFirst().contains("a, X / YX"), "Fehlerhafte Beschriftung gemeldet: " + errors);
        pcanvas.setTool(AutomatonCanvas.Tool.ENDZUSTAND);
        mouse(pcanvas, MouseEvent.MOUSE_PRESSED, 300, 80);
        pcanvas.setTool(AutomatonCanvas.Tool.VERSCHIEBEN);
        pda.wordField().setText("a");
        check(pda.run().accepted(), "Selbstgebauter Kellerautomat akzeptiert a");
        // Aufgabe mit Rückmeldung
        pda.tasks().select("kel-anb2n");
        button(pda.tasks(), "Mein Modell prüfen").doClick();
        check(pda.tasks().feedbackText().contains("Gegenbeispiel"), "Kelleraufgabe: " + pda.tasks().feedbackText());
        pda.examples().setSelectedIndex(0);
        pda.selectTab(3);
        layoutAll(pane);
        paint(pane, screenshots, "4-keller-aufgaben.png");
        pda.selectTab(0);
        pda.timeline().go(3);

        // ---- Turingmaschine ----
        var turing = pane.turing();
        turing.inputField().setText("1011");
        turing.start();
        turing.timeline().go(turing.timeline().last());
        check(turing.statusLabel().getText().contains("»1100«"), "Binärzähler: " + turing.statusLabel().getText());
        check(turing.table().getRowCount() == 6, "Übergangstabelle gefüllt");
        turing.timeline().go(3);
        pane.tabs().setSelectedIndex(5);
        layoutAll(pane);
        check(turing.table().getSelectedRow() >= 0, "Angewendete Regel markiert");
        paint(pane, screenshots, "4-turing-schritt.png");
        turing.programArea().setText("Start: q\nEnde: e\nq a -> q b R");
        turing.inputField().setText("aab");
        turing.start();
        turing.timeline().go(turing.timeline().last());
        check(turing.statusLabel().getText().contains("Kein Übergang"), "Stehenbleiben erklärt: " + turing.statusLabel().getText());
        turing.programArea().setText("Start: q\nq a => x");
        turing.start();
        check(turing.statusLabel().getText().contains("nicht lesen"), "Syntaxfehler bei Maschine");
        turing.programArea().setText("Start: q\nEnde: e\nq a -> q b R\nq _ -> e _ N");
        turing.tasks().select("tm-a-zu-b");
        button(turing.tasks(), "Mein Modell prüfen").doClick();
        check(turing.tasks().feedbackText().contains("Gegenbeispiel"), "TM-Gegenbeispiel: " + turing.tasks().feedbackText());
        pane.tabs().setSelectedIndex(5);
        layoutAll(pane);
        paint(pane, screenshots, "4-turing.png");

        // ---- Komplexität ----
        var complexity = pane.complexity();
        complexity.nField().setText("100");
        complexity.measure(100);
        check(complexity.measurement().getText().contains("4950"), "Bubblesort n=100 zählt 4950: " + complexity.measurement().getText().split("\n")[2]);
        check(complexity.measurement().getText().contains("quadratisch"), "Verdopplungsfaktor erklärt");
        complexity.collatzField().setText("27");
        complexity.collatz();
        check(complexity.collatzResult().getText().contains("111"), "Collatz 27");
        complexity.haltTimeline().go(2);
        check(complexity.haltText().getText().startsWith("3."), "Halteproblem Schritt 3");
        complexity.tasks().select("komp-linear");
        findField(complexity.tasks()).setText("1000");
        button(complexity.tasks(), "Antwort prüfen").doClick();
        check(complexity.tasks().feedbackText().startsWith("✓"), "Zahlenaufgabe: " + complexity.tasks().feedbackText());
        pane.tabs().setSelectedIndex(6);
        layoutAll(pane);
        paint(pane, screenshots, "5-komplexitaet.png");
        check(complexity.chart().drawnCurves == 4, "Diagramm zeichnet gewählte Kurven");

        // ---- Lernpfad, Glossar ----
        pane.tabs().setSelectedIndex(0);
        layoutAll(pane);
        check(pane.learn().overallLabel().getText().contains("3 von"), "Gesamtfortschritt: " + pane.learn().overallLabel().getText());
        paint(pane, screenshots, "0-lernpfad.png");
        pane.tabs().setSelectedIndex(7);
        layoutAll(pane);
        paint(pane, screenshots, "6-glossar.png");
        check(TheoryExamples.forModule(Modul.TURING).size() == 3, "Beispiele vorhanden");
        check(Automaton.fromText(TheoryExamples.all().get(0).text()).states().size() == 2, "Beispielmodell lesbar");
    }

    private static void paint(Component pane, String dir, String name) throws Exception {
        var image = new BufferedImage(pane.getWidth(), pane.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        pane.paint(g);
        g.dispose();
        checks++;
        if (dir != null) ImageIO.write(image, "png", new File(dir, name));
    }

    private static void mouse(Component c, int id, int x, int y) {
        c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), 0, x, y, 1, false));
    }

    private static void layoutAll(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container c) layoutAll(c);
        }
    }

    private static JButton button(Container parent, String title) {
        JButton found = TheoryPane.findButton(parent, title);
        if (found == null) throw new AssertionError("Schaltfläche fehlt: " + title);
        return found;
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<Object> findCombo(Container parent) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JComboBox<?> box && box.getItemAt(0) instanceof TheoryExamples.Example) return (JComboBox<Object>) box;
            if (c instanceof Container inner) {
                var found = findCombo(inner);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static java.util.List<TheoryUi.TimelineBar> findTimelines(Container parent) {
        var list = new java.util.ArrayList<TheoryUi.TimelineBar>();
        collect(parent, list);
        return list;
    }

    private static void collect(Container parent, java.util.List<TheoryUi.TimelineBar> list) {
        for (Component c : parent.getComponents()) {
            if (c instanceof TheoryUi.TimelineBar t) list.add(t);
            if (c instanceof Container inner) collect(inner, list);
        }
    }

    private static JTextField findField(Container parent) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JTextField f) return f;
            if (c instanceof Container inner) {
                var found = findField(inner);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void check(boolean passed, String details) {
        checks++;
        if (!passed) throw new AssertionError(details);
    }
}
