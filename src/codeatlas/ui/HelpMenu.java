package codeatlas.ui;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.InputEvent;

/** Menü „Hilfe ▾“: Rundgang, Tastenkürzel und Programminfo. */
final class HelpMenu {
    private HelpMenu() {}

    static void show(JComponent anchor) {
        var menu = new JPopupMenu();
        menu.add(item("Rundgang starten", () -> Tour.start(anchor.getRootPane())));
        menu.add(item("Tastenkürzel anzeigen", () -> shortcuts(anchor)));
        menu.addSeparator();
        menu.add(item("Über " + AppInfo.NAME, () -> about(anchor)));
        menu.show(anchor, 0, anchor.getHeight());
    }

    private static JMenuItem item(String text, Runnable action) {
        var item = new JMenuItem(text);
        item.addActionListener(event -> action.run());
        return item;
    }

    /** Zeilen der Tastenkürzel-Tabelle: {Taste, Wirkung}. Für Abnahmetests sichtbar. */
    static String[][] shortcutRows() {
        String mod = EditorMenus.shortcut() == InputEvent.META_DOWN_MASK ? "Cmd" : "Strg";
        return new String[][]{
                {"F5  oder  " + mod + "+Enter", "Code ausführen"},
                {"F11  /  Umschalt+F11", "Ein Schritt weiter / zurück"},
                {"F10  /  Umschalt+F10", "Über Methodenaufrufe hinweg weiter / zurück"},
                {"Alt+←  /  Alt+→", "Einzelne Schritte zurück / weiter"},
                {"Alt+Pos1  /  Alt+Ende", "Zum ersten / letzten Schritt"},
                {"F9", "Haltepunkt in der aktuellen Zeile setzen oder entfernen"},
                {"F8  /  Umschalt+F8", "Zum nächsten / vorherigen Haltepunkt"},
                {"F12  oder  " + mod + "+Umschalt+P", "Präsentationsmodus (Beamer): Bild↑/↓, Pfeile, Leertaste; Esc beendet"},
                {mod + "+F", "Im Code suchen"},
                {mod + "+S", "Speichern"},
                {mod + "+Plus / Minus / 0", "Schrift größer / kleiner / normal"},
                {"Graph-Editor:  Einfg", "Im Baum-Modus ein Kind an den gewählten Knoten hängen"},
                {"Graph-Editor:  Strg+←  /  Strg+→", "Im Baum-Modus Kinder umordnen"},
                {"Graph-Editor:  Entf  /  Strg+Z", "Auswahl (im Baum: Teilbaum) löschen / rückgängig"},
        };
    }

    static void shortcuts(JComponent anchor) {
        var panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        int row = 0;
        for (String[] line : shortcutRows()) {
            var keys = new GridBagConstraints();
            keys.gridy = row;
            keys.anchor = GridBagConstraints.WEST;
            keys.insets = new Insets(Theme.scaled(3), 0, Theme.scaled(3), Theme.scaled(24));
            panel.add(Theme.label(line[0], 14, true, Theme.TEXT), keys);
            var what = new GridBagConstraints();
            what.gridy = row;
            what.gridx = 1;
            what.anchor = GridBagConstraints.WEST;
            panel.add(Theme.label(line[1], 14, false, Theme.MUTED), what);
            row++;
        }
        JOptionPane.showMessageDialog(anchor, panel, "Tastenkürzel", JOptionPane.PLAIN_MESSAGE);
    }

    static void about(JComponent anchor) {
        var panel = new JPanel(new java.awt.BorderLayout(0, Theme.scaled(6)));
        panel.setOpaque(false);
        panel.add(Theme.label(AppInfo.NAME + "  " + AppInfo.VERSION, 18, true, Theme.TEXT), java.awt.BorderLayout.NORTH);
        JLabel text = Theme.label("<html>Lernwerkzeug für den Informatikunterricht:<br>"
                + "Java-Programme Schritt für Schritt nachvollziehen,<br>SQL üben und Theoretische Informatik "
                + "ausprobieren.<br>CodeAtlas läuft lokal und braucht kein Internet.</html>", 14, false, Theme.MUTED);
        panel.add(text);
        JOptionPane.showMessageDialog(anchor, panel, "Über " + AppInfo.NAME, JOptionPane.PLAIN_MESSAGE);
    }
}
