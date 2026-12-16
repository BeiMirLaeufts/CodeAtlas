package codeatlas.ui;

import javax.swing.JButton;

/** Öffentlicher Zugang zu Bausteinen des Designs für andere Pakete (Schulmodus). */
public final class Look {
    private Look() {}

    /** Schaltfläche im aktuellen Design; folgt Hell/Dunkel und Skalierung. */
    public static JButton button(String text, boolean primary) {
        return Theme.compactButton(text, primary);
    }

    /** Übernimmt für neu gebaute Komponenten das aktuelle Design (Hell/Dunkel) und die aktuelle Skalierung; nur einmal je Baum aufrufen. */
    public static void adopt(java.awt.Container component) {
        Theme.adopt(component);
    }

    /** Pixelgröße passend zur aktuellen Skalierung der Oberfläche. */
    public static int scaled(int size) {
        return Theme.scaled(size);
    }

    /** Hilfe für Abnahmetests: Design umschalten (färbt vorhandene Komponenten um). */
    public static void setLight(boolean light, java.awt.Container root) {
        Theme.useLight(light, root);
    }

    /** Hilfe für Abnahmetests: Oberfläche skalieren (z. B. 2.0 für 200 %). */
    public static void setScale(double factor, java.awt.Container root) {
        Theme.scaleUi(factor, root);
    }
}
