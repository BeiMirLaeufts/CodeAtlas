package codeatlas.school;

import codeatlas.school.online.ClassAccess;
import codeatlas.school.online.TeacherSetup;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.BiConsumer;

/**
 * Erster Schritt beim Einrichten einer Online-Klasse: Speicherort wählen (Schulserver per WebDAV, gemeinsamer Ordner
 * oder GitHub) mit kurzer, ehrlicher Datenschutz-Erklärung. GitHub führt weiter in den {@link OnlineWizard}; Ordner und
 * WebDAV werden direkt hier eingerichtet.
 */
final class StorageSetup extends JPanel {
    static final String EXPLAIN = "Wo sollen Konten, Aufgaben und Abgaben der Klasse liegen?\n\n"
            + "• WebDAV / Schulserver (empfohlen): z. B. die Nextcloud Ihrer Schule oder des Schulträgers bzw. "
            + "Logineo NRW, sofern dort WebDAV freigeschaltet ist. Die Daten bleiben bei einem Dienst, den Ihre Schule "
            + "ohnehin nutzt. Anmeldung mit einem App-Passwort (nicht dem Hauptpasswort).\n"
            + "• Gemeinsamer Ordner: ein Netzlaufwerk im Schulnetz oder ein mit der Schul-Cloud synchronisierter Ordner, "
            + "auf den alle Rechner der Klasse zugreifen.\n"
            + "• GitHub: Ein US-Anbieter. Für personenbezogene Daten von Schülerinnen und Schülern ist das an Schulen in "
            + "der Regel nur mit Freigabe durch Schulleitung/Datenschutzbeauftragte zulässig. Für Tests und Kurse ohne "
            + "echte Namen geeignet.\n\n"
            + "In allen Fällen speichert CodeAtlas keine Klarnamen lesbar: Namen und Abgaben sind verschlüsselt, sichtbar "
            + "sind nur die Benutzerkennungen (Pseudonyme wie s07). Bitte stimmen Sie den Einsatz mit Ihrer bzw. Ihrem "
            + "schulischen Datenschutzbeauftragten ab (siehe docs/DATENSCHUTZ.md). Das ist keine Rechtsberatung.";

    final JRadioButton webdav = Ui.radio("WebDAV / Schulserver (empfohlen)");
    final JRadioButton folder = Ui.radio("Gemeinsamer Ordner (Netzlaufwerk, Sync-Ordner)");
    final JRadioButton github = Ui.radio("GitHub (US-Anbieter, nur mit Freigabe)");
    final JTextField url = Ui.field(28);
    final JTextField davUser = Ui.field(16);
    final javax.swing.JPasswordField appPassword = Ui.password(16);
    final JTextField path = Ui.field(24);
    final JButton browse = Ui.button("Ordner wählen …");
    final JTextField className = Ui.field(16);
    final javax.swing.JPasswordField password = Ui.password(16);
    final javax.swing.JPasswordField repeat = Ui.password(16);
    final JButton setup = Ui.primary("Klasse einrichten");
    final JButton saveKey = Ui.button("Schlüsseldatei sichern …");
    final JButton copy = Ui.button("Klassencode kopieren");
    final JButton finish = Ui.primary("Fertig");
    final JButton cancel = Ui.button("Abbrechen");
    final JTextArea result = Ui.note("");
    final JTextArea classCode = Ui.area(3, false);
    final Async.Busy busy = new Async.Busy();
    private final JPanel davFields = Ui.page();
    private final JPanel folderFields = Ui.page();
    private final JPanel common = Ui.page();
    private final BiConsumer<ClassAccess, char[]> finished;
    private final Runnable openGitHub;
    private ClassAccess access;
    private char[] teacherPassword;

