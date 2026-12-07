package codeatlas.ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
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
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        var finished = new AtomicReference<>(false);
        while (!finished.get() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            SwingUtilities.invokeAndWait(() -> finished.set(find(app, JButton.class,
                    button -> button.getText().equals("Code ausführen")) != null));
        }
        check(finished.get(), "Java-Lauf nicht beendet");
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
            check(find(app, JTextArea.class, label -> label.getText().contains("A → C")) != null,
                    "Die Kantenanzeige ist nicht synchron");
        });
        SwingUtilities.invokeAndWait(() -> {
            if (args.length > 0) {
                layout(app);
                var image = new BufferedImage(app.getWidth(), app.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                app.printAll(graphics);
                graphics.dispose();
                try {
                    ImageIO.write(image, "png", new File(args[0]));
                } catch (java.io.IOException exception) {
                    throw new java.io.UncheckedIOException(exception);
                }
            }
            var editor = find(app, JTextPane.class, component -> true);
            editor.setText(editor.getText() + "\n");
            var slider = find(app, JSlider.class, component -> true);
            check(slider.getMaximum() == 0 && !slider.isEnabled(), "Alter Lauf blieb nach Codeänderung sichtbar");
            app.shutdown();
        });
        System.out.println("OK — Editor, Ausführen, Vor/Zurück, Sprung in Zeitleiste, Kantenanzeige, Variablen, Codeänderung.");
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
