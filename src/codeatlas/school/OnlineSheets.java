package codeatlas.school;

import codeatlas.school.online.Accounts;
import codeatlas.school.online.ClassAccess;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.datatransfer.StringSelection;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Zugangsblätter mit Startpasswörtern: einmalig anzeigen, kopieren, als Text/CSV speichern, drucken. */
final class OnlineSheets {
    private OnlineSheets() {}

    static final String WARNING = "WICHTIG: Die Startpasswörter werden nur jetzt angezeigt. Sie werden nirgends gespeichert "
            + "und sind nach dem Schließen dieses Fensters nicht mehr abrufbar. Sichern oder drucken Sie sie jetzt. "
            + "Falls ein Passwort verloren geht, setzen Sie es unter \"Klasse\" neu. "
            + "Die Blätter enthalten auch den Klassencode: bewahren Sie sie sicher auf und geben Sie sie nur an die Person selbst.";

    static void show(java.awt.Component parent, List<Accounts.Created> created, ClassAccess access) {
        var dialog = Ui.dialog(parent, "Zugangsdaten (nur jetzt sichtbar)", 620, 560);
        dialog.setLayout(new BorderLayout(0, 8));
        var root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Ui.PANEL);
        root.setBorder(Ui.padding(10, 14, 10));
        var warning = Ui.note(WARNING);
        warning.setForeground(Ui.GOLD);
        root.add(warning, BorderLayout.NORTH);
        var area = Ui.code(12);
        area.setText(Accounts.accessSheet(created, access));
        area.setEditable(false);
        area.setCaretPosition(0);
        root.add(Ui.scroll(area), BorderLayout.CENTER);
        var status = Ui.note(" ");
        var buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.setOpaque(false);
        var copy = Ui.button("In Zwischenablage");
        var text = Ui.button("Als Text speichern …");
        var csv = Ui.button("Als CSV speichern …");
        var print = Ui.button("Drucken …");
        var close = Ui.primary("Schließen");
        for (JButton button : List.of(copy, text, csv, print, close)) buttons.add(button);
        var south = new JPanel(new BorderLayout(0, 4));
        south.setOpaque(false);
        south.add(buttons, BorderLayout.CENTER);
        south.add(status, BorderLayout.SOUTH);
        root.add(south, BorderLayout.SOUTH);
        dialog.add(root, BorderLayout.CENTER);
        dialog.getRootPane().setDefaultButton(close);

        copy.addActionListener(event -> {
            try {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(area.getText()), null);
                status.setText("In die Zwischenablage kopiert. Fügen Sie sie nur an einen sicheren Ort ein.");
            } catch (IllegalStateException exception) {
                status.setText("Die Zwischenablage ist nicht erreichbar.");
            }
        });
        text.addActionListener(event -> {
            Path file = Ui.choose(dialog, true, "Textdatei (*.txt)", "zugangsdaten.txt", false, "txt");
            if (file != null) status.setText(save(file, area.getText()));
        });
        csv.addActionListener(event -> {
            Path file = Ui.choose(dialog, true, "CSV-Datei (*.csv)", "zugangsdaten.csv", false, "csv");
            if (file != null) status.setText(save(file, Accounts.accessSheetCsv(created, access)));
        });
        print.addActionListener(event -> {
            var sections = new ArrayList<String>();
            for (Accounts.Created one : created) sections.add(Accounts.accessSheet(List.of(one), access));
            try {
                status.setText(print(sections, "CodeAtlas Zugangsdaten") ? "Druckauftrag gesendet." : "Drucken abgebrochen.");
            } catch (PrinterException exception) {
                status.setText("Drucken fehlgeschlagen: " + exception.getMessage());
            }
        });
        close.addActionListener(event -> dialog.dispose());
        codeatlas.ui.Look.adopt(root);
        dialog.setVisible(true);
    }

    private static String save(Path file, String content) {
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
            return "Gespeichert: " + file.getFileName() + ". Bewahren Sie die Datei sicher auf und löschen Sie sie nach dem Austeilen.";
        } catch (IOException exception) {
            return "Speichern fehlgeschlagen: " + exception.getMessage();
        }
    }

    // ---- Drucken: je Person ein Abschnitt, Abschnitte werden nicht über Seiten zerrissen ----

    /** Teilt Abschnitte auf Seiten auf; {@code linesPerPage} Zeilen, {@code columns} Zeichen je Zeile. */
    static List<List<String>> paginate(List<String> sections, int linesPerPage, int columns) {
        var pages = new ArrayList<List<String>>();
        var page = new ArrayList<String>();
        for (String section : sections) {
            var lines = new ArrayList<String>();
            for (String raw : section.stripTrailing().split("\\R")) {
                String line = raw;
                do {
                    int cut = Math.min(columns, line.length());
                    lines.add(line.substring(0, cut));
                    line = line.substring(cut);
                } while (!line.isEmpty());
            }
            lines.add("");
            if (!page.isEmpty() && page.size() + lines.size() > linesPerPage) {
                pages.add(page);
                page = new ArrayList<>();
            }
            page.addAll(lines);
        }
        if (!page.isEmpty()) pages.add(page);
        return pages;
    }

    static boolean print(List<String> sections, String jobName) throws PrinterException {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName(jobName);
        var pages = new ArrayList<List<String>>();
        job.setPrintable(new Printable() {
            @Override
            public int print(Graphics graphics, PageFormat format, int index) {
                Graphics2D g = (Graphics2D) graphics;
                Font font = new Font(Font.MONOSPACED, Font.PLAIN, 9);
                g.setFont(font);
                var metrics = g.getFontMetrics();
                if (pages.isEmpty()) {
                    int columns = Math.max(20, (int) (format.getImageableWidth() / Math.max(1, metrics.charWidth('M'))));
                    int lines = Math.max(10, (int) (format.getImageableHeight() / metrics.getHeight()));
                    pages.addAll(paginate(sections, lines, columns));
                }
                if (index >= pages.size()) return NO_SUCH_PAGE;
                g.translate(format.getImageableX(), format.getImageableY());
                int y = metrics.getAscent();
                for (String line : pages.get(index)) {
                    g.drawString(line, 0, y);
                    y += metrics.getHeight();
                }
                return PAGE_EXISTS;
            }
        });
        if (!job.printDialog()) return false;
        job.print();
        return true;
    }
}
