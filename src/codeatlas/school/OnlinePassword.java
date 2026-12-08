package codeatlas.school;

import codeatlas.school.online.Session;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.util.Arrays;

/** Passwort ändern: Pflicht beim ersten Anmelden (altes Passwort ist bekannt) oder freiwillig mit Abfrage des alten. */
final class OnlinePassword extends JPanel {
    final javax.swing.JPasswordField old = Ui.password(16);
    final javax.swing.JPasswordField first = Ui.password(16);
    final javax.swing.JPasswordField second = Ui.password(16);
    final JCheckBox show = Ui.check("Passwörter anzeigen");
    final JButton change = Ui.primary("Passwort ändern");
    final JButton cancel;
    final Async.Busy busy = new Async.Busy();
    private final Session session;
    private final char[] known;
    private final Runnable done;

    /**
     * @param known das gerade eingegebene alte Passwort (Pflichtwechsel) oder null, dann wird danach gefragt
     * @param cancelText Text des Abbrechen-Knopfs ("Abmelden" bei Pflicht, sonst "Abbrechen")
     */
    OnlinePassword(Session session, char[] known, boolean mandatory, String cancelText, Runnable done, Runnable cancelled) {
        super(new BorderLayout());
        this.session = session;
        this.known = known;
        this.done = done;
        this.cancel = Ui.button(cancelText);
        setBackground(Ui.PANEL);
        var form = Ui.column();
        form.setBorder(Ui.padding(10, 16, 10));
        form.add(left(Ui.label(mandatory ? "Eigenes Passwort wählen" : "Passwort ändern", 16, true, Ui.TEXT)));
        form.add(Box.createVerticalStrut(4));
        form.add(left(Ui.note(mandatory
                ? "Das Startpasswort gilt nur für die erste Anmeldung. Wähle jetzt ein eigenes Passwort mit mindestens "
                + codeatlas.school.online.Security.MIN_PASSWORD + " Zeichen, das nur du kennst. Es kann nicht angezeigt, "
                + "sondern nur von der Lehrkraft zurückgesetzt werden."
                : "Das neue Passwort muss mindestens " + codeatlas.school.online.Security.MIN_PASSWORD + " Zeichen lang sein.")));
        form.add(Box.createVerticalStrut(8));
        if (known == null) {
            form.add(left(Ui.label("Bisheriges Passwort", 12, false, Ui.MUTED)));
            form.add(left(old));
            form.add(Box.createVerticalStrut(6));
        }
        form.add(left(Ui.label("Neues Passwort", 12, false, Ui.MUTED)));
        form.add(left(first));
        form.add(Box.createVerticalStrut(6));
        form.add(left(Ui.label("Neues Passwort wiederholen", 12, false, Ui.MUTED)));
        form.add(left(second));
        form.add(left(show));
        form.add(Box.createVerticalStrut(8));
        var buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(change);
        buttons.add(cancel);
        form.add(left(buttons));
        form.add(Box.createVerticalStrut(6));
        form.add(left(busy));
        add(form, BorderLayout.NORTH);
        char echo = first.getEchoChar();
        show.addActionListener(event -> {
            for (var field : new javax.swing.JPasswordField[]{old, first, second}) {
                field.setEchoChar(show.isSelected() ? (char) 0 : echo);
            }
        });
        change.addActionListener(event -> submit());
        for (var field : new javax.swing.JPasswordField[]{old, first, second}) field.addActionListener(event -> submit());
        cancel.addActionListener(event -> {
            wipe();
            cancelled.run();
        });
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "abbrechen");
        getActionMap().put("abbrechen", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (busy.busy()) busy.cancelNow();
                else cancel.doClick();
            }
        });
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    private void wipe() {
        if (known != null) Arrays.fill(known, '\0');
        old.setText("");
        first.setText("");
        second.setText("");
    }

    void submit() {
        if (busy.busy()) return;
        String neu = new String(first.getPassword());
        if (!neu.equals(new String(second.getPassword()))) {
            busy.error("Die beiden neuen Passwörter sind nicht gleich.");
            return;
        }
        if (neu.length() < codeatlas.school.online.Security.MIN_PASSWORD) {
            busy.error("Das neue Passwort muss mindestens " + codeatlas.school.online.Security.MIN_PASSWORD + " Zeichen lang sein.");
            return;
        }
        String bisher = known != null ? new String(known) : new String(old.getPassword());
        if (bisher.isEmpty()) {
            busy.error("Bitte das bisherige Passwort eingeben.");
            return;
        }
        change.setEnabled(false);
        busy.onCancel = () -> change.setEnabled(true);
        busy.run("Passwort wird geändert …", () -> {
            session.changePassword(bisher, neu);
            return Boolean.TRUE;
        }, result -> {
            change.setEnabled(true);
            wipe();
            done.run();
        }, error -> change.setEnabled(true));
    }
}
