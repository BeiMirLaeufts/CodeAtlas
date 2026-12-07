package codeatlas.ui;

import javax.swing.JButton;

/** Öffentlicher Zugang zu Bausteinen des Designs für andere Pakete (Schulmodus). */
public final class Look {
    private Look() {}

    /** Schaltfläche im aktuellen Design; folgt Hell/Dunkel und Skalierung. */
    public static JButton button(String text, boolean primary) {
        return Theme.compactButton(text, primary);
    }
}
