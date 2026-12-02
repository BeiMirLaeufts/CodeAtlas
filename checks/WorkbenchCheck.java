package codeatlas.ui;

import codeatlas.lesson.Examples;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

public class WorkbenchCheck {
    public static void main(String[] args) throws Exception {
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
        waitForRun(app);
        SwingUtilities.invokeAndWait(() -> {
            JSlider slider = find(app, JSlider.class, component -> true);
            check(slider.getMaximum() > 25, "Keine aufgezeichneten Schritte auf der Zeitleiste");
            button(app, "Weiter").doClick();
            check(slider.getValue() == 1, "Weiter schaltet nicht um");
            button(app, "Zurück").doClick();
            check(slider.getValue() == 0, "Zurück schaltet nicht um");
            var table = find(app, JTable.class, component -> true);
            boolean found = false;
            for (int i = 0; i <= slider.getMaximum(); i++) {
                slider.setValue(i);
                if (value(table, "visited").equals("[\"A\", \"B\", \"C\"]")
                        && value(table, "queue").equals("[\"B\"]")) {
                    found = true;
                    break;
                }
            }
            check(found, "Der Zustand aus der Skizze fehlt in der UI");
            check(find(app, JLabel.class, label -> label.getText().contains("A → C")) != null,
                    "Die Kantenanzeige ist nicht synchron");
        });
        SwingUtilities.invokeAndWait(() -> {
            var editor = find(app, JTextPane.class, component -> true);
            editor.setText(Examples.TREE.source());
            var slider = find(app, JSlider.class, component -> true);
            check(slider.getMaximum() == 0 && !slider.isEnabled(), "Alter Lauf blieb nach Codeänderung sichtbar");
            var tabs = find(app, JTabbedPane.class, pane -> pane.indexOfTab("Baum") >= 0);
            tabs.setSelectedIndex(tabs.indexOfTab("Baum"));
            button(app, "Code ausführen").doClick();
        });
        waitForRun(app);
        SwingUtilities.invokeAndWait(() -> {
            var slider = find(app, JSlider.class, component -> true);
            var calls = find(app, JList.class, component -> true);
            boolean matched = false;
            for (int i = 1; i <= slider.getMaximum(); i++) {
                slider.setValue(i);
                if (find(app, JLabel.class, label -> label.getText().equals("Aktiv: 1")) != null
                        && calls.getModel().getSize() == 4 && calls.getModel().getElementAt(0).toString().startsWith("sum(1)")) {
                    matched = true;
                    break;
                }
            }
            check(matched, "Baum und Aufrufstapel laufen auseinander");
            int active = slider.getValue();
            button(app, "Aufruf verlassen").doClick();
            check(slider.getValue() > active && calls.getModel().getSize() == 3,
                    "Aufruf verlassen muss aus sum(1) in den Elternaufruf zurückkehren");
            slider.setValue(active);
            button(app, "Aufruf überspringen").doClick();
            check(slider.getValue() > active && calls.getModel().getSize() <= 4,
                    "Überspringen darf nicht in einen tieferen Aufruf wechseln");
            slider.setValue(0);
            check(!button(app, "Aufruf verlassen").isEnabled(), "main hat keinen übergeordneten Aufruf");
            check(find(app, JLabel.class, label -> label.getText().equals("Aktiv: 1")) == null,
                    "Aktiver Knoten wurde beim Zurückspringen nicht entfernt");
            slider.setValue(active);
            check(find(app, JLabel.class, label -> label.getText().equals("Aktiv: 1")) != null,
                    "Aktiver Knoten fehlt beim erneuten Vorspulen");
            if (args.length > 0) capture(app, args[0]);
            app.shutdown();
        });
        System.out.println("OK — Editor, Ausführen, Vor/Zurück, Graphzustand, Baum und Aufrufstapel auf der Zeitleiste.");
    }

    private static void waitForRun(Workbench app) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        var finished = new AtomicReference<>(false);
        while (!finished.get() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> finished.set(find(app, JButton.class,
                    button -> button.getText().equals("Code ausführen")) != null));
        }
        check(finished.get(), "Java-Lauf nicht beendet");
    }

    private static void capture(Workbench app, String path) {
        layout(app);
        var image = new BufferedImage(app.getWidth(), app.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        app.printAll(graphics);
        graphics.dispose();
        try {
            ImageIO.write(image, "png", new File(path));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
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
