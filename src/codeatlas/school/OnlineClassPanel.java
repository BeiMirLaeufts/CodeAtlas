package codeatlas.school;

import codeatlas.school.online.Accounts;
import codeatlas.school.online.ClassAccess;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reiter "Klasse" der Lehrkraft: Schülerkonten anlegen, importieren, zurücksetzen, sperren, löschen, Zugangsblätter. */
final class OnlineClassPanel extends JPanel {
    private final Accounts accounts;
    private final ClassAccess access;
    private final Async.Busy busy;
    private final List<Accounts.Info> infos = new ArrayList<>();
    private final Model model = new Model();
    final JTable table = new JTable(model);
    private final JLabel count = Ui.label(" ", 12, false, Ui.MUTED);
    final JButton create = Ui.primary("Konto anlegen …");
    final JButton importList = Ui.button("Liste importieren …");
    final JButton reset = Ui.button("Passwort zurücksetzen");
    final JButton lock = Ui.button("Sperren / Entsperren");
    final JButton delete = Ui.button("Löschen …");
    final JButton refresh = Ui.button("Aktualisieren");
    final JButton archive = Ui.button("Klasse archivieren und löschen …");
    /** Zuletzt angelegte Konten samt Startpasswort (nur für Abnahmetests lesbar, die Oberfläche zeigt sie nur im Dialog). */
    private List<Accounts.Created> lastShown = List.of();

    OnlineClassPanel(Accounts accounts, ClassAccess access, Async.Busy busy) {
        super(new BorderLayout(0, 8));
        this.accounts = accounts;
        this.access = access;
        this.busy = busy;
        setBackground(Ui.PANEL);
        setBorder(Ui.padding(8, 12, 8));
        var top = Ui.page();
        var note = Ui.note("Hier legen Sie die Konten Ihrer Schülerinnen und Schüler an. Jedes Konto bekommt ein Startpasswort, "
                + "das nur direkt nach dem Anlegen oder Zurücksetzen angezeigt wird. Danach ist es nicht mehr abrufbar (nur neu setzen).\n"
                + "Datenschutz: Als Benutzername ein Pseudonym wählen (z. B. s07), keinen Klarnamen. Der Name wird nur "
                + "verschlüsselt gespeichert und ist nur für Sie lesbar. Siehe docs/DATENSCHUTZ.md.");
        note.setAlignmentX(LEFT_ALIGNMENT);
        top.add(note);
        add(top, BorderLayout.NORTH);

        table.setBackground(Ui.SURFACE);
        table.setForeground(Ui.TEXT);
        table.setGridColor(Ui.EDGE);
        table.setSelectionBackground(Ui.EDGE);
        table.setSelectionForeground(Ui.TEXT);
        table.setRowHeight(Look.px(24));
        table.getTableHeader().setBackground(Ui.PANEL);
        table.getTableHeader().setForeground(Ui.MUTED);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        var scroll = Ui.scroll(table);
        scroll.getViewport().setBackground(Ui.SURFACE);
        scroll.setPreferredSize(new java.awt.Dimension(Look.px(300), Look.px(160)));
        add(scroll, BorderLayout.CENTER);

        var south = Ui.page();
        count.setAlignmentX(LEFT_ALIGNMENT);
        south.add(count);
        south.add(Box.createVerticalStrut(4));
        var buttons = new JPanel(new GridLayout(4, 2, 6, 6));
        buttons.setOpaque(false);
        for (JButton button : List.of(create, importList, reset, lock, delete, refresh, archive)) buttons.add(button);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        south.add(buttons);
        add(south, BorderLayout.SOUTH);

        create.addActionListener(event -> askCreate());
        importList.addActionListener(event -> askImport());
        reset.addActionListener(event -> {
            Accounts.Info info = selected();
            if (info != null) resetPassword(info.user());
        });
        lock.addActionListener(event -> {
            Accounts.Info info = selected();
            if (info != null) setDisabled(info.user(), !info.disabled());
        });
        delete.addActionListener(event -> askDelete());
        refresh.addActionListener(event -> refresh());
        archive.addActionListener(event -> askArchive());
    }

    /** Kleine Hilfe für Pixelgrößen (skaliert). */
    private static final class Look {
        static int px(int value) {
            return codeatlas.ui.Look.scaled(value);
        }
    }

    // ---- Tabelle ----

    private final class Model extends AbstractTableModel {
        private final String[] columns = {"Name", "Benutzer", "Status"};