    StorageSetup(BiConsumer<ClassAccess, char[]> finished, Runnable openGitHub, Runnable cancelled) {
        super(new BorderLayout(0, 6));
        this.finished = finished;
        this.openGitHub = openGitHub;
        setBackground(Ui.PANEL);
        setBorder(Ui.padding(10, 16, 10));
        add(Ui.label("Klasse online einrichten: Speicherort", 16, true, Ui.TEXT), BorderLayout.NORTH);
        var page = Ui.page();
        page.add(left(Ui.note(EXPLAIN)));
        var group = new javax.swing.ButtonGroup();
        for (JRadioButton radio : new JRadioButton[]{webdav, folder, github}) {
            group.add(radio);
            page.add(left(radio));
            radio.addActionListener(event -> kindChanged());
        }
        webdav.setSelected(true);
        page.add(Box.createVerticalStrut(6));
        davFields.add(left(Ui.label("WebDAV-Adresse des Klassenordners (https://…)", 12, false, Ui.MUTED)));
        davFields.add(left(url));
        davFields.add(left(Ui.note("Nextcloud: Dateien → Einstellungen (unten links) → WebDAV-Adresse, dann den Ordnernamen "
                + "anhängen, z. B. …/remote.php/dav/files/NAME/CodeAtlas-10a/. Ordner vorher anlegen. App-Passwort: "
                + "Persönliche Einstellungen → Sicherheit → Neues App-Passwort.")));
        davFields.add(left(Ui.label("Benutzername", 12, false, Ui.MUTED)));
        davFields.add(left(davUser));
        davFields.add(left(Ui.label("App-Passwort (steht im Klassencode, für die Klasse ein eigenes anlegen)", 12, false, Ui.MUTED)));
        davFields.add(left(appPassword));
        page.add(left(davFields));
        folderFields.add(left(Ui.label("Ordner, den alle Rechner der Klasse erreichen", 12, false, Ui.MUTED)));
        var row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.add(path);
        row.add(Box.createHorizontalStrut(6));
        row.add(browse);
        folderFields.add(left(row));
        page.add(left(folderFields));
        common.add(left(Ui.label("Name der Klasse (ohne Personennamen), z. B. Informatik Q1", 12, false, Ui.MUTED)));
        common.add(left(className));
        common.add(left(Ui.label("Lehrkraft-Passwort (mindestens 8 Zeichen) und Wiederholung", 12, false, Ui.MUTED)));
        common.add(left(password));
        common.add(left(repeat));
        common.add(Box.createVerticalStrut(6));
        common.add(left(setup));
        common.add(left(result));
        common.add(left(Ui.label("Klassencode für die Klasse", 12, false, Ui.MUTED)));
        common.add(left(Ui.scroll(classCode)));
        var after = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        after.setOpaque(false);
        after.add(copy);
        after.add(saveKey);
        common.add(left(after));
        page.add(left(common));
        add(Ui.scroll(page), BorderLayout.CENTER);
        var south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(busy, BorderLayout.NORTH);
        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(finish);
        south.add(buttons, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        browse.addActionListener(event -> {
            var chooser = new javax.swing.JFileChooser();
            chooser.setFileSelectionMode(javax.swing.JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == javax.swing.JFileChooser.APPROVE_OPTION) path.setText(chooser.getSelectedFile().toString());
        });
        setup.addActionListener(event -> setUp());
        copy.addActionListener(event -> {
            try {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(classCode.getText()), null);
                busy.ok("Klassencode in die Zwischenablage kopiert.");
            } catch (IllegalStateException | java.awt.HeadlessException exception) {
                busy.error("Zwischenablage nicht erreichbar. Code markieren und mit Strg+C kopieren.");
            }
        });
        saveKey.addActionListener(event -> {
            if (access == null) return;
            Path target = Ui.choose(this, true, "Schlüsseldatei (*.json)", "codeatlas-schluessel-" + access.repo() + ".json", false, "json");
            if (target == null) return;
            try {
                TeacherSetup.exportKeyFile(access, target);
                busy.ok("Schlüsseldatei gespeichert. Sicher aufbewahren, nicht bei den Schülern.");
            } catch (java.io.IOException | RuntimeException exception) {
                busy.error(String.valueOf(exception.getMessage()));
            }
        });
        finish.addActionListener(event -> {
            if (github.isSelected()) {
                openGitHub.run();
            } else if (access != null) {
                finished.accept(access, teacherPassword);
            }
        });
        cancel.addActionListener(event -> cancelled.run());
        kindChanged();
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    private void kindChanged() {
        davFields.setVisible(webdav.isSelected());
        folderFields.setVisible(folder.isSelected());
        common.setVisible(!github.isSelected());
        finish.setText(github.isSelected() ? "Weiter zu GitHub …" : "Fertig");
        finish.setEnabled(github.isSelected() || access != null);
        revalidate();
        repaint();
    }

    /** Zugang aus den Eingaben (noch ohne Fingerprint); wirft IllegalArgumentException mit deutscher Meldung. */
    ClassAccess target() {
        if (folder.isSelected()) return ClassAccess.folder(path.getText().strip(), ClassAccess.NO_FINGERPRINT);
        return ClassAccess.webdav(url.getText().strip(), davUser.getText().strip(), new String(appPassword.getPassword()),
                ClassAccess.NO_FINGERPRINT);
    }

    void setUp() {
        char[] pw = password.getPassword();
        if (!Arrays.equals(pw, repeat.getPassword())) {
            result.setForeground(Ui.RED);
            result.setText("✘ Die Passwörter stimmen nicht überein.");
            return;
        }
        ClassAccess target;
        try {
            target = target();
        } catch (IllegalArgumentException exception) {
            result.setForeground(Ui.RED);
            result.setText("✘ " + exception.getMessage());
            return;
        }
        String klasse = className.getText();
        setup.setEnabled(false);
        busy.onCancel = () -> setup.setEnabled(true);
        busy.run("Speicherort wird geprüft und eingerichtet …", () -> TeacherSetup.initialize(target, klasse, new String(pw)), created -> {
            access = created;
            teacherPassword = pw;
            result.setForeground(Ui.GREEN);
            result.setText("✔ Eingerichtet (" + created.describe() + "). Geben Sie den Klassencode nur an die Klasse weiter"
                    + (created.kind() == ClassAccess.Kind.WEBDAV ? " – er enthält das App-Passwort." : "."));
            classCode.setText(created.encode());
            for (JComponent field : new JComponent[]{webdav, folder, github, url, davUser, appPassword, path, browse}) field.setEnabled(false);
            kindChanged();
        }, error -> {
            setup.setEnabled(true);
            result.setForeground(Ui.RED);
            result.setText("✘ " + Async.explain(error));
        });
    }

    ClassAccess access() {
        return access;
    }

    /** Öffnet die Auswahl als Dialog; {@code done} erhält Zugang und Lehrkraft-Passwort (zum Anmelden). */
    static void open(java.awt.Component parent, BiConsumer<ClassAccess, char[]> done) {
        var dialog = Ui.dialog(parent, "Klasse online einrichten", 640, 720);
        dialog.setLayout(new BorderLayout());
        var panel = new StorageSetup((access, pw) -> {
            dialog.dispose();
            done.accept(access, pw);
        }, () -> {
            dialog.dispose();
            OnlineWizard.open(parent, done);
        }, dialog::dispose);
        dialog.add(panel, BorderLayout.CENTER);
        codeatlas.ui.Look.adopt(panel);
        dialog.setVisible(true);
    }
}
