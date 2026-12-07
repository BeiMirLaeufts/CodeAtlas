package codeatlas.ui;

import codeatlas.school.SchoolPanel;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

/** Prüft den Einhängepunkt des Schulmodus in der Hauptoberfläche (Schaltfläche "Schule", Seitenpanel, Profil). */
public class SchoolWorkbenchCheck {
    public static void main(String[] args) throws Exception {
        Path home = Files.createTempDirectory("codeatlas-schoolui-");
        System.setProperty("codeatlas.home", home.toString());
        // Aufräumen auch bei Fehlschlag: sonst bleiben /tmp/codeatlas-schoolui-* liegen.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (var paths = Files.walk(home)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            } catch (IOException | RuntimeException ignored) {
                home.toFile().deleteOnExit();
            }
        }));
        SwingUtilities.invokeAndWait(() -> {
            try {
                Theme.apply();
                Workbench app = new Workbench();
                app.setSize(1380, 810);
                layout(app);
                check(find(app, SchoolPanel.class, panel -> true) == null, "Schulpanel darf anfangs nicht sichtbar sein");
                button(app, "Schule").doClick();
                layout(app);
                SchoolPanel panel = find(app, SchoolPanel.class, p -> true);
                check(panel != null, "Schaltfläche \"Schule\" öffnet kein Seitenpanel");
                // Ohne gespeichertes Profil erscheint zuerst die Rollenwahl
                check(find(panel, JComboBox.class, box -> true) != null && button(panel, "Weiter") != null,
                        "Profilauswahl fehlt");
                check(!Files.exists(home.resolve("profile.properties")), "Profil darf noch nicht gespeichert sein");
                find(panel, JTextField.class, field -> true).setText("Frau Mustermann");
                JComboBox<?> roles = find(panel, JComboBox.class, box -> true);
                roles.setSelectedIndex(0); // Lehrkraft
                button(panel, "Weiter").doClick();
                layout(app);
                check(Files.exists(home.resolve("profile.properties")), "Profil wird nicht gespeichert");
                check(find(panel, JTabbedPane.class, tabs -> tabs.getTabCount() == 2) != null, "Lehreransicht fehlt");
                button(panel, "Neue Aufgabe …");
                button(panel, "Abgaben importieren …");
                snapshot(app, "");
                // Rolle wechseln, danach Schüleransicht
                button(panel, "Rolle wechseln").doClick();
                roles = find(panel, JComboBox.class, box -> true);
                roles.setSelectedIndex(1);
                find(panel, JTextField.class, field -> true).setText("Anna");
                button(panel, "Weiter").doClick();
                layout(app);
                button(panel, "Aufgabe importieren …");
                button(panel, "Tests ausführen");
                button(panel, "Abgabe exportieren …");
                snapshot(app, "-schueler");
                button(panel, "Schließen").doClick();
                check(find(app, SchoolPanel.class, p -> true) == null, "Seitenpanel lässt sich nicht schließen");
                // Neu öffnen: das gespeicherte Profil wird direkt verwendet, ohne erneute Auswahl
                button(app, "Schule").doClick();
                check(button(app, "Tests ausführen") != null, "Gespeichertes Profil wird nicht verwendet");
                app.shutdown();
            } catch (IOException exception) {
                throw new java.io.UncheckedIOException(exception);
            }
        });
        System.out.println("OK — Schulmodus: Schaltfläche, Seitenpanel, Profilauswahl, Lehrer- und Schüleransicht, Schließen.");
    }

    /** Optionaler Bildschirmfoto-Export (nur mit -Dschool.shot=Datei.png), zur manuellen Sichtprüfung. */
    private static void snapshot(Container app, String suffix) throws IOException {
        String shot = System.getProperty("school.shot");
        if (shot == null) return;
        var image = new BufferedImage(app.getWidth(), app.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        app.printAll(graphics);
        graphics.dispose();
        ImageIO.write(image, "png", new File(shot.replace(".png", suffix + ".png")));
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