        @Override
        public int getRowCount() {
            return infos.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Accounts.Info info = infos.get(row);
            return switch (column) {
                case 0 -> info.displayName();
                case 1 -> info.user();
                default -> status(info);
            };
        }
    }

    static String status(Accounts.Info info) {
        if (!info.valid()) return "⚠ ungültig (Signatur)";
        if (info.disabled()) return "gesperrt";
        if (info.mustChangePassword()) return "Startpasswort";
        return "aktiv";
    }

    Accounts.Info selected() {
        int row = table.getSelectedRow();
        return row >= 0 && row < infos.size() ? infos.get(row) : null;
    }

    List<Accounts.Info> infos() {
        return infos;
    }

    void select(String user) {
        for (int i = 0; i < infos.size(); i++) if (infos.get(i).user().equals(user)) table.setRowSelectionInterval(i, i);
    }

    /** Konten, die zuletzt im Zugangsblatt-Dialog gezeigt wurden (für Abnahmetests). */
    List<Accounts.Created> lastShown() {
        return lastShown;
    }

    // ---- Aktionen ----

    void refresh() {
        refresh(null);
    }

    void refresh(Runnable then) {
        busy.run("Klassenliste wird geladen …", accounts::list, list -> {
            String keep = selected() == null ? null : selected().user();
            infos.clear();
            infos.addAll(list);
            model.fireTableDataChanged();
            if (keep != null) select(keep);
            long open = list.stream().filter(Accounts.Info::mustChangePassword).count();
            count.setText(list.size() + (list.size() == 1 ? " Konto" : " Konten")
                    + (open > 0 ? " · " + open + " noch mit Startpasswort" : ""));
            if (then != null) then.run();
        });
    }

    private void askCreate() {
        var name = Ui.field(20);
        var user = Ui.field(20);
        var password = Ui.field(20);
        var form = Ui.page();
        form.setBorder(Ui.padding(4, 4, 4));
        form.add(left(Ui.label("Name (wird nur verschlüsselt gespeichert)", 12, false, Ui.MUTED)));
        form.add(left(name));
        form.add(left(Ui.label("Benutzername, Pseudonym (leer: s01, s02 …; keinen Klarnamen)", 12, false, Ui.MUTED)));
        form.add(left(user));
        form.add(left(Ui.label("Startpasswort (leer: wird erzeugt, mindestens 8 Zeichen)", 12, false, Ui.MUTED)));
        form.add(left(password));
        codeatlas.ui.Look.adopt(form);
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        int choice = JOptionPane.showConfirmDialog(this, form, "Konto anlegen", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) create(name.getText(), user.getText(), password.getText());
    }

