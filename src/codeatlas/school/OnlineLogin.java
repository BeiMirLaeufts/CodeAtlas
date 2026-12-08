package codeatlas.school;

import codeatlas.school.online.Accounts;
import codeatlas.school.online.ClassAccess;
import codeatlas.school.online.LoginException;
import codeatlas.school.online.Session;
import codeatlas.school.online.TeacherSetup;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Anmeldeseite der Online-Klasse: Klassencode (mit sofortiger Rückmeldung zur Prüfziffer), Benutzername, Passwort.
 * Enter meldet an, Esc bricht eine laufende Anmeldung ab. Das Passwort wird nie gespeichert.
 */
final class OnlineLogin extends JPanel {
    interface Listener {
        /** {@code password} gehört dem Empfänger (für die Pflicht zum Passwortwechsel) und ist danach zu überschreiben. */
        void loggedIn(Session session, ClassAccess access, char[] password);

        void startWizard();
    }

    final JTextField code = Ui.field(18);
    final JTextField user = Ui.field(18);
    final javax.swing.JPasswordField password = Ui.password(18);
    final JCheckBox show = Ui.check("Passwort anzeigen");
    final JCheckBox remember = Ui.check("Angemeldet bleiben");
    final JButton login = Ui.primary("Anmelden");
    final JButton importKey = Ui.button("Schlüsseldatei der Lehrkraft importieren …");
    final JButton wizard = Ui.button("Klasse einrichten (Lehrkraft) …");
    final Async.Busy busy = new Async.Busy();
    private final javax.swing.JTextArea codeHint = Ui.note(" ");
    private final Listener listener;
    private ClassAccess lastAccess;

    OnlineLogin(Listener listener, OnlinePrefs prefs) {
        super(new BorderLayout());
        this.listener = listener;
        setBackground(Ui.PANEL);
        var form = Ui.page();
        form.setBorder(Ui.padding(10, 16, 10));
        form.add(left(Ui.label("Anmelden", 16, true, Ui.TEXT)));
        form.add(Box.createVerticalStrut(4));
        var intro = Ui.note("Schülerinnen und Schüler bekommen Klassencode, Benutzername und Startpasswort von der Lehrkraft. "
                + "Lehrkräfte melden sich mit dem Benutzernamen \"" + Accounts.TEACHER_USER + "\" an.");
        form.add(left(intro));
        form.add(Box.createVerticalStrut(10));
        form.add(left(Ui.label("Klassencode", 12, false, Ui.MUTED)));
        form.add(left(code));
        form.add(left(codeHint));
        form.add(Box.createVerticalStrut(6));
        form.add(left(Ui.label("Benutzername", 12, false, Ui.MUTED)));
        form.add(left(user));
        form.add(Box.createVerticalStrut(6));
        form.add(left(Ui.label("Passwort", 12, false, Ui.MUTED)));
        form.add(left(password));
        form.add(left(show));
        form.add(left(remember));
        form.add(left(Ui.note("Gemerkt wird nur der Benutzername, nie das Passwort.")));
        form.add(Box.createVerticalStrut(8));
        form.add(left(login));
        form.add(Box.createVerticalStrut(6));
        form.add(left(busy));
        importKey.setVisible(false);
        form.add(Box.createVerticalStrut(6));
        form.add(left(importKey));
        form.add(Box.createVerticalStrut(14));
        form.add(left(Ui.note("Du bist Lehrkraft und richtest eine neue Klasse ein?")));
        form.add(left(wizard));
        var scroll = Ui.scroll(form);
        scroll.setBorder(null);
        scroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);

