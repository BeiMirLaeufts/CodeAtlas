package codeatlas.school;

import codeatlas.school.online.ClassAccess;
import codeatlas.school.online.GitHubStore;
import codeatlas.school.online.StoreException;
import codeatlas.school.online.TeacherSetup;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.BiConsumer;

/**
 * Einrichtungsassistent für Lehrkräfte in vier Schritten: 1 GitHub-Zugang (Token), 2 Repository, 3 Passwort und
 * Schlüssel, 4 Klassencode. Alle Netzwerkaufrufe laufen im Hintergrund; nach dem Einrichten in Schritt 3 gibt es kein
 * Zurück mehr (das Repository ist dann fertig).
 */
final class OnlineWizard extends JPanel {
    static final String TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";
    static final String REPO_URL = "https://github.com/new";

    private final CardLayout cards = new CardLayout();
    private final JPanel stack = new JPanel(cards);
    private final JLabel stepLabel = Ui.label("Schritt 1 von 4", 12, true, Ui.MUTED);
    final JButton back = Ui.button("Zurück");
    final JButton next = Ui.primary("Weiter");
    final JButton cancel = Ui.button("Abbrechen");
    final Async.Busy busy = new Async.Busy();
    private final BiConsumer<ClassAccess, char[]> finished;
    private final Runnable cancelled;
    private int step = 1;

    // Schritt 1
    final javax.swing.JPasswordField token = Ui.password(22);
    final JCheckBox showToken = Ui.check("Token anzeigen");
    final JButton checkToken = Ui.button("Token prüfen");
    private final JTextArea tokenResult = Ui.note("");
    private boolean tokenOk;

    // Schritt 2
    final JRadioButton existing = Ui.radio("Ich habe schon ein privates Repository");
    final JRadioButton create = Ui.radio("CodeAtlas soll ein privates Repository anlegen");
    final JTextField owner = Ui.field(14);
    final JTextField repo = Ui.field(14);
    final JButton checkRepo = Ui.button("Prüfen");
    private final JTextArea repoResult = Ui.note("");
    private boolean repoOk;

    // Schritt 3
    final JTextField className = Ui.field(16);
    final javax.swing.JPasswordField password = Ui.password(16);
    final javax.swing.JPasswordField repeat = Ui.password(16);
    final JCheckBox showPassword = Ui.check("Passwort anzeigen");
    final JButton setup = Ui.primary("Klasse jetzt einrichten");
    final JButton saveKey = Ui.button("Schlüsseldatei sichern …");
    private final JTextArea setupResult = Ui.note("");

    // Schritt 4
    final JTextArea classCode = Ui.area(4, false);
    final JButton copy = Ui.primary("Klassencode kopieren");
    final JButton saveText = Ui.button("Als Textdatei speichern …");
    final JButton saveKey2 = Ui.button("Schlüsseldatei sichern …");

    private ClassAccess access;
    private char[] teacherPassword;
    private boolean keySaved;