    private static javax.swing.JComponent left(javax.swing.JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    /** Legt ein Konto an und zeigt danach das Zugangsblatt (einmalig mit Startpasswort). */
    void create(String name, String user, String startPassword) {
        busy.run("Konto wird angelegt …", () -> accounts.create(name, user.isBlank() ? null : user.strip(),
                startPassword.isEmpty() ? null : startPassword), created -> {
            showSheets(List.of(created));
            refresh(() -> busy.ok("Konto \"" + created.user() + "\" angelegt. Das Startpasswort war nur im Zugangsblatt sichtbar."));
        });
    }

    void resetPassword(String user) {
        if (!java.awt.GraphicsEnvironment.isHeadless() && JOptionPane.showConfirmDialog(this,
                "Für \"" + user + "\" ein neues Startpasswort erzeugen? Das alte Passwort gilt dann nicht mehr.",
                "Passwort zurücksetzen", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        busy.run("Passwort wird zurückgesetzt …", () -> accounts.resetPassword(user), created -> {
            showSheets(List.of(created));
            refresh(() -> busy.ok("Neues Startpasswort für \"" + user + "\" gesetzt (nur im Zugangsblatt sichtbar)."));
        });
    }

    void setDisabled(String user, boolean disabled) {
        busy.run(disabled ? "Konto wird gesperrt …" : "Konto wird entsperrt …", () -> {
            accounts.setDisabled(user, disabled);
            return Boolean.TRUE;
        }, done -> {
            refresh(() -> busy.ok(disabled ? "Konto \"" + user + "\" ist gesperrt." : "Konto \"" + user + "\" ist wieder frei."));
        });
    }

    /** Schuljahresende: alles lokal als ZIP sichern, dann den gemeinsamen Speicher der Klasse leeren. */
    private void askArchive() {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        if (JOptionPane.showConfirmDialog(this, "Alle Abgaben, Rückmeldungen, Noten und die Klassenliste werden als ZIP-Datei "
                        + "auf diesem Rechner gespeichert.\nDanach werden ALLE Daten der Klasse im gemeinsamen Speicher gelöscht; "
                        + "der Klassencode funktioniert nicht mehr.\n\nFortfahren?", "Klasse archivieren und löschen",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        java.nio.file.Path target = Ui.choose(this, true, "ZIP-Archiv (*.zip)", "codeatlas-archiv.zip", false, "zip");
        if (target == null) return;
        String typed = JOptionPane.showInputDialog(this, "Zur Bestätigung LÖSCHEN eingeben:", "Klasse löschen", JOptionPane.WARNING_MESSAGE);
        if (typed == null || !typed.strip().equals("LÖSCHEN")) return;
        busy.run("Klasse wird archiviert und gelöscht …", () -> codeatlas.school.online.ClassArchive.archiveAndDelete(accounts, target), result -> {
            infos.clear();
            model.fireTableDataChanged();
            Ui.info(this, "Klasse gelöscht", "Archiv gespeichert: " + result.archive() + "\n" + result.submissions() + " Abgaben exportiert, "
                    + result.deletedFiles() + " Dateien im Speicher gelöscht.\n"
                    + (access.kind() == ClassAccess.Kind.GITHUB ? "Wichtig: Die Git-Historie enthält ältere Stände. Bitte das "
                    + "Repository zusätzlich in GitHub löschen (Settings → Delete this repository).\n" : "")
                    + "Das Archiv enthält personenbezogene Daten: sicher aufbewahren und nach Ablauf der Fristen löschen.\n"
                    + "Bitte jetzt abmelden.");
        });
    }

    private void askDelete() {
        Accounts.Info info = selected();
        if (info == null) return;
        if (!java.awt.GraphicsEnvironment.isHeadless() && JOptionPane.showConfirmDialog(this,
                "Konto \"" + info.displayName() + "\" (" + info.user() + ") löschen?\nAbgaben und Rückmeldungen bleiben im "
                        + "Klassenordner erhalten, die Person kann sich aber nicht mehr anmelden.",
                "Konto löschen", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        delete(info.user());
    }

    void delete(String user) {
        busy.run("Konto wird gelöscht …", () -> {
            accounts.delete(user);
            return Boolean.TRUE;
        }, done -> {
            refresh(() -> busy.ok("Konto \"" + user + "\" wurde gelöscht."));
        });
    }

    // ---- Import ----

    /** Eine Zeile der Importvorschau. */
    record PreviewRow(int line, String name, String user, boolean ownPassword, String problem) {}

    private static final String USER_PATTERN = "[a-z0-9][a-z0-9._-]{1,31}";

    /** Zeigt vorab, was der Import täte (ohne Netzwerk): Benutzername-Vorschlag und Fehler je Zeile. */
    static List<PreviewRow> preview(String text, Set<String> existing) {
        var taken = new HashSet<>(existing);
        var rows = new ArrayList<PreviewRow>();
        int lineNo = 0;
        for (String raw : text.replace("﻿", "").split("\\R")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("[;\t]", -1);
            if (lineNo == 1 && parts[0].strip().matches("(?i)name|anzeigename|sch(ü|ue)ler(in)?")) continue;
            String name = parts[0].strip();
            String user = parts.length > 1 ? parts[1].strip().toLowerCase(java.util.Locale.ROOT) : "";
            String password = parts.length > 2 ? parts[2].strip() : "";
            String problem = "";
            if (name.isEmpty() || name.length() > 80) {
                problem = "Name fehlt oder ist zu lang";
            } else {
                if (user.isEmpty()) user = Accounts.suggestUser(name, taken);
                if (!user.matches(USER_PATTERN) || user.equals(Accounts.TEACHER_USER)) {
                    problem = "Benutzername \"" + user + "\" ungültig (a-z, 0-9, . _ -, 2 bis 32 Zeichen)";
                } else if (taken.contains(user)) {
                    problem = "Benutzername \"" + user + "\" ist schon vergeben";
                } else if (!password.isEmpty() && password.length() < 8) {
                    problem = "Startpasswort zu kurz (mindestens 8 Zeichen)";
                }
            }
            if (problem.isEmpty()) taken.add(user);
            rows.add(new PreviewRow(lineNo, name, user, !password.isEmpty(), problem));
        }
        return rows;
    }

    /** Liest eine Textdatei (UTF-8, sonst Windows-Zeichensatz, wie Excel sie schreibt). */
    static String readText(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException exception) {
            return new String(bytes, java.nio.charset.Charset.forName("windows-1252"));
        }
    }

    private void askImport() {
        var text = Ui.code(8);
        text.setLineWrap(false);
        var summary = Ui.label(" ", 12, false, Ui.MUTED);
        var previewText = Ui.area(8, false);
        var load = Ui.button("Aus Datei laden …");
        var paste = Ui.button("Aus Zwischenablage einfügen");
        Runnable update = () -> {
            var rows = preview(text.getText(), taken());
            long good = rows.stream().filter(row -> row.problem().isEmpty()).count();
            var out = new StringBuilder();
            for (PreviewRow row : rows) {
                out.append(row.problem().isEmpty() ? "✔ " : "✘ ").append("Zeile ").append(row.line()).append(": ")
                        .append(row.name()).append(" → ").append(row.user()).append(row.ownPassword() ? " (eigenes Startpasswort)" : "")
                        .append(row.problem().isEmpty() ? "" : "\n      " + row.problem()).append('\n');
            }
            previewText.setText(out.toString());
            previewText.setCaretPosition(0);
            summary.setText(good + " Konten werden angelegt" + (rows.size() > good ? ", " + (rows.size() - good) + " Zeilen werden übersprungen" : ""));
            summary.setForeground(rows.size() > good ? Ui.GOLD : Ui.MUTED);
        };
        text.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                update.run();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                update.run();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                update.run();
            }
        });
        load.addActionListener(event -> {
            Path file = Ui.choose(this, false, "Klassenliste (*.csv, *.txt)", null, false, "csv", "txt");
            if (file == null) return;
            try {
                text.setText(readText(file));
            } catch (IOException exception) {
                busy.error("Die Datei ist nicht lesbar: " + exception.getMessage());
            }
        });
        paste.addActionListener(event -> {
            try {
                Object data = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                text.setText(String.valueOf(data));
            } catch (Exception exception) {
                busy.error("In der Zwischenablage steht kein Text.");
            }
        });
        var form = Ui.page();
        form.setBorder(Ui.padding(4, 4, 4));
        form.add(left(Ui.note("Eine Zeile je Person: Name[;Benutzername[;Startpasswort]]. Getrennt mit Semikolon oder Tab "
                + "(so speichert Excel eine CSV-Datei). Beispiel: Anna Müller;anna.mueller")));
        var buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 4));
        buttons.setOpaque(false);
        buttons.add(load);
        buttons.add(paste);
        form.add(left(buttons));
        form.add(left(Ui.scroll(text)));
        form.add(Box.createVerticalStrut(6));
        form.add(left(Ui.label("Vorschau", 12, true, Ui.TEXT)));
        form.add(left(summary));
        form.add(left(Ui.scroll(previewText)));
        form.setPreferredSize(new java.awt.Dimension(Math.min(Look.px(520), 900), Math.min(Look.px(520), 700)));
        update.run();
        codeatlas.ui.Look.adopt(form);
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        int choice = JOptionPane.showOptionDialog(this, form, "Klassenliste importieren", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Konten anlegen", "Abbrechen"}, "Konten anlegen");
        if (choice == 0) importText(text.getText());
    }

    private Set<String> taken() {
        var users = new HashSet<String>();
        for (Accounts.Info info : infos) users.add(info.user());
        return users;
    }

    /** Importiert die Liste (im Hintergrund) und zeigt danach die Zugangsblätter und eventuelle Fehlerzeilen. */
    void importText(String text) {
        busy.run("Konten werden angelegt (das dauert ca. eine Sekunde je Konto) …", () -> accounts.importList(text), result -> {
            if (!result.created().isEmpty()) showSheets(result.created());
            refresh(() -> {
                if (!result.problems().isEmpty()) {
                    busy.error(result.created().size() + " Konten angelegt, " + result.problems().size() + " Zeilen übersprungen:\n"
                            + String.join("\n", result.problems()));
                } else {
                    busy.ok(result.created().size() + " Konten angelegt.");
                }
            });
        });
    }

    // ---- Zugangsblätter ----

    /** Zeigt Startpasswörter einmalig; sie werden nirgends gespeichert und sind danach nicht mehr abrufbar. */
    void showSheets(List<Accounts.Created> created) {
        lastShown = List.copyOf(created);
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        OnlineSheets.show(this, created, access);
        lastShown = List.of();
    }
}
