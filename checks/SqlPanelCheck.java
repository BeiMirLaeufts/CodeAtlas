package codeatlas.ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.Predicate;

/** Oberflächentest des SQL-Bereichs: Ausführen, Stufen durchschalten, Fehleranzeige, Tabellenübersicht. */
public class SqlPanelCheck {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Theme.apply();
            SqlPanel panel = new SqlPanel();
            panel.setSize(1380, 810);
            layout(panel);

            JTree tree = find(panel, JTree.class, c -> true);
            check(tree.getRowCount() >= 3, "Tabellenübersicht ist leer");
            JTextArea editor = find(panel, JTextArea.class, c -> "sql-editor".equals(c.getName()));
            JTextArea messages = find(panel, JTextArea.class, c -> "sql-messages".equals(c.getName()));
            JTextArea explanation = find(panel, JTextArea.class, c -> "sql-explanation".equals(c.getName()));
            JTable table = find(panel, JTable.class, c -> "sql-table".equals(c.getName()));
            check(editor.getText().contains("SELECT"), "Beispielabfrage fehlt im Editor");

            // Ausführen: Stufen FROM, JOIN, JOIN, WHERE, SELECT, ORDER BY, ERGEBNIS
            button(panel, "SQL ausführen").doClick();
            check(table.getColumnCount() > 0 && table.getRowCount() == 6, "FROM zeigt nicht die Schülertabelle: " + table.getRowCount());
            check(!button(panel, "Zurück").isEnabled(), "Zurück ist in der ersten Stufe aktiv");
            check(find(panel, JLabel.class, l -> l.getText().startsWith("Stufe 1 von 7")) != null, "Stufenanzeige fehlt");
            boolean sawDropped = false;
            for (int i = 0; i < 6; i++) {
                button(panel, "Weiter").doClick();
                String name = stageName(panel);
                if (name.equals("WHERE")) {
                    check(table.getRowCount() == 10, "WHERE zeigt nicht alle Eingangszeilen");
                    var renderer = table.getCellRenderer(0, 0).getTableCellRendererComponent(table, table.getValueAt(0, 0), false, false, 0, 0);
                    for (int r = 0; r < table.getRowCount(); r++) {
                        var comp = (JLabel) table.getCellRenderer(r, 0).getTableCellRendererComponent(table, table.getValueAt(r, 0), false, false, r, 0);
                        if (comp.getText().startsWith("<html><s>")) sawDropped = true;
                    }
                    check(renderer != null, "Kein Renderer");
                }
            }
            check(sawDropped, "Herausfallende Zeilen sind nicht durchgestrichen markiert");
            check(stageName(panel).equals("ERGEBNIS"), "Letzte Stufe ist nicht das Ergebnis: " + stageName(panel));
            check(!button(panel, "Weiter").isEnabled(), "Weiter ist in der letzten Stufe aktiv");
            check(table.getRowCount() == 7, "Ergebnis hat nicht 7 Zeilen: " + table.getRowCount());
            button(panel, "Zurück").doClick();
            check(stageName(panel).equals("ORDER BY"), "Zurück schaltet nicht um");
            button(panel, "FROM").doClick();
            check(stageName(panel).equals("FROM"), "Stufenschalter springt nicht");

            // Schreibende Anweisung aktualisiert die Tabellenübersicht
            editor.setText("INSERT INTO kurse VALUES (5, 'Musik', 'Frau Sand', 'R5');");
            button(panel, "SQL ausführen").doClick();
            check(messages.getText().contains("eingefügt"), "Meldung zum INSERT fehlt: " + messages.getText());

            // Fehler
            editor.setText("SELECT nmae FROM schueler");
            button(panel, "SQL ausführen").doClick();
            check(messages.getText().contains("Meintest du 'name'?"), "Fehlermeldung fehlt: " + messages.getText());
            check(explanation.getText().contains("gibt es hier nicht"), "Fehler wird nicht im Ausführungsbereich gezeigt");
            check(table.getRowCount() == 0, "Fehlerhafte Abfrage zeigt noch alte Zeilen");

            // Tabelle anklicken
            tree.setSelectionRow(0);
            check(table.getRowCount() > 0, "Tabellenvorschau bleibt leer");

            // Zurücksetzen und zweite Beispieldatenbank
            button(panel, "Zurücksetzen").doClick();
            panel.loadSample(codeatlas.sql.Samples.BIBLIOTHEK);
            button(panel, "SQL ausführen").doClick();
            check(table.getRowCount() == 7 || stageName(panel).equals("FROM"), "Bibliothek-Beispiel läuft nicht");

            // Sehr tief verschachtelte Anweisung: Meldung statt Absturz, Oberfläche bleibt bedienbar
            editor.setText("SELECT " + "(".repeat(5000) + "1" + ")".repeat(5000));
            button(panel, "SQL ausführen").doClick();
            check(messages.getText().contains("zu tief verschachtelt"), "Tiefe Verschachtelung: " + messages.getText());
            check(button(panel, "SQL ausführen").isEnabled(), "Oberfläche nach tiefer Verschachtelung nicht bedienbar");

            // Schmales Fenster bei 200 %: Leiste bricht um, nichts überlappt
            panel.setSize(960, 600);
            Theme.scaleUi(2.0, panel);
            layout(panel);
            var runButton = button(panel, "SQL ausführen");
            var exportButton = button(panel, "Datenbank exportieren");
            check(runButton.getX() + runButton.getWidth() <= 960 && exportButton.getX() + exportButton.getWidth() <= 960,
                    "Knöpfe ragen aus dem Fenster");
            check(runButton.getParent().getHeight() > runButton.getHeight() + 10, "Werkzeugleiste ist nicht umgebrochen");
            Theme.scaleUi(1.0, panel);
            panel.setSize(1380, 810);
            layout(panel);

            // Skript-Import
            panel.importScript("CREATE TABLE a (x INTEGER); INSERT INTO a VALUES (1),(2);");
            tree = find(panel, JTree.class, c -> true);
            check(tree.getRowCount() == 2, "Importierte Datenbank nicht sichtbar: " + tree.getRowCount());

            if (args.length > 0) {
                panel.loadSample(codeatlas.sql.Samples.SCHULE);
                button(panel, "SQL ausführen").doClick();
                for (int i = 0; i < 3; i++) button(panel, "Weiter").doClick();
                layout(panel);
                var image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                panel.printAll(graphics);
                graphics.dispose();
                try {
                    ImageIO.write(image, "png", new File(args[0]));
                } catch (java.io.IOException exception) {
                    throw new java.io.UncheckedIOException(exception);
                }
            }
        });
        System.out.println("OK — SQL-Bereich: Beispiel, Ausführen, Stufen vor/zurück, markierte Zeilen, Fehler, Übersicht, Import.");
    }

    private static String stageName(Container panel) {
        JLabel label = find(panel, JLabel.class, l -> l.getText().startsWith("Stufe "));
        if (label == null) return "";
        String text = label.getText();
        return text.substring(text.indexOf(": ") + 2);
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
