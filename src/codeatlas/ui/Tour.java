package codeatlas.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JSlider;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Geführter Rundgang beim ersten Start: abgedunkelte Fläche mit Spotlight um das erklärte Element und eine
 * Sprechblasen-Karte daneben. Das Overlay liegt in der Schicht MODAL_LAYER des Hauptfensters, folgt dem Element
 * bei Größenänderung und benutzt ausschließlich Theme-Farben (zur Zeichenzeit gelesen, nicht gespeichert).
 */
final class Tour {
    static final String PROPERTY = "codeatlas.tour";
    private static final String KEY = "codeatlas.tour.active";

    /** Ein Schritt: Titel, Text, betroffener Haupt-Tab (Titel) und Suche nach dem erklärten Element. */
    record Step(String title, String text, String tab, Function<Tour, Rectangle> target) {}

    private final JRootPane root;
    private final List<Step> steps = new ArrayList<>();
    private final Overlay overlay = new Overlay();
    private final JTabbedPane tabs;
    private final int originalTab;
    private final ComponentAdapter resizer;
    private final KeyEventDispatcher keys;
    private Component previousFocus;
    private int index = -1;
    private boolean active;

    private Tour(JRootPane root) {
        this.root = root;
        this.tabs = root.getContentPane() instanceof JTabbedPane pane ? pane : null;
        this.originalTab = tabs == null ? -1 : tabs.getSelectedIndex();
        defineSteps();
        resizer = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                fit();
            }
        };
        keys = event -> handleKey(event);
    }

    // ----- Erststart-Logik -----

    static Path marker() {
        return Path.of(System.getProperty("user.home"), ".codeatlas", "tour-done");
    }

    static boolean shouldAutoStart() {
        if ("off".equalsIgnoreCase(System.getProperty(PROPERTY))) return false;
        try {
            return !Files.exists(marker());
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /** Startet den Rundgang kurz nach dem ersten Zeichnen des Fensters, falls er noch nie beendet wurde. */
    static Timer autoStart(JRootPane root, int delayMillis) {
        if (!shouldAutoStart()) return null;
        var timer = new Timer(delayMillis, event -> {
            if (shouldAutoStart()) start(root);
        });
        timer.setRepeats(false);
        timer.start();
        return timer;
    }

    /** Startet den Rundgang (z. B. über Hilfe ▾). Läuft bereits einer, passiert nichts. */
    static Tour start(JRootPane root) {
        if (root == null || current(root) != null) return null;
        var tour = new Tour(root);
        tour.begin();
        return tour;
    }

    static Tour current(JRootPane root) {
        return root.getClientProperty(KEY) instanceof Tour tour && tour.active ? tour : null;
    }

    private static void writeMarker() {
        try {
            Path file = marker();
            Files.createDirectories(file.getParent());
            Files.writeString(file, "ok\n");
        } catch (Exception ignored) {
            // Schreibfehler sind unwichtig: der Rundgang erscheint dann eben noch einmal.
        }
    }

    // ----- Ablauf -----

    private void begin() {
        active = true;
        root.putClientProperty(KEY, this);
        previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        root.getLayeredPane().add(overlay, JLayeredPane.MODAL_LAYER);
        root.getLayeredPane().addComponentListener(resizer);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
        fit();
        show(0);
        overlay.requestFocusInWindow();
    }

    private void fit() {
        overlay.setBounds(0, 0, root.getLayeredPane().getWidth(), root.getLayeredPane().getHeight());
        overlay.relayout();
    }

    void next() {
        if (!active) return;
        if (index >= steps.size() - 1) finish();
        else show(index + 1);
    }

    void back() {
        if (active && index > 0) show(index - 1);
    }

    /** „Überspringen“, Esc und „Fertig“ enden gleich: Rundgang schließen, Tab zurückstellen, Marker setzen. */
    void finish() {
        if (!active) return;
        active = false;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
        root.getLayeredPane().removeComponentListener(resizer);
        root.getLayeredPane().remove(overlay);
        root.getLayeredPane().repaint();
        root.putClientProperty(KEY, null);
        selectTab("Java");
        writeMarker();
        if (previousFocus != null && previousFocus.isShowing()) previousFocus.requestFocusInWindow();
    }

    private void show(int next) {
        index = next;
        Step step = steps.get(next);
        selectTab(step.tab());
        overlay.rebuild();
    }

    private void selectTab(String title) {
        if (tabs == null) return;
        int tab = tabs.indexOfTab(title);
        if (tab >= 0 && tab != tabs.getSelectedIndex()) {
            tabs.setSelectedIndex(tab);
            tabs.validate();
        }
    }

    private boolean handleKey(KeyEvent event) {
        if (!active || !(event.getSource() instanceof Component source)
                || SwingUtilities.getRootPane(source) != root) return false;
        if (event.getID() == KeyEvent.KEY_PRESSED && event.getModifiersEx() == 0) {
            switch (event.getKeyCode()) {
                case KeyEvent.VK_ESCAPE -> finish();
                case KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> next();
                case KeyEvent.VK_LEFT -> back();
                default -> { }
            }
        }
        return true; // Solange der Rundgang läuft, gehören alle Tasten ihm (nichts landet im Editor dahinter).
    }

    // ----- Zugriff für Abnahmetests -----

    int index() { return index; }
    int count() { return steps.size(); }
    boolean active() { return active; }
    Step step(int position) { return steps.get(position); }
    Rectangle spot() { return overlay.spot == null ? null : new Rectangle(overlay.spot); }
    Rectangle cardBounds() { return overlay.card == null ? new Rectangle() : overlay.card.getBounds(); }
    JComponent overlay() { return overlay; }
    JComponent card() { return overlay.card; }
    void relayout() { overlay.relayout(); }
    /** Tastaturbelegung des Overlays (für Tests): Taste → Aktionsname. */
    Object binding(KeyStroke stroke) { return overlay.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(stroke); }
    void press(KeyEvent event) { handleKey(event); }

    // ----- Inhalt -----

    private void defineSteps() {
        steps.add(new Step("Willkommen bei CodeAtlas",
                "CodeAtlas macht sichtbar, was dein Java-Programm Schritt für Schritt tut. "
                        + "Dieser kurze Rundgang zeigt dir die wichtigsten Stellen.",
                "Java", tour -> null));
        steps.add(new Step("Der Code-Editor",
                "Hier schreibst du dein Java-Programm. Über „Beispiele ▾“ oben lädst du fertige Programme "
                        + "wie die Breitensuche zum Ausprobieren.",
                "Java", tour -> tour.bounds(tour.codeCard())));
        steps.add(new Step("Code ausführen",
                "Ein Klick startet dein Programm und zeichnet dabei jeden einzelnen Schritt auf. "
                        + "Der Rundgang selbst führt nichts aus.",
                "Java", tour -> tour.bounds(tour.button("Code ausführen", "Anhalten"))));
        steps.add(new Step("Zeitleiste: vor und zurück",
                "Mit „Weiter“ und „Zurück“ gehst du durch die Aufzeichnung, auch rückwärts. Der Regler springt "
                        + "direkt zu einem Schritt. Mit F11 geht es weiter, mit F10 über Methodenaufrufe hinweg. „Vorhersagen ▸“ lässt dich vorher raten, „Exportieren ▾“ speichert Bilder und PDFs.",
                "Java", tour -> tour.bounds(tour.timelineCard())));
        steps.add(new Step("Der Zustand",
                "Hier siehst du, was im Speicher passiert: Variablen mit ihren Werten, Strukturen wie Listen "
                        + "und Warteschlangen und, wenn das Programm einen Graphen nutzt, den Graphen. Im Graph-Editor "
                        + "baust du auch Bäume und binäre Suchbäume und übernimmst sie als Java-Code.",
                "Java", tour -> tour.union(tour.bounds(tour.visualCard()), tour.bounds(tour.stateCard()))));
        steps.add(new Step("Probleme, Ausgabe, Eingabe",
                "Bei Fehlern erklärt dir „Probleme“ in einfachen Worten, was schiefging. „Ausgabe“ zeigt, "
                        + "was dein Programm schreibt. Für Scanner-Eingaben trägst du die Werte unter „Eingabe“ ein.",
                "Java", tour -> tour.bounds(tour.inspectorTabs())));
        steps.add(new Step("Projekt und Ansicht",
                "Unter „Projekt ▾“ arbeitest du mit mehreren Dateien. „Ansicht ▾“ schaltet zwischen Hell und "
                        + "Dunkel um und macht alles größer, damit es auch am Beamer gut lesbar ist; F12 startet den Präsentationsmodus.",
                "Java", tour -> tour.union(tour.bounds(tour.button("Projekt ▾")), tour.bounds(tour.button("Ansicht ▾")))));
        steps.add(new Step("Tab „SQL“",
                "Hier übst du Datenbankabfragen Stufe für Stufe, mit Beispieldatenbanken und sofort sichtbarem "
                        + "Ergebnis.",
                "SQL", tour -> tour.tabHeader("SQL")));
        steps.add(new Step("Tab „Theoretische Informatik“",
                "Hier probierst du Automaten, Grammatiken, Turingmaschinen und Komplexität aus. Aufgabenkarten "
                        + "helfen dir beim Üben.",
                "Theoretische Informatik", tour -> tour.tabHeader("Theoretische Informatik")));
        steps.add(new Step("Schule und Hilfe",
                "Mit „Schule“ erstellen Lehrkräfte Aufgaben, und ihr löst sie direkt in CodeAtlas. "
                        + "Den Rundgang findest du jederzeit wieder unter „Hilfe ▾“ → „Rundgang starten“.",
                "Java", tour -> tour.union(tour.bounds(tour.button("Schule")), tour.bounds(tour.button("Hilfe ▾")))));
    }

    // ----- Elemente finden -----

    private Container javaRoot() {
        if (tabs != null) {
            int tab = tabs.indexOfTab("Java");
            if (tab >= 0 && tabs.getComponentAt(tab) instanceof Container container) return container;
        }
        return root.getContentPane();
    }

    private Workbench workbench() {
        return findFirst(javaRoot(), Workbench.class, component -> true);
    }

    private JButton button(String... texts) {
        List<String> wanted = List.of(texts);
        return findFirst(javaRoot(), JButton.class, button -> wanted.contains(button.getText()));
    }

    private Component codeCard() {
        Workbench workbench = workbench();
        return workbench == null ? null : workbench.project().component().getParent();
    }

    private Component visualCard() {
        Workbench workbench = workbench();
        return workbench == null ? null : workbench.views().getParent();
    }

    private Component inspectorTabs() {
        return findFirst(javaRoot(), JTabbedPane.class, pane -> pane.indexOfTab("Variablen") >= 0);
    }

    private Component stateCard() {
        Component pane = inspectorTabs();
        return pane == null ? null : pane.getParent();
    }

    private Component timelineCard() {
        JSlider slider = findFirst(javaRoot(), JSlider.class, s -> true);
        return slider == null || slider.getParent() == null ? null : slider.getParent().getParent();
    }

    private Rectangle tabHeader(String title) {
        if (tabs == null) return null;
        int tab = tabs.indexOfTab(title);
        if (tab < 0 || !tabs.isVisible()) return null;
        Rectangle area = tabs.getBoundsAt(tab);
        return area == null ? null : SwingUtilities.convertRectangle(tabs, area, overlay);
    }

    /** Rechteck der Komponente in Overlay-Koordinaten, oder null, wenn sie nicht sichtbar ist. */
    private Rectangle bounds(Component component) {
        if (component == null || component.getWidth() <= 0 || component.getHeight() <= 0) return null;
        for (Component c = component; c != null && c != root; c = c.getParent()) {
            if (!c.isVisible()) return null;
        }
        if (!SwingUtilities.isDescendingFrom(component, root)) return null;
        return SwingUtilities.convertRectangle(component.getParent(), component.getBounds(), overlay);
    }

    private Rectangle union(Rectangle a, Rectangle b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.union(b);
    }

    private static <T extends Component> T findFirst(Container parent, Class<T> type, java.util.function.Predicate<T> match) {
        if (type.isInstance(parent) && match.test(type.cast(parent))) return type.cast(parent);
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child) && match.test(type.cast(child))) return type.cast(child);
            if (child instanceof Container container) {
                T found = findFirst(container, type, match);
                if (found != null) return found;
            }
        }
        return null;
    }

    // ----- Overlay -----

    private final class Overlay extends JComponent {
        Rectangle spot;
        Card card;
        private Polygon pointer;
        private int builtWidth = -1;

        Overlay() {
            setOpaque(false);
            setFocusable(true);
            setLayout(null);
            addMouseListener(new MouseAdapter() {});
            addMouseMotionListener(new MouseAdapter() {});
            addMouseWheelListener(event -> { });
            var map = getInputMap(WHEN_IN_FOCUSED_WINDOW);
            map.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "skip");
            map.put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "next");
            map.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "next");
            map.put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "back");
            getActionMap().put("skip", new Act(Tour.this::finish));
            getActionMap().put("next", new Act(Tour.this::next));
            getActionMap().put("back", new Act(Tour.this::back));
        }

        /** Baut die Karte für den aktuellen Schritt neu (Text, Schrittzahl, Knöpfe). */
        void rebuild() {
            if (card != null) remove(card);
            card = null;
            if (index < 0) return;
            builtWidth = cardWidth();
            card = new Card(steps.get(index), builtWidth);
            add(card);
            relayout();
        }

        private int cardWidth() {
            return Math.max(Theme.scaled(200), Math.min(Theme.scaled(400), getWidth() - 2 * Theme.scaled(16)));
        }

        void relayout() {
            if (card != null && builtWidth != cardWidth()) {
                remove(card);
                builtWidth = cardWidth();
                card = new Card(steps.get(index), builtWidth);
                add(card);
            }
            layoutCard();
            revalidate();
            repaint();
        }

        private Rectangle currentSpot() {
            if (index < 0) return null;
            Rectangle found = steps.get(index).target().apply(Tour.this);
            if (found == null || found.isEmpty()) return null;
            int pad = Theme.scaled(6);
            Rectangle padded = new Rectangle(found.x - pad, found.y - pad, found.width + 2 * pad, found.height + 2 * pad);
            return padded.intersection(new Rectangle(0, 0, getWidth(), getHeight()));
        }

        private void layoutCard() {
            spot = currentSpot();
            pointer = null;
            if (card == null) return;
            Dimension size = card.getPreferredSize();
            int w = Math.min(size.width, getWidth()), h = Math.min(size.height, getHeight());
            int margin = Theme.scaled(12), gap = Theme.scaled(20);
            Rectangle area = new Rectangle(margin, margin, Math.max(1, getWidth() - 2 * margin),
                    Math.max(1, getHeight() - 2 * margin));
            int x, y;
            char side = 0;
            if (spot == null) {
                x = (getWidth() - w) / 2;
                y = (getHeight() - h) / 2;
            } else {
                int below = area.y + area.height - (spot.y + spot.height + gap);
                int above = spot.y - gap - area.y;
                int right = area.x + area.width - (spot.x + spot.width + gap);
                int left = spot.x - gap - area.x;
                boolean wide = spot.width > spot.height * 3 / 2;
                char[] order = wide ? new char[]{'b', 'a', 'r', 'l'} : new char[]{'r', 'l', 'b', 'a'};
                for (char option : order) {
                    int room = switch (option) { case 'b' -> below; case 'a' -> above; case 'r' -> right; default -> left; };
                    boolean fits = (option == 'b' || option == 'a') ? room >= h : room >= w;
                    if (fits) { side = option; break; }
                }
                if (side == 0) {
                    // Nichts passt daneben: dort mit dem meisten Platz, die Karte darf den Rand des Ausschnitts überdecken.
                    int best = Math.max(Math.max(below, above), Math.max(right, left));
                    side = best == below ? 'b' : best == above ? 'a' : best == right ? 'r' : 'l';
                    int cx = spot.x + spot.width / 2, cy = spot.y + spot.height / 2;
                    x = Math.min(Math.max(cx - w / 2, area.x), area.x + area.width - w);
                    y = Math.min(Math.max(cy - h / 2, area.y), area.y + area.height - h);
                    card.setBounds(x, y, w, h);
                    settle(card);
                    return;
                }
                int cx = spot.x + spot.width / 2, cy = spot.y + spot.height / 2;
                switch (side) {
                    case 'b' -> { x = cx - w / 2; y = spot.y + spot.height + gap; }
                    case 'a' -> { x = cx - w / 2; y = spot.y - gap - h; }
                    case 'r' -> { x = spot.x + spot.width + gap; y = cy - h / 2; }
                    default -> { x = spot.x - gap - w; y = cy - h / 2; }
                }
            }
            x = Math.min(Math.max(x, area.x), Math.max(area.x, area.x + area.width - w));
            y = Math.min(Math.max(y, area.y), Math.max(area.y, area.y + area.height - h));
            card.setBounds(x, y, w, h);
            settle(card);
            if (spot != null) pointer = pointer(side);
        }

        /** Dreieck an der Kartenkante, das auf den Ausschnitt zeigt. */
        private Polygon pointer(char side) {
            int t = Theme.scaled(10), inset = Theme.scaled(22);
            Rectangle c = card.getBounds();
            int cx = spot.x + spot.width / 2, cy = spot.y + spot.height / 2;
            switch (side) {
                case 'b', 'a' -> {
                    int x = Math.min(Math.max(cx, c.x + inset), c.x + c.width - inset);
                    int edge = side == 'b' ? c.y : c.y + c.height;
                    int tip = side == 'b' ? c.y - t : c.y + c.height + t;
                    return new Polygon(new int[]{x - t, x + t, x}, new int[]{edge, edge, tip}, 3);
                }
                default -> {
                    int y = Math.min(Math.max(cy, c.y + inset), c.y + c.height - inset);
                    int edge = side == 'r' ? c.x : c.x + c.width;
                    int tip = side == 'r' ? c.x - t : c.x + c.width + t;
                    return new Polygon(new int[]{edge, edge, tip}, new int[]{y - t, y + t, y}, 3);
                }
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Rectangle now = currentSpot();
            if (!java.util.Objects.equals(now, spot)) {
                layoutCard();
            }
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color base = Theme.isLight() ? Theme.TEXT : Theme.BG;
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), Theme.isLight() ? 150 : 190));
            var dim = new Area(new Rectangle(0, 0, getWidth(), getHeight()));
            int arc = Theme.scaled(14);
            if (spot != null) {
                var hole = new RoundRectangle2D.Double(spot.x, spot.y, spot.width, spot.height, arc, arc);
                dim.subtract(new Area(hole));
                g.fill(dim);
                g.setColor(Theme.MINT);
                g.setStroke(new java.awt.BasicStroke(Math.max(1.5f, Theme.scaled(2))));
                g.draw(new RoundRectangle2D.Double(spot.x, spot.y, spot.width, spot.height, arc, arc));
            } else {
                g.fill(dim);
            }
            if (pointer != null) {
                g.setColor(Theme.PANEL);
                g.fill(pointer);
                g.setColor(Theme.EDGE);
                g.setStroke(new java.awt.BasicStroke(1f));
                g.draw(pointer);
            }
            g.dispose();
        }
    }

    /** Ordnet den Inhalt der Karte sofort an (auch ohne sichtbares Fenster, z. B. in Tests). */
    private static void settle(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) settle(container);
        }
    }

    private static final class Act extends javax.swing.AbstractAction {
        private final Runnable action;

        Act(Runnable action) {
            this.action = action;
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            action.run();
        }
    }

    /** Die Sprechblase: Schrittzahl, Titel, umbrechender Text, Knöpfe. Farben werden beim Zeichnen gelesen. */
    private final class Card extends JPanel {
        Card(Step step, int width) {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            int pad = Theme.scaled(16);
            setBorder(BorderFactory.createEmptyBorder(pad, pad + Theme.scaled(2), pad, pad + Theme.scaled(2)));
            int inner = width - 2 * (pad + Theme.scaled(2));
            boolean last = index == steps.size() - 1;

            JLabel count = Theme.label((index + 1) + " von " + steps.size(), 12, false, Theme.MINT);
            count.setAlignmentX(LEFT_ALIGNMENT);
            add(count);
            add(Box.createVerticalStrut(Theme.scaled(4)));
            JLabel title = Theme.label("<html><body style='width:" + inner + "px'>" + step.title() + "</body></html>",
                    19, true, Theme.TEXT);
            title.setAlignmentX(LEFT_ALIGNMENT);
            add(title);
            add(Box.createVerticalStrut(Theme.scaled(8)));
            JLabel text = Theme.label("<html><body style='width:" + inner + "px'>" + step.text() + "</body></html>",
                    14, false, Theme.MUTED);
            text.setAlignmentX(LEFT_ALIGNMENT);
            add(text);
            add(Box.createVerticalStrut(Theme.scaled(14)));

            var row = new JPanel(new BorderLayout(Theme.scaled(8), 0));
            row.setOpaque(false);
            row.setAlignmentX(LEFT_ALIGNMENT);
            var skip = Theme.button(last ? "Schließen" : "Überspringen (Esc)", false);
            if (!last) {
                skip.setToolTipText("Rundgang beenden. Du findest ihn später unter Hilfe ▾.");
                skip.addActionListener(event -> finish());
                skip.setFocusable(false);
                row.add(skip, BorderLayout.WEST);
            }
            var right = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.scaled(6), 0));
            right.setOpaque(false);
            if (index > 0) {
                var previous = Theme.button("Zurück", false);
                previous.setFocusable(false);
                previous.addActionListener(event -> back());
                right.add(previous);
            }
            var forward = Theme.button(last ? "Fertig" : "Weiter", true);
            forward.setFocusable(false);
            forward.addActionListener(event -> next());
            right.add(forward);
            row.add(right, BorderLayout.EAST);
            add(row);
            setSize(width, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int arc = Theme.scaled(16);
            g.setColor(Theme.PANEL);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(Theme.EDGE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.dispose();
        }
    }
}
