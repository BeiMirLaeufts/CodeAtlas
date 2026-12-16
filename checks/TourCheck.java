package codeatlas.ui;

import javax.imageio.ImageIO;
import javax.swing.JRootPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Abnahme des Rundgangs: Erststart-Logik (Marker im eigenen Test-Home), Bedienung (Weiter, Zurück, Überspringen, Esc),
 * Ziel-Elemente aller Schritte, Karte bleibt im Fenster (960x600, 100 % und 200 %), Tab-Wechsel samt Rückstellung und
 * Darstellung in beiden Designs. Mit einem Ordner als Argument werden Screenshots geschrieben.
 */
public class TourCheck {
    private static File shots;

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            shots = new File(args[0]);
            shots.mkdirs();
        }
        Path home = Files.createTempDirectory("codeatlas-tour-home");
        System.setProperty("user.home", home.toString());
        System.clearProperty(Tour.PROPERTY);
        SwingUtilities.invokeAndWait(Theme::apply);

        firstStartLogic(home);
        var root = new AtomicReference<JRootPane>();
        SwingUtilities.invokeAndWait(() -> root.set(window(1380, 810)));
        controls(root.get(), home);
        targets(root.get());
        geometry();
        tabs(root.get());
        designs(root.get());
        helpTexts();
        System.out.println("OK — Rundgang: Erststart/Marker, Weiter/Zurück/Überspringen/Esc, Ziel je Schritt, "
                + "Karte im Fenster (960x600, 100 und 200 %), Tab-Wechsel mit Rückstellung, beide Designs.");
        System.exit(0);
    }

    private static void firstStartLogic(Path home) throws Exception {
        check(Tour.shouldAutoStart(), "Ohne Marker muss der Rundgang starten");
        System.setProperty(Tour.PROPERTY, "off");
        check(!Tour.shouldAutoStart(), "codeatlas.tour=off muss den Start verhindern");
        System.clearProperty(Tour.PROPERTY);
        var started = new AtomicReference<JRootPane>();
        SwingUtilities.invokeAndWait(() -> started.set(window(1380, 810)));
        SwingUtilities.invokeAndWait(() -> check(Tour.autoStart(started.get(), 10) != null, "Zeitgeber fehlt"));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (Tour.current(started.get()) == null && System.nanoTime() < deadline) Thread.sleep(20);
        check(Tour.current(started.get()) != null, "Rundgang startet nach Verzögerung nicht");
        SwingUtilities.invokeAndWait(() -> Tour.current(started.get()).finish());
        check(Files.exists(home.resolve(".codeatlas").resolve("tour-done")), "Marker nicht geschrieben");
        check(!Tour.shouldAutoStart(), "Mit Marker darf der Rundgang nicht starten");
        SwingUtilities.invokeAndWait(() -> check(Tour.autoStart(started.get(), 10) == null, "Start trotz Marker"));
        // Schreibfehler werden still ignoriert: .codeatlas ist eine Datei statt Ordner.
        Path blocked = Files.createTempDirectory("codeatlas-tour-blocked");
        Files.writeString(blocked.resolve(".codeatlas"), "x");
        System.setProperty("user.home", blocked.toString());
        SwingUtilities.invokeAndWait(() -> {
            Tour tour = Tour.start(started.get());
            check(tour != null, "Manueller Start (Hilfe) muss auch mit Marker gehen");
            tour.finish();
        });
        System.setProperty("user.home", home.toString());
    }

    private static void controls(JRootPane root, Path home) throws Exception {
        Files.deleteIfExists(home.resolve(".codeatlas").resolve("tour-done"));
        SwingUtilities.invokeAndWait(() -> {
            Tour tour = start(root);
            check(tour.index() == 0 && tour.count() >= 9 && tour.count() <= 10, "Schrittzahl " + tour.count());
            check(Tour.start(root) == null, "Zweiter Rundgang darf nicht parallel starten");
            tour.back();
            check(tour.index() == 0, "Zurück am Anfang bleibt auf Schritt 1");
            tour.next();
            tour.next();
            check(tour.index() == 2, "Weiter");
            tour.back();
            check(tour.index() == 1, "Zurück");
            check("next".equals(tour.binding(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0)))
                    && "next".equals(tour.binding(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0)))
                    && "back".equals(tour.binding(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0)))
                    && "skip".equals(tour.binding(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0))),
                    "Tastaturbelegung Pfeile/Enter/Esc");
            tour.press(key(root, KeyEvent.VK_RIGHT));
            check(tour.index() == 2, "Pfeil rechts");
            tour.press(key(root, KeyEvent.VK_LEFT));
            check(tour.index() == 1, "Pfeil links");
            tour.press(key(root, KeyEvent.VK_ENTER));
            check(tour.index() == 2, "Enter");
            tour.press(key(root, KeyEvent.VK_ESCAPE));
            check(!tour.active() && Tour.current(root) == null, "Esc beendet den Rundgang");
            check(tour.overlay().getParent() == null, "Overlay muss entfernt sein");
        });
        check(Files.exists(home.resolve(".codeatlas").resolve("tour-done")), "Marker nach Esc");
        Files.deleteIfExists(home.resolve(".codeatlas").resolve("tour-done"));
        SwingUtilities.invokeAndWait(() -> {
            Tour tour = start(root);
            for (int i = 0; i < tour.count() - 1; i++) tour.next();
            check(tour.index() == tour.count() - 1, "Letzter Schritt");
            tour.next();
            check(!tour.active(), "Fertig beendet den Rundgang");
        });
        check(Files.exists(home.resolve(".codeatlas").resolve("tour-done")), "Marker nach Fertig");
        Files.deleteIfExists(home.resolve(".codeatlas").resolve("tour-done"));
        SwingUtilities.invokeAndWait(() -> {
            Tour tour = start(root);
            tour.finish();
            check(Files.exists(home.resolve(".codeatlas").resolve("tour-done")), "Marker nach Überspringen");
        });
    }

    private static void targets(JRootPane root) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Tour tour = start(root);
            for (int i = 0; i < tour.count(); i++) {
                while (tour.index() < i) tour.next();
                layout(root.getContentPane());
                tour.relayout();
                String name = tour.step(i).title();
                if (i == 0) {
                    check(tour.spot() == null, "Willkommen erklärt mittig");
                    Rectangle card = tour.cardBounds();
                    check(Math.abs(card.x + card.width / 2 - root.getLayeredPane().getWidth() / 2) <= 2, "Karte mittig");
                } else {
                    check(tour.spot() != null && tour.spot().width > 5 && tour.spot().height > 5,
                            "Schritt " + (i + 1) + " (" + name + ") ohne Zielelement: " + tour.spot() + " overlay=" + tour.overlay().getBounds() + " tab=" + ((JTabbedPane) root.getContentPane()).getSelectedIndex());
                    check(!tour.spot().intersects(tour.cardBounds()) || tour.spot().width * tour.spot().height > 150_000,
                            "Karte verdeckt das Ziel in Schritt " + (i + 1));
                }
                check(tour.card().getComponentCount() > 0, "Karte leer");
            }
            tour.finish();
        });
        // Ohne Tab-Leiste (nur Workbench im Fenster) und mit unsichtbarem Ziel: mittig erklären.
        SwingUtilities.invokeAndWait(() -> {
            var small = new JRootPane();
            small.setContentPane(new Workbench());
            small.setSize(1000, 700);
            small.getLayeredPane().setSize(1000, 700);
            layout(small.getContentPane());
            Tour tour = Tour.start(small);
            for (int i = 0; i < tour.count(); i++) {
                while (tour.index() < i) tour.next();
                tour.relayout();
                Rectangle card = tour.cardBounds();
                check(new Rectangle(0, 0, 1000, 700).contains(card), "Karte im Fenster ohne Tabs, Schritt " + (i + 1));
                if (i == 7 || i == 8) check(tour.spot() == null, "Ohne Tab-Leiste mittig erklären");
            }
            tour.finish();
        });
    }

    private static void geometry() throws Exception {
        for (double scale : new double[]{1.0, 2.0}) {
            SwingUtilities.invokeAndWait(() -> {
                int w = (int) Math.round(960 * scale), h = (int) Math.round(600 * scale);
                JRootPane root = window(w, h);
                Theme.scaleUi(scale, root.getContentPane());
                layout(root.getContentPane());
                Tour tour = Tour.start(root);
                Rectangle window = new Rectangle(0, 0, w, h);
                for (int i = 0; i < tour.count(); i++) {
                    while (tour.index() < i) tour.next();
                    layout(root.getContentPane());
                    tour.relayout();
                    Rectangle card = tour.cardBounds();
                    check(window.contains(card), "Karte außerhalb bei " + w + "x" + h + " Schritt " + (i + 1) + ": " + card);
                    check(tour.card().getPreferredSize().height <= h, "Karte höher als das Fenster, Schritt " + (i + 1));
                    if (scale == 2.0 && i == 2) snapshot(root, "tour_960x600_200_schritt3.png");
                }
                // Resize: Karte bleibt im Fenster, Ausschnitt folgt dem Element.
                root.setSize(w + 300, h + 100);
                root.getLayeredPane().setSize(w + 300, h + 100);
                layout(root.getContentPane());
                tour.relayout();
                check(new Rectangle(0, 0, w + 300, h + 100).contains(tour.cardBounds()), "Karte nach Resize");
                tour.finish();
                Theme.scaleUi(1.0, root.getContentPane());
            });
        }
    }

    private static void tabs(JRootPane root) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var pane = (JTabbedPane) root.getContentPane();
            pane.setSelectedIndex(0);
            Tour tour = start(root);
            for (int i = 0; i < 7; i++) tour.next();
            check(pane.getSelectedIndex() == pane.indexOfTab("SQL"), "SQL-Schritt wechselt den Tab");
            tour.next();
            check(pane.getSelectedIndex() == pane.indexOfTab("Theoretische Informatik"), "Theorie-Schritt wechselt den Tab");
            tour.back();
            check(pane.getSelectedIndex() == pane.indexOfTab("SQL"), "Zurück stellt den Tab des Schritts ein");
            tour.next();
            tour.next();
            check(pane.getSelectedIndex() == pane.indexOfTab("Java"), "Schule-Schritt zurück auf Java");
            tour.back();
            tour.back();
            check(pane.getSelectedIndex() == pane.indexOfTab("SQL"), "wieder SQL");
            tour.press(key(root, KeyEvent.VK_ESCAPE));
            check(pane.getSelectedIndex() == pane.indexOfTab("Java"), "Ende stellt Java wieder ein");
        });
    }

    private static void designs(JRootPane root) throws Exception {
        for (boolean light : new boolean[]{false, true}) {
            SwingUtilities.invokeAndWait(() -> {
                var app = (Workbench) ((JTabbedPane) root.getContentPane()).getComponentAt(0);
                app.menus().setLight(light);
                layout(root.getContentPane());
                Tour tour = start(root);
                for (int i = 0; i < tour.count(); i++) {
                    while (tour.index() < i) tour.next();
                    layout(root.getContentPane());
                    tour.relayout();
                    if (i == 0 || i == 2 || i == 7 || i == 9) {
                        snapshot(root, "tour_" + (light ? "hell" : "dunkel") + "_schritt" + (i + 1) + ".png");
                    }
                }
                tour.finish();
                app.menus().setLight(false);
            });
        }
    }

    private static void helpTexts() {
        check(AppInfo.VERSION.matches("\\d+\\.\\d+\\.\\d+"), "Version");
        boolean f10 = false, f11 = false, f5 = false, find = false;
        for (String[] row : HelpMenu.shortcutRows()) {
            f5 |= row[0].contains("F5");
            f10 |= row[0].contains("F10");
            f11 |= row[0].contains("F11");
            find |= row[0].contains("+F");
        }
        check(f5 && f10 && f11 && find, "Tastenkürzel F5/F10/F11/Suche");
        boolean tree = false;
        for (String[] row : HelpMenu.shortcutRows()) tree |= row[0].contains("Einfg") && row[1].contains("Baum");
        check(tree, "Tastenkürzel des Baum-Editors fehlen");
    }

    // ----- Hilfsmittel -----

    private static JRootPane window(int w, int h) {
        var root = new JRootPane();
        var tabs = new JTabbedPane();
        tabs.addTab("Java", new Workbench());
        tabs.addTab("SQL", new SqlPanel());
        tabs.addTab("Theoretische Informatik", new TheoryPane());
        root.setContentPane(tabs);
        root.setSize(w, h);
        root.getLayeredPane().setSize(w, h);
        root.doLayout();
        layout(root.getContentPane());
        return root;
    }

    private static Tour start(JRootPane root) {
        layout(root.getContentPane());
        Tour tour = Tour.start(root);
        check(tour != null, "Rundgang startet nicht");
        return tour;
    }

    private static KeyEvent key(JRootPane root, int code) {
        return new KeyEvent(root.getContentPane(), KeyEvent.KEY_PRESSED, 0, 0, code, KeyEvent.CHAR_UNDEFINED);
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layout(container);
        }
    }

    private static void snapshot(JRootPane root, String name) {
        if (shots == null) return;
        var image = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        root.printAll(graphics);
        graphics.dispose();
        try {
            ImageIO.write(image, "png", new File(shots, name));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
