import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Erzeugt Screenshots des Hauptfensters ohne Bildschirmserver.
 * Aufruf (nach java Build.java):
 *   java -Djava.awt.headless=true -cp build/CodeAtlas.jar tools/Screenshot.java [Zielordner]
 * Erzeugt: 1-start.png (Beispiel geladen) und 2-ausgefuehrt.png (nach "Code ausführen", Schritt 9).
 */
public class Screenshot {
    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "docs/images");
        if (!out.isDirectory() && !out.mkdirs()) throw new IllegalStateException("Ordner fehlt: " + out);
        Class<?> themeClass = Class.forName("codeatlas.ui.Theme");
        Class<?> workbenchClass = Class.forName("codeatlas.ui.Workbench");
        Container[] holder = new Container[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                var apply = themeClass.getDeclaredMethod("apply");
                apply.setAccessible(true);
                apply.invoke(null);
                Constructor<?> constructor = workbenchClass.getDeclaredConstructor();
                constructor.setAccessible(true);
                JComponent app = (JComponent) constructor.newInstance();
                app.setSize(1380, 810);
                layout(app);
                holder[0] = app;
                write(app, new File(out, "1-start.png"));
                find(app, JButton.class, b -> "Code ausführen".equals(b.getText())).doClick();
            } catch (ReflectiveOperationException | java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        });
        Container app = holder[0];
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        boolean done = false;
        while (!done && System.nanoTime() < deadline) {
            Thread.sleep(100);
            boolean[] flag = new boolean[1];
            SwingUtilities.invokeAndWait(() -> {
                JSlider slider = find(app, JSlider.class, s -> true);
                flag[0] = slider != null && slider.getMaximum() > 0;
            });
            done = flag[0];
        }
        if (!done) throw new IllegalStateException("Lauf wurde nicht rechtzeitig fertig.");
        SwingUtilities.invokeAndWait(() -> {
            try {
                JSlider slider = find(app, JSlider.class, s -> true);
                slider.setValue(Math.min(9, slider.getMaximum()));
                layout(app);
                write(app, new File(out, "2-ausgefuehrt.png"));
                var shutdown = app.getClass().getDeclaredMethod("shutdown");
                shutdown.setAccessible(true);
                shutdown.invoke(app);
            } catch (ReflectiveOperationException | java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        });
        System.out.println("Screenshots geschrieben nach " + out.getPath());
        System.exit(0);
    }

    private static void write(Component c, File file) throws java.io.IOException {
        var image = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        c.printAll(g);
        g.dispose();
        ImageIO.write(image, "png", file);
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) if (child instanceof Container c) layout(c);
    }

    private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> match) {
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child) && match.test(type.cast(child))) return type.cast(child);
            if (child instanceof Container c) {
                T found = find(c, type, match);
                if (found != null) return found;
            }
        }
        return null;
    }
}
