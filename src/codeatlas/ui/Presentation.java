package codeatlas.ui;

import javax.swing.JComponent;
import java.awt.Container;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * Präsentationsmodus für den Beamer: Werkzeugleiste und Zustandsspalte ausgeblendet, große Schrift, nur Code,
 * eine Ansicht und die Zeitleiste. Gesteuert mit Pfeiltasten, Leertaste und Bild auf/ab (Presenter-Fernbedienungen),
 * Esc beendet.
 */
final class Presentation {
    static final double SCALE = 1.6;
    static final int FONT = 18;

    interface Host {
        Container root();
        List<JComponent> hidden();
        void step(int delta);
        void first();
        void last();
        ProjectPane project();
        void changed();
    }

    private final Host host;
    private boolean active;
    private double previousScale;
    private int previousFont;
    private final KeyEventDispatcher dispatcher = event -> event.getID() == KeyEvent.KEY_PRESSED && handle(event);

    Presentation(Host host) {
        this.host = host;
    }

    boolean active() { return active; }

    void toggle() {
        if (active) stop();
        else start();
    }

    void start() {
        if (active) return;
        active = true;
        for (JComponent component : host.hidden()) component.setVisible(false);
        previousScale = Theme.scale();
        previousFont = host.project().fontSize();
        if (Theme.scale() < SCALE) Theme.scaleUi(SCALE, host.root());
        host.project().fontSize(Math.max(FONT, previousFont));
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher);
        host.changed();
    }

    void stop() {
        if (!active) return;
        active = false;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher);
        for (JComponent component : host.hidden()) component.setVisible(true);
        Theme.scaleUi(previousScale, host.root());
        host.project().fontSize(previousFont);
        host.changed();
    }

    /** Tastensteuerung im Präsentationsmodus; true, wenn die Taste verbraucht wurde. */
    boolean handle(KeyEvent event) {
        if (!active) return false;
        if (event.getModifiersEx() != 0) return false;
        switch (event.getKeyCode()) {
            case KeyEvent.VK_RIGHT, KeyEvent.VK_DOWN, KeyEvent.VK_SPACE, KeyEvent.VK_PAGE_DOWN, KeyEvent.VK_ENTER -> host.step(1);
            case KeyEvent.VK_LEFT, KeyEvent.VK_UP, KeyEvent.VK_PAGE_UP, KeyEvent.VK_BACK_SPACE -> host.step(-1);
            case KeyEvent.VK_HOME -> host.first();
            case KeyEvent.VK_END -> host.last();
            case KeyEvent.VK_ESCAPE -> stop();
            default -> {
                return false;
            }
        }
        event.consume();
        return true;
    }
}