    OnlineWizard(BiConsumer<ClassAccess, char[]> finished, Runnable cancelled) {
        super(new BorderLayout(0, 6));
        this.finished = finished;
        this.cancelled = cancelled;
        setBackground(Ui.PANEL);
        setBorder(Ui.padding(10, 16, 10));
        var top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(Ui.label("Klasse online einrichten", 16, true, Ui.TEXT), BorderLayout.CENTER);
        top.add(stepLabel, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        stack.setOpaque(false);
        stack.add(step1(), "1");
        stack.add(step2(), "2");
        stack.add(step3(), "3");
        stack.add(step4(), "4");
        var scroll = Ui.scroll(stack);
        scroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);

        var south = new JPanel(new BorderLayout(0, 6));
        south.setOpaque(false);
        south.add(busy, BorderLayout.NORTH);
        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(back);
        buttons.add(next);
        buttons.add(cancel);
        south.add(buttons, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        back.addActionListener(event -> go(step - 1));
        next.addActionListener(event -> forward());
        cancel.addActionListener(event -> abort());
        checkToken.addActionListener(event -> checkToken());
        checkRepo.addActionListener(event -> checkRepository());
        setup.addActionListener(event -> setUp());
        saveKey.addActionListener(event -> exportKey());
        saveKey2.addActionListener(event -> exportKey());
        copy.addActionListener(event -> copyCode());
        saveText.addActionListener(event -> saveCodeText());
        token.addActionListener(event -> checkToken());
        char echo = token.getEchoChar();
        showToken.addActionListener(event -> token.setEchoChar(showToken.isSelected() ? (char) 0 : echo));
        showPassword.addActionListener(event -> {
            password.setEchoChar(showPassword.isSelected() ? (char) 0 : echo);
            repeat.setEchoChar(showPassword.isSelected() ? (char) 0 : echo);
        });
        var group = new javax.swing.ButtonGroup();
        group.add(existing);
        group.add(create);
        existing.setSelected(true);
        existing.addActionListener(event -> modeChanged());
        create.addActionListener(event -> modeChanged());
        for (JTextField field : new JTextField[]{owner, repo}) {
            field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent event) {
                    repoEdited();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent event) {
                    repoEdited();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent event) {
                    repoEdited();
                }
            });
        }
        token.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                tokenEdited();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                tokenEdited();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                tokenEdited();
            }
        });
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "abbrechen");
        getActionMap().put("abbrechen", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (busy.busy()) busy.cancelNow();
                else abort();
            }
        });
        go(1);
    }

    /** Öffnet den Assistenten als Dialog; {@code done} erhält Klassencode-Zugang und Lehrkraft-Passwort (zum Anmelden). */
    static void open(java.awt.Component parent, BiConsumer<ClassAccess, char[]> done) {
        var dialog = Ui.dialog(parent, "Klasse online einrichten", 600, 640);
        dialog.setLayout(new BorderLayout());
        var wizard = new OnlineWizard((access, pw) -> {
            dialog.dispose();
            done.accept(access, pw);
        }, dialog::dispose);
        dialog.add(wizard, BorderLayout.CENTER);
        dialog.getRootPane().setDefaultButton(wizard.next);
        codeatlas.ui.Look.adopt(wizard);
        dialog.setVisible(true);
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    private static JPanel column() {
        var panel = Ui.page();
        panel.setBorder(Ui.padding(4, 2, 4));
        return panel;
    }

    private static JButton link(String text, String url) {
        var button = Ui.button(text);
        button.addActionListener(event -> openBrowser(url));
        return button;
    }

    static void openBrowser(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            }
        } catch (IOException | RuntimeException ignored) {
            // Die Adresse steht im Text zum Abtippen.
        }
    }

    // ---- Schritte ----

    private JComponent step1() {
        var panel = column();
        panel.add(left(Ui.label("1. GitHub-Zugang", 14, true, Ui.TEXT)));
        panel.add(left(Ui.note("Die Klasse speichert Aufgaben und Abgaben in einem privaten Ordner (Repository) bei GitHub. "
                + "Dazu braucht CodeAtlas einen Zugangsschlüssel (Token), der nur für diesen einen Ordner gilt. "
                + "Sie brauchen dafür ein kostenloses GitHub-Konto.")));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.note("""
                So erstellen Sie das Token:
                1. Bei GitHub anmelden, oben rechts auf das Profilbild klicken, Settings, ganz unten Developer settings, Personal access tokens, Fine-grained tokens, Generate new token. (Der Knopf unten öffnet die Seite direkt.)
                2. Name z. B. "CodeAtlas Klasse 10a". Expiration: Ende des Schuljahres.
                3. Repository access: "Only select repositories" und nur den Klassenordner wählen. (Den Ordner legen Sie im nächsten Schritt an oder wählen ihn aus.)
                4. Unter Permissions, Repository permissions: "Contents" auf "Read and write" stellen. Alles andere bleibt aus.
                5. Auf "Generate token" klicken und den angezeigten Wert kopieren. Er wird nur einmal gezeigt.
                6. Hier einfügen.""")));
        panel.add(Box.createVerticalStrut(4));
        panel.add(left(link("GitHub-Seite zum Erstellen öffnen", TOKEN_URL)));
        panel.add(left(Ui.note("Adresse: " + TOKEN_URL)));
        panel.add(Box.createVerticalStrut(8));
        panel.add(left(Ui.label("Token", 12, false, Ui.MUTED)));
        panel.add(left(token));
        panel.add(left(showToken));
        panel.add(Box.createVerticalStrut(4));
        panel.add(left(checkToken));
        panel.add(left(tokenResult));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.note("Wichtig: Das Token wird später Teil des Klassencodes, den die Klasse bekommt. "
                + "Wer den Klassencode hat, kann den Klassenordner lesen und ändern. Geben Sie ihn nur an Ihre Klasse weiter.")));
        return panel;
    }

    private JComponent step2() {
        var panel = column();
        panel.add(left(Ui.label("2. Klassenordner (Repository)", 14, true, Ui.TEXT)));
        panel.add(left(Ui.note("Der Ordner muss privat sein, sonst könnte ihn jeder im Internet sehen. "
                + "Er ist am besten nur für diese Klasse da.")));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(existing));
        panel.add(left(Ui.note("Auf GitHub: Profilbild, Your repositories, New. Name z. B. klasse-10a, Sichtbarkeit \"Private\", "
                + "\"Add a README file\" ankreuzen, Create repository.")));
        panel.add(left(link("GitHub-Seite \"Neues Repository\" öffnen", REPO_URL)));
        panel.add(Box.createVerticalStrut(4));
        panel.add(left(create));
        panel.add(left(Ui.note("Nur mit einem Token, das Repositories anlegen darf. Es entsteht ein privates Repository unter "
                + "Ihrem Konto; das Token wird nicht gespeichert, geht aber in den Klassencode. Besser: Ordner selbst anlegen.")));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.label("Besitzer (Ihr GitHub-Name)", 12, false, Ui.MUTED)));
        panel.add(left(owner));
        panel.add(left(Ui.label("Name des Ordners", 12, false, Ui.MUTED)));
        panel.add(left(repo));
        panel.add(Box.createVerticalStrut(4));
        panel.add(left(checkRepo));
        panel.add(left(repoResult));
        return panel;
    }

    private JComponent step3() {
        var panel = column();
        panel.add(left(Ui.label("3. Passwort und Schlüssel", 14, true, Ui.TEXT)));
        panel.add(left(Ui.note("Abgaben der Klasse werden verschlüsselt. Den Schlüssel dazu erzeugt CodeAtlas jetzt auf diesem Rechner. "
                + "Ihr Lehrkraft-Passwort schützt diesen Schlüssel. Ihr Benutzername ist \"lehrkraft\".")));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.label("Name der Klasse", 12, false, Ui.MUTED)));
        panel.add(left(className));
        panel.add(left(Ui.label("Lehrkraft-Passwort (mindestens "
                + codeatlas.school.online.Security.MIN_PASSWORD + " Zeichen)", 12, false, Ui.MUTED)));
        panel.add(left(password));
        panel.add(left(Ui.label("Passwort wiederholen", 12, false, Ui.MUTED)));
        panel.add(left(repeat));
        panel.add(left(showPassword));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(setup));
        panel.add(left(setupResult));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.note("WICHTIG: Sichern Sie die Schlüsseldatei (z. B. auf einem USB-Stick). Ohne diese Datei und ohne das "
                + "Passwort kann niemand die Abgaben lesen, auch nicht auf einem anderen Rechner. Das Passwort kann nicht "
                + "wiederhergestellt werden.")));
        panel.add(left(saveKey));
        saveKey.setEnabled(false);
        return panel;
    }

    private JComponent step4() {
        var panel = column();
        panel.add(left(Ui.label("4. Klassencode", 14, true, Ui.TEXT)));
        panel.add(left(Ui.note("Die Klasse ist eingerichtet. Mit diesem Klassencode können sich Schülerinnen und Schüler verbinden "
                + "(zusammen mit Benutzername und Startpasswort, die Sie unter \"Klasse\" anlegen).")));
        panel.add(Box.createVerticalStrut(6));
        classCode.setLineWrap(true);
        classCode.setFont(codeatlas.ui.Fonts.mono(java.awt.Font.PLAIN, 12));
        panel.add(left(Ui.scroll(classCode)));
        panel.add(Box.createVerticalStrut(6));
        var row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        row.add(copy);
        row.add(saveText);
        panel.add(left(row));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.note("Weitergeben: Per Zettel, Schul-Messenger oder Beamer nur an Ihre Klasse. Wer den Klassencode hat, "
                + "kann den Klassenordner lesen und verändern (Abgaben bleiben aber verschlüsselt). Geht der Code verloren oder "
                + "gelangt er nach außen, erzeugen Sie bei GitHub ein neues Token.")));
        panel.add(Box.createVerticalStrut(6));
        panel.add(left(Ui.note("Zweiter Rechner: Schlüsseldatei dorthin kopieren und beim Anmelden \"Schlüsseldatei importieren\" wählen.")));
        panel.add(left(saveKey2));
        return panel;
    }

    // ---- Ablauf ----

    private void go(int target) {
        step = Math.max(1, Math.min(4, target));
        cards.show(stack, String.valueOf(step));
        stepLabel.setText("Schritt " + step + " von 4");
        updateButtons();
    }

    int step() {
        return step;
    }

    private void updateButtons() {
        back.setEnabled(step > 1 && step < 4 && access == null);
        next.setText(step == 4 ? "Fertig" : "Weiter");
        next.setEnabled(switch (step) {
            case 1 -> tokenOk || token.getPassword().length > 0;
            case 2 -> repoOk;
            case 3 -> access != null;
            default -> true;
        });
        cancel.setEnabled(step < 4);
    }

    private void forward() {
        if (step == 4) {
            if (!keySaved && !java.awt.GraphicsEnvironment.isHeadless() && javax.swing.JOptionPane.showConfirmDialog(this,
                    "Sie haben die Schlüsseldatei noch nicht gesichert. Ohne sie sind Abgaben auf einem anderen Rechner "
                            + "nicht lesbar. Trotzdem fertig?", "Schlüssel nicht gesichert",
                    javax.swing.JOptionPane.YES_NO_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE)
                    != javax.swing.JOptionPane.YES_OPTION) return;
            char[] pw = teacherPassword;
            teacherPassword = null;
            finished.accept(access, pw);
            return;
        }
        if (step == 1 && !tokenOk) {
            checkToken(); // "Weiter" prüft das Token, wenn das noch nicht geschehen ist
            return;
        }
        go(step + 1);
    }

    private void abort() {
        if (teacherPassword != null) Arrays.fill(teacherPassword, '\0');
        Arrays.fill(token.getPassword(), '\0');
        cancelled.run();
    }

    private String tokenText() {
        return new String(token.getPassword()).strip();
    }

    private void tokenEdited() {
        tokenOk = false;
        repoOk = false;
        updateButtons();
    }

    private void repoEdited() {
        if (suspendRepoListeners) return;
        repoOk = false;
        repoResult.setText("");
        updateButtons();
    }

    private void modeChanged() {
        checkRepo.setText(create.isSelected() ? "Anlegen und prüfen" : "Prüfen");
        repoEdited();
    }

    /** Schritt 1: Wird das Token von GitHub angenommen? (Zugriff auf den Ordner folgt in Schritt 2.) */
    void checkToken() {
        String value = tokenText();
        if (value.isEmpty() || value.chars().anyMatch(c -> c <= ' ' || c > '~')) {
            tokenResult.setForeground(Ui.RED);
            tokenResult.setText("Bitte das Token einfügen (es besteht nur aus Buchstaben, Ziffern und Unterstrichen).");
            return;
        }
        checkToken.setEnabled(false);
        busy.onCancel = () -> checkToken.setEnabled(true);
        busy.run("GitHub wird gefragt …", () -> {
            try {
                new GitHubStore(OnlinePrefs.apiBase, "-", "-", value).exists("x");
            } catch (StoreException exception) {
                if (exception.kind() != StoreException.Kind.NOT_FOUND && exception.kind() != StoreException.Kind.FORBIDDEN) throw exception;
            }
            return Boolean.TRUE;
        }, ok -> {
            checkToken.setEnabled(true);
            tokenOk = true;
            tokenResult.setForeground(Ui.GREEN);
            tokenResult.setText("✔ GitHub akzeptiert das Token. Ob es für Ihren Klassenordner gilt, wird im nächsten Schritt geprüft.");
            updateButtons();
            if (step == 1) next.requestFocusInWindow();
        }, error -> {
            checkToken.setEnabled(true);
            tokenResult.setForeground(Ui.RED);
            tokenResult.setText("✘ " + Async.explain(error));
        });
    }

    /** Schritt 2: Repository prüfen, bei Bedarf vorher anlegen. */
    void checkRepository() {
        String value = tokenText();
        String api = OnlinePrefs.apiBase;
        boolean creating = create.isSelected();
        String name = repo.getText().strip();
        String user = owner.getText().strip();
        if (name.isEmpty() || (!creating && user.isEmpty())) {
            repoResult.setForeground(Ui.RED);
            repoResult.setText(creating ? "Bitte einen Namen für den neuen Ordner eingeben." : "Bitte Besitzer und Namen des Ordners eingeben.");
            return;
        }
        checkRepo.setEnabled(false);
        busy.onCancel = () -> checkRepo.setEnabled(true);
        busy.run(creating ? "Repository wird angelegt …" : "Repository wird geprüft …", () -> {
            String ownerName = user;
            String repoName = name;
            String note = "";
            if (creating) {
                String full = TeacherSetup.createRepo(api, value, name, "CodeAtlas Schulmodus");
                ownerName = full.substring(0, full.indexOf('/'));
                repoName = full.substring(full.indexOf('/') + 1);
                note = "Repository angelegt: " + full + ".\n";
            }
            return new Object[]{ownerName, repoName, note, TeacherSetup.check(api, ownerName, repoName, value)};
        }, result -> {
            checkRepo.setEnabled(true);
            var check = (TeacherSetup.TokenCheck) result[3];
            show(result, check);
        }, error -> {
            checkRepo.setEnabled(true);
            repoResult.setForeground(Ui.RED);
            repoResult.setText("✘ " + Async.explain(error)
                    + (error instanceof StoreException store && store.kind() == StoreException.Kind.NOT_FOUND
                    ? "\nStimmen Besitzer und Name? Gilt das Token für genau diesen Ordner (Schritt 1, Punkt 3)?" : ""));
        });
    }

    private void show(Object[] result, TeacherSetup.TokenCheck check) {
        // Felder setzen, ohne dass die Änderung die Prüfung wieder zurücknimmt
        suspendRepoListeners = true;
        owner.setText((String) result[0]);
        repo.setText((String) result[1]);
        suspendRepoListeners = false;
        var text = new StringBuilder((String) result[2]);
        text.append("✔ Token gehört zum GitHub-Konto \"").append(check.login()).append("\".\n");
        text.append(check.repoPrivate() ? "✔ Der Ordner ist privat.\n" : "✘ Der Ordner ist ÖFFENTLICH. Stellen Sie ihn bei GitHub auf \"privat\" (Settings, General, Danger Zone, Change visibility).\n");
        text.append(check.canWrite() ? "✔ Das Token darf schreiben.\n" : "✘ Das Token darf hier nicht schreiben (Contents: Read and write fehlt).\n");
        if (check.alreadyInitialized()) {
            text.append("✘ Dieser Ordner ist schon als Klasse eingerichtet. Zum Weiterarbeiten melden Sie sich mit dem Klassencode "
                    + "und der Schlüsseldatei an (Anmeldeseite), oder wählen Sie einen anderen Ordner.\n");
        }
        repoOk = check.repoPrivate() && check.canWrite() && !check.alreadyInitialized();
        repoResult.setForeground(repoOk ? Ui.GREEN : Ui.RED);
        repoResult.setText(text.toString().strip());
        updateButtons();
    }

    private boolean suspendRepoListeners;

    /** Schritt 3: Schlüssel erzeugen und Struktur anlegen. */
    void setUp() {
        String pw = new String(password.getPassword());
        if (pw.length() < codeatlas.school.online.Security.MIN_PASSWORD) {
            setupResult.setForeground(Ui.RED);
            setupResult.setText("Das Passwort muss mindestens " + codeatlas.school.online.Security.MIN_PASSWORD + " Zeichen lang sein.");
            return;
        }
        if (!pw.equals(new String(repeat.getPassword()))) {
            setupResult.setForeground(Ui.RED);
            setupResult.setText("Die beiden Passwörter sind nicht gleich.");
            return;
        }
        String api = OnlinePrefs.apiBase;
        String tok = tokenText();
        String user = owner.getText().strip();
        String name = repo.getText().strip();
        String klasse = className.getText().strip().isEmpty() ? "Klasse" : className.getText().strip();
        setup.setEnabled(false);
        busy.onCancel = () -> setup.setEnabled(true);
        busy.run("Klasse wird eingerichtet (kann einige Sekunden dauern) …",
                () -> TeacherSetup.initialize(api, user, name, tok, klasse, pw), created -> {
                    access = created.withApiBase(api);
                    teacherPassword = pw.toCharArray();
                    setupResult.setForeground(Ui.GREEN);
                    setupResult.setText("✔ Die Klasse ist eingerichtet. Sichern Sie jetzt die Schlüsseldatei.");
                    password.setEditable(false);
                    repeat.setEditable(false);
                    className.setEditable(false);
                    classCode.setText(created.encode());
                    saveKey.setEnabled(true);
                    updateButtons();
                }, error -> {
                    setup.setEnabled(true);
                    setupResult.setForeground(Ui.RED);
                    setupResult.setText("✘ " + Async.explain(error));
                });
    }

    private void exportKey() {
        if (access == null) return;
        Path target = Ui.choose(this, true, "Schlüsseldatei (*.json)", "codeatlas-schluessel-" + access.repo() + ".json", false, "json");
        if (target != null) exportKeyTo(target);
    }

    boolean exportKeyTo(Path target) {
        try {
            TeacherSetup.exportKeyFile(access, target);
            keySaved = true;
            busy.ok("Schlüsseldatei gespeichert: " + target.getFileName() + ". Bewahren Sie sie sicher auf, nicht bei den Schülern.");
            return true;
        } catch (IOException | RuntimeException exception) {
            busy.error(String.valueOf(exception.getMessage()));
            return false;
        }
    }

    private void copyCode() {
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(classCode.getText()), null);
            busy.ok("Klassencode in die Zwischenablage kopiert.");
        } catch (IllegalStateException | java.awt.HeadlessException exception) {
            busy.error("Die Zwischenablage ist nicht erreichbar. Markieren Sie den Code und kopieren Sie ihn mit Strg+C.");
        }
    }

    private void saveCodeText() {
        Path target = Ui.choose(this, true, "Textdatei (*.txt)", "klassencode.txt", false, "txt");
        if (target != null) saveCodeTo(target);
    }

    boolean saveCodeTo(Path target) {
        try {
            Files.writeString(target, "CodeAtlas Klassencode (nur an die Klasse weitergeben):\n" + classCode.getText() + "\n",
                    StandardCharsets.UTF_8);
            busy.ok("Gespeichert: " + target.getFileName());
            return true;
        } catch (IOException exception) {
            busy.error("Speichern fehlgeschlagen: " + exception.getMessage());
            return false;
        }
    }

    ClassAccess access() {
        return access;
    }
}