        code.setText(prefs.classCode());
        user.setText(prefs.user());
        remember.setSelected(!prefs.user().isEmpty() || prefs.classCode().isEmpty());
        checkCode();
        code.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                checkCode();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                checkCode();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                checkCode();
            }
        });
        char echo = password.getEchoChar();
        show.addActionListener(event -> password.setEchoChar(show.isSelected() ? (char) 0 : echo));
        for (JTextField field : new JTextField[]{code, user, password}) field.addActionListener(event -> attempt());
        login.addActionListener(event -> attempt());
        wizard.addActionListener(event -> listener.startWizard());
        importKey.addActionListener(event -> importKeyFile());
        busy.onCancel = () -> login.setEnabled(true);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "abbrechen");
        getActionMap().put("abbrechen", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                busy.cancelNow();
            }
        });
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    /** Sofortige Rückmeldung zum Klassencode, ohne Netzwerk. */
    private void checkCode() {
        String text = code.getText();
        if (text.isBlank()) {
            codeHint.setForeground(Ui.MUTED);
            codeHint.setText("Den Code aus der Nachricht oder vom Zettel hier einfügen.");
            lastAccess = null;
            return;
        }
        try {
            lastAccess = ClassAccess.parse(text);
            codeHint.setForeground(Ui.GREEN);
            codeHint.setText("Prüfziffer stimmt – " + lastAccess);
        } catch (IllegalArgumentException exception) {
            lastAccess = null;
            codeHint.setForeground(text.replaceAll("\\s+", "").length() < 12 ? Ui.MUTED : Ui.RED);
            codeHint.setText(exception.getMessage());
        }
    }

    String codeHintText() {
        return codeHint.getText();
    }

    /** Meldet im Hintergrund an. */
    void attempt() {
        if (busy.busy()) return;
        String name = user.getText().strip().toLowerCase(java.util.Locale.ROOT);
        char[] typed = password.getPassword();
        ClassAccess access;
        try {
            access = ClassAccess.parse(code.getText()).withApiBase(OnlinePrefs.apiBase);
        } catch (IllegalArgumentException exception) {
            busy.error(exception.getMessage());
            code.requestFocusInWindow();
            Arrays.fill(typed, '\0');
            return;
        }
        if (name.isEmpty() || typed.length == 0) {
            busy.error(name.isEmpty() ? "Bitte den Benutzernamen eingeben." : "Bitte das Passwort eingeben.");
            (name.isEmpty() ? user : password).requestFocusInWindow();
            Arrays.fill(typed, '\0');
            return;
        }
        String pw = new String(typed);
        Arrays.fill(typed, '\0');
        login.setEnabled(false);
        importKey.setVisible(false);
        boolean started = busy.run("Anmeldung läuft …", () -> Accounts.login(access, name, pw), session -> {
            login.setEnabled(true);
            new OnlinePrefs(true, code.getText().replaceAll("\\s+", ""), remember.isSelected() ? name : "").save();
            password.setText("");
            lastAccess = access;
            listener.loggedIn(session, access, pw.toCharArray());
        }, error -> {
            login.setEnabled(true);
            password.setText("");
            password.requestFocusInWindow();
            if (isMissingKey(error)) offerKeyImport();
        });
        if (!started) login.setEnabled(true);
        lastAccess = access;
    }

    /** Bietet nach "Schlüssel fehlt" den Import der Schlüsseldatei an (Lehrkraft auf einem zweiten Rechner). */
    void offerKeyImport() {
        importKey.setVisible(true);
        revalidate();
    }

    private void importKeyFile() {
        if (lastAccess == null) return;
        Path file = Ui.choose(this, false, "Schlüsseldatei der Lehrkraft (*.json, *.key)", null, false, "json", "key");
        if (file == null) return;
        importKeyFrom(file);
    }

    /** Kopiert die Schlüsseldatei an ihren Platz; danach kann es erneut mit dem Passwort versucht werden. */
    boolean importKeyFrom(Path file) {
        try {
            TeacherSetup.importKeyFile(lastAccess, file);
            busy.ok("Schlüsseldatei übernommen. Bitte jetzt mit dem Lehrkraft-Passwort anmelden.");
            importKey.setVisible(false);
            return true;
        } catch (java.io.IOException | RuntimeException exception) {
            busy.error(String.valueOf(exception.getMessage()));
            return false;
        }
    }

    /** Wird vom Empfänger aufgerufen, wenn die Anmeldung wegen fehlendem Lehrkraft-Schlüssel scheiterte. */
    static boolean isMissingKey(Throwable error) {
        return error instanceof LoginException login && login.reason() == LoginException.Reason.NO_TEACHER_KEY;
    }
}
