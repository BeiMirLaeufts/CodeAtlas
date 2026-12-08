package codeatlas.ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Oberfläche: Mehrdatei-Projekt ausführen, Haltepunkte, Tasten, Fehlerzeilen, Eingabe, Design und Skalierung. */
public class ProjectUiCheck {
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("codeatlas-ui");
        try {
            Files.writeString(dir.resolve("Main.java"), """
                    import java.util.Scanner;
                    public class Main {
                        public static void main(String[] args) {
                            Scanner scanner = new Scanner(System.in);
                            int start = scanner.nextInt();
                            Konto konto = new Konto(start);
                            konto.einzahlen(50);
                            System.out.println(konto.stand());
                        }
                    }
                    """);
            Files.writeString(dir.resolve("Konto.java"), """
                    public class Konto {
                        private int stand;
                        Konto(int start) {
                            stand = start;
                        }
                        void einzahlen(int betrag) {
                            stand = stand + betrag;
                        }
                        int stand() {
                            return stand;
                        }
                    }
                    """);
            var holder = new AtomicReference<Workbench>();
            SwingUtilities.invokeAndWait(() -> {
                Theme.apply();
                Workbench app = new Workbench();
                app.setSize(1380, 810);
                layout(app);
                holder.set(app);
                new EditorMenus(app, () -> app, app.project(), () -> true, message -> {}).openPath(dir);
                layout(app);
                check(app.project().files().size() == 2 && app.project().mainFile().equals("Main.java"), "Ordner nicht geladen");
                check(find(app, JLabel.class, label -> label.getText().contains("2 Dateien")) != null, "Titelzeile zeigt das Projekt nicht");
                check(find(app, JTree.class, tree -> true) != null, "Dateibaum fehlt");
                app.project().editor("Konto.java").toggleBreakpoint(7);
                var input = find(app, JTextArea.class, area -> area.isEditable());
                check(input != null, "Eingabefeld fehlt");
                input.setText("100");
                button(app, "Code ausführen").doClick();
            });
            Workbench app = holder.get();
            waitForRun(app);
            SwingUtilities.invokeAndWait(() -> {
                var slider = find(app, JSlider.class, s -> true);
                check(slider.getMaximum() > 5, "Keine Schritte: " + slider.getMaximum());
                // Die Ausgabe zeigt nur, was bis zum aktuellen Schritt erzeugt wurde: ans Ende springen.
                slider.setValue(slider.getMaximum());
                var console = find(app, JTextArea.class, area -> !area.isEditable() && area.getText().contains("150"));
                check(console != null, "Ausgabe 150 fehlt (Eingabe nicht übernommen?)");
                slider.setValue(0);
                press(app, "bpNext");
                check(app.project().currentPath().equals("Konto.java"), "F8 wechselt nicht zur Datei Konto.java");
                var tabs = find(app, JTable.class, t -> true);
                check(value(tabs, "betrag").equals("50"), "Variable betrag am Haltepunkt: " + value(tabs, "betrag"));
                int atBreakpoint = slider.getValue();
                press(app, "stepPrev");
                check(slider.getValue() == atBreakpoint - 1, "Alt+Links geht einen Schritt zurück");
                press(app, "stepFirst");
                check(slider.getValue() == 0 && app.project().currentPath().equals("Main.java"), "Alt+Pos1");
                for (int i = 0; i < 20 && !(app.project().currentPath().equals("Main.java") && line(app) == 7); i++) {
                    press(app, "into");
                }
                check(line(app) == 7, "F11 erreicht Zeile 7 in Main nicht");
                press(app, "into");
                check(app.project().currentPath().equals("Konto.java"), "F11 geht in die Methode einer anderen Datei");
                press(app, "stepFirst");
                for (int i = 0; i < 20 && line(app) != 7; i++) press(app, "over");
                int before = slider.getValue();
                press(app, "over");
                check(app.project().currentPath().equals("Main.java") && slider.getValue() > before,
                        "F10 bleibt in Main (überspringt die Methode)");
                check(app.project().currentPath().equals("Main.java") && line(app) == 8, "F10 landet in Zeile 8: " + line(app));
                press(app, "stepLast");
                check(slider.getValue() == slider.getMaximum(), "Alt+Ende");
            });

            // Tipp- und Kopierverhalten im Editor
            SwingUtilities.invokeAndWait(() -> {
                var pane = app.project().currentEditor().textPane();
                pane.setText("");
                typed(pane, '(');
                check(pane.getText().equals("()") && pane.getCaretPosition() == 1, "Klammer schließt automatisch: " + pane.getText());
                typed(pane, ')');
                check(pane.getText().equals("()") && pane.getCaretPosition() == 2, "Schließende Klammer wird überschrieben");
            });

            // Compilerfehler in zweiter Datei, Fehlerzeile, Problemliste
            SwingUtilities.invokeAndWait(() -> {
                var konto = app.project().editor("Konto.java");
                konto.source(konto.source().replace("stand = start;", "stand = start"));
                app.project().show("Main.java");
                app.project().editor("Main.java").source(app.project().editor("Main.java").source());
                button(app, "Code ausführen").doClick();
            });
            waitForRun(app);
            SwingUtilities.invokeAndWait(() -> {
                check(app.project().currentPath().equals("Konto.java"), "Fehlerdatei nicht geöffnet: " + app.project().currentPath());
                check(app.project().editor("Konto.java").errorLines().contains(4), "Fehlerzeile 4 nicht markiert: "
                        + app.project().editor("Konto.java").errorLines());
                var tabs = find(app, JTabbedPane.class, t -> t.indexOfTab("Probleme") >= 0);
                check(tabs.getSelectedIndex() == tabs.indexOfTab("Probleme"), "Problem-Tab nicht aktiv");
                check(find(app, JTextArea.class, a -> a.getText().contains("Semikolon")) != null, "Erklärung fehlt");
            });

            // Hell/Dunkel und Skalierung
            SwingUtilities.invokeAndWait(() -> {
                var panel = Theme.PANEL;
                var editorBackground = app.project().currentEditor().textPane().getBackground();
                check(editorBackground.equals(panel), "Dunkle Ausgangsfarbe");
                render(app, args, "dunkel");
                Theme.useLight(true, app);
                app.project().refreshTheme();
                check(!Theme.PANEL.equals(panel) && app.project().currentEditor().textPane().getBackground().equals(Theme.PANEL),
                        "Editor übernimmt das helle Design nicht");
                check(app.getBackground().equals(Theme.BG), "Fenster übernimmt das helle Design nicht");
                layout(app);
                render(app, args, "hell");
                Theme.scaleUi(1.5, app);
                check(Math.abs(Theme.scale() - 1.5) < 0.001, "Skalierung gesetzt");
                app.setSize(1900, 1100);
                layout(app);
                render(app, args, "hell-150");
                Theme.scaleUi(1.0, app);
                Theme.useLight(false, app);
                app.project().refreshTheme();
                check(app.project().currentEditor().textPane().getBackground().equals(Theme.PANEL)
                        && Theme.PANEL.equals(panel), "Zurück ins dunkle Design");
                app.shutdown();
            });
        } finally {
            try (var paths = Files.walk(dir)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("OK — Projektordner öffnen, Mehrdatei-Lauf mit Eingabe, F8/F10/F11/Alt-Pfeile, Schritt in andere Datei, "
                + "Klammer-Automatik, Compilerfehler mit Fehlerzeile und Erklärung, Hell/Dunkel und Skalierung.");
    }

    private static void render(Workbench app, String[] args, String name) {
        if (args.length == 0) return;
        layout(app);
        var image = new BufferedImage(app.getWidth(), app.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        app.printAll(graphics);
        graphics.dispose();
        try {
            ImageIO.write(image, "png", new File(args[0], "projekt-" + name + ".png"));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    private static int line(Workbench app) {
        var label = find(app, JLabel.class, l -> l.getText().startsWith("Zustand vor Zeile"));
        return label == null ? -1 : Integer.parseInt(label.getText().substring("Zustand vor Zeile ".length()).strip());
    }

    private static void typed(JTextPane pane, char c) {
        var event = new KeyEvent(pane, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, c);
        for (var listener : pane.getKeyListeners()) listener.keyTyped(event);
        if (!event.isConsumed()) pane.replaceSelection(String.valueOf(c));
    }

    private static void press(Workbench app, String name) {
        var action = app.getActionMap().get(name);
        check(action != null, "Tastenaktion fehlt: " + name);
        action.actionPerformed(new ActionEvent(app, ActionEvent.ACTION_PERFORMED, name));
    }

    private static void waitForRun(Workbench app) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        var finished = new AtomicReference<>(false);
        Thread.sleep(300);
        while (!finished.get() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> finished.set(find(app, JButton.class,
                    button -> button.getText().equals("Code ausführen")) != null));
        }
        check(finished.get(), "Java-Lauf nicht beendet");
    }

    private static String value(JTable table, String name) {
        for (int i = 0; i < table.getRowCount(); i++) {
            if (table.getValueAt(i, 0).equals(name)) return table.getValueAt(i, 1).toString();
        }
        return "";
    }

    private static JButton button(Container parent, String title) {
        JButton found = find(parent, JButton.class, button -> button.getText().equals(title));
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
