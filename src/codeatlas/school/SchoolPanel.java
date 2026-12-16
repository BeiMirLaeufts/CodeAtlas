package codeatlas.school;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import codeatlas.school.online.ClassAccess;
import codeatlas.school.online.Session;

import java.io.IOException;

/**
 * Seitenpanel des Schulmodus. Zeigt zuerst die Profilauswahl (Rolle, Name), danach je nach Rolle die
 * Schüler- oder Lehreransicht. Rolle und Name werden im Nutzerverzeichnis gespeichert.
 */
public final class SchoolPanel extends JPanel {
    private static final String CLIENT_KEY = "codeatlas.school.panel";

    private final SchoolHost host;
    private final SchoolBackend backend;
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JLabel who = Ui.label("", 12, false, Ui.MUTED);
    private final EvalCache cache = new EvalCache();
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private Profile profile;
    private Runnable onClose = () -> {};
    private OnlinePrefs prefs = OnlinePrefs.load();
    private Session onlineSession;
    private ClassAccess onlineAccess;
    private OnlineLogin login;
    /** Erst nach dem Bau gesetzt: später gebaute Ansichten übernehmen Design und Skalierung selbst. */
    private boolean ready;

    SchoolPanel(SchoolHost host, SchoolBackend backend) {
        super(new BorderLayout());
        this.host = host;
        this.backend = backend;
        setBackground(Ui.PANEL);
        setBorder(new codeatlas.ui.RoundBorder(8, false));
        setPreferredSize(new Dimension(430, 0));
        add(header(), BorderLayout.NORTH);
        body.setBackground(Ui.PANEL);
        add(body, BorderLayout.CENTER);
        if (prefs.online()) showLogin();
        else showProfile(Profile.load().orElse(null));
        ready = true;
    }

    /** Schaltet das Seitenpanel im EAST-Bereich eines BorderLayout-Containers ein oder aus. */
    public static void toggle(Container container, SchoolHost host) {
        if (!(container instanceof JComponent holder)) return;
        Object existing = holder.getClientProperty(CLIENT_KEY);
        if (existing instanceof SchoolPanel panel) {
            panel.close();
            return;
        }
        var panel = new SchoolPanel(host, LocalFolderBackend.standard());
        panel.onClose = () -> {
            holder.remove(panel);
            holder.putClientProperty(CLIENT_KEY, null);
            holder.revalidate();
            holder.repaint();
        };
        holder.putClientProperty(CLIENT_KEY, panel);
        holder.add(panel, BorderLayout.EAST);
        holder.revalidate();
        holder.repaint();
    }

    /** Speichert ungespeicherte Eingaben der Lehrkraftansicht, bevor sie verschwindet. */
    private void flushPending() {
        TeacherView teacher = teacherView();
        if (teacher != null) teacher.flush();
    }

    void close() {
        flushPending();
        if (!confirmLeave()) return;
        onClose.run();
    }

    /** Auswertungsergebnisse, die einen Rollenwechsel überleben. */
    EvalCache cache() {
        return cache;
    }

    Profile profile() {
        return profile;
    }

    private JPanel header() {
        var bar = new JPanel(new BorderLayout(8, 2));
        bar.setBackground(Ui.PANEL);
        bar.setBorder(Ui.padding(11, 14, 8));
        var titleRow = new JPanel(new BorderLayout(8, 0));
        titleRow.setOpaque(false);
        titleRow.add(Ui.label("Schulmodus", 18, true, Ui.TEXT), BorderLayout.CENTER);
        var closeButton = Ui.button("Schließen");
        closeButton.addActionListener(event -> close());
        titleRow.add(closeButton, BorderLayout.EAST);
        bar.add(titleRow, BorderLayout.NORTH);
        var lower = new JPanel(new BorderLayout(0, 4));
        lower.setOpaque(false);
        lower.add(who, BorderLayout.NORTH);
        actions.setOpaque(false);
        lower.add(actions, BorderLayout.CENTER);
        bar.add(lower, BorderLayout.CENTER);
        return bar;
    }

    /** Ersetzt die Schaltflächen unter dem Titel je nach Zustand (lokal, Anmeldung, angemeldet). */
    private void setActions(javax.swing.JButton... buttons) {
        actions.removeAll();
        for (var button : buttons) actions.add(button);
        if (ready) codeatlas.ui.Look.adopt(actions);
        actions.revalidate();
        actions.repaint();
    }

    private javax.swing.JButton action(String text, Runnable run) {
        var button = Ui.button(text);
        button.addActionListener(event -> run.run());
        return button;
    }

    private void adoptNew(javax.swing.JComponent component) {
        if (ready) codeatlas.ui.Look.adopt(component);
    }

    /** Zeigt die Profilauswahl, oder direkt die Rollenansicht, wenn schon ein Profil gespeichert ist. */
    private void showProfile(Profile saved) {
        flushPending();
        body.removeAll();
        if (saved != null) {
            enter(saved);
            return;
        }
        profile = null;
        onlineSession = null;
        who.setText("Bitte Rolle wählen");
        setActions();
        var card = profileCard();
        body.add(card, "profil");
        adoptNew(card);
        cards.show(body, "profil");
        body.revalidate();
        body.repaint();
    }

    private JPanel profileCard() {
        var card = new JPanel(new GridBagLayout());
        card.setBackground(Ui.PANEL);
        var form = Ui.column();
        form.setBorder(Ui.padding(10, 18, 10));
        form.add(Ui.label("Wie arbeitet ihr?", 15, true, Ui.TEXT));
        form.add(javax.swing.Box.createVerticalStrut(6));
        var local = Ui.radio("Lokal (ohne Internet)");
        var online = Ui.radio("Klasse online (Schulserver, Ordner oder GitHub)");
        var modes = new javax.swing.ButtonGroup();
        modes.add(local);
        modes.add(online);
        local.setSelected(true);
        local.setAlignmentX(Component.LEFT_ALIGNMENT);
        online.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(local);
        form.add(left(Ui.note("Aufgaben und Abgaben werden als Dateien oder in einem Ordner ausgetauscht. Wie bisher.")));
        form.add(online);
        form.add(left(Ui.note("Die Lehrkraft legt Konten an und veröffentlicht Aufgaben; Schülerinnen und Schüler melden sich an, "
                + "öffnen Aufgaben und geben online ab.")));
        form.add(javax.swing.Box.createVerticalStrut(10));
        var localBox = Ui.column();
        localBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        localBox.add(Ui.label("Wer arbeitet hier?", 15, true, Ui.TEXT));
        localBox.add(javax.swing.Box.createVerticalStrut(8));
        var info = Ui.area(4, false);
        info.setText("Die Auswahl wird auf diesem Rechner gespeichert. Lehrkräfte erstellen Aufgaben und werten "
                + "Abgaben aus, Schülerinnen und Schüler bearbeiten Aufgaben und geben Dateien ab.");
        info.setOpaque(false);
        info.setForeground(Ui.MUTED);
        localBox.add(info);
        localBox.add(javax.swing.Box.createVerticalStrut(10));
        var role = new JComboBox<>(Role.values());
        Ui.style(role);
        role.setAlignmentX(Component.LEFT_ALIGNMENT);
        var name = Ui.field(18);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        Profile.load().ifPresent(saved -> {
            role.setSelectedItem(saved.role());
            name.setText(saved.name());
        });
        localBox.add(Ui.label("Rolle", 12, false, Ui.MUTED));
        localBox.add(role);
        localBox.add(javax.swing.Box.createVerticalStrut(8));
        localBox.add(Ui.label("Name (steht in Abgaben und Rückmeldungen)", 12, false, Ui.MUTED));
        localBox.add(name);
        form.add(localBox);
        form.add(javax.swing.Box.createVerticalStrut(12));
        var next = Ui.primary("Weiter");
        next.setAlignmentX(Component.LEFT_ALIGNMENT);
        online.addActionListener(event -> localBox.setVisible(false));
        local.addActionListener(event -> localBox.setVisible(true));
        next.addActionListener(event -> {
            if (online.isSelected()) {
                prefs = prefs.withOnline(true);
                prefs.save();
                showLogin();
                return;
            }
            prefs = prefs.withOnline(false);
            prefs.save();
            String entered = name.getText().strip();
            Role chosen = (Role) role.getSelectedItem();
            if (entered.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Bitte einen Namen eingeben.", "Name fehlt",
                        JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            var created = new Profile(chosen, entered);
            try {
                created.save();
            } catch (IOException exception) {
                JOptionPane.showMessageDialog(this, "Das Profil konnte nicht gespeichert werden: "
                        + exception.getMessage(), "Speichern fehlgeschlagen", JOptionPane.WARNING_MESSAGE);
            }
            enter(created);
        });
        form.add(next);
        var layout = new GridBagConstraints();
        layout.anchor = GridBagConstraints.NORTH;
        layout.weightx = 1;
        layout.weighty = 1;
        layout.fill = GridBagConstraints.HORIZONTAL;
        card.add(form, layout);
        return card;
    }

    void enter(Profile chosen) {
        flushPending();
        profile = chosen;
        onlineSession = null;
        who.setText(chosen.role() + " · " + chosen.name());
        setActions(action("Rolle wechseln", () -> showProfile(null)));
        body.removeAll();
        JPanel view = chosen.role() == Role.LEHRER
                ? new TeacherView(this, host, backend, chosen) : new StudentView(this, host, backend, chosen);
        body.add(view, "rolle");
        adoptNew(view);
        cards.show(body, "rolle");
        body.revalidate();
        body.repaint();
    }

    private static javax.swing.JComponent left(javax.swing.JComponent component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        return component;
    }

    // ---- Klasse online ----

    /** Anmeldeseite der Online-Klasse. */
    private void showLogin() {
        flushPending();
        if (!confirmLeave()) return;
        onlineSession = null;
        onlineAccess = null;
        profile = null;
        prefs = OnlinePrefs.load().withOnline(true);
        body.removeAll();
        who.setText("Klasse online · nicht angemeldet");
        setActions(action("Modus wechseln", () -> {
            prefs = prefs.withOnline(false);
            prefs.save();
            showProfile(null);
        }));
        login = new OnlineLogin(new OnlineLogin.Listener() {
            @Override
            public void loggedIn(Session session, ClassAccess access, char[] password) {
                onLoggedIn(session, access, password);
            }

            @Override
            public void startWizard() {
                StorageSetup.open(SchoolPanel.this, (access, password) -> {
                    login.code.setText(access.encode());
                    login.user.setText(codeatlas.school.online.Accounts.TEACHER_USER);
                    login.password.setText(new String(password));
                    java.util.Arrays.fill(password, '\0');
                    login.attempt();
                });
            }
        }, prefs);
        body.add(login, "login");
        adoptNew(login);
        cards.show(body, "login");
        body.revalidate();
        body.repaint();
    }

    private void onLoggedIn(Session session, ClassAccess access, char[] password) {
        if (session.mustChangePassword()) {
            who.setText("Klasse online · " + session.displayName() + " · Passwort wählen");
            setActions();
            var page = new OnlinePassword(session, password, true, "Abmelden", () -> enterOnline(session, access), this::showLogin);
            body.removeAll();
            body.add(page, "passwort");
            adoptNew(page);
            cards.show(body, "passwort");
            body.revalidate();
            body.repaint();
            return;
        }
        java.util.Arrays.fill(password, '\0');
        enterOnline(session, access);
    }

    /** Zeigt die Ansicht der angemeldeten Person (Rolle ergibt sich aus dem Konto). */
    void enterOnline(Session session, ClassAccess access) {
        onlineSession = session;
        onlineAccess = access;
        String role = session.role().toString();
        who.setText(session.className() + " · " + session.displayName()
                + (session.displayName().equals(role) ? "" : " (" + role + ")"));
        setActions(action("Passwort ändern", this::changePassword), action("Abmelden", this::logout));
        body.removeAll();
        JPanel view = session.role() == Role.LEHRER ? new OnlineTeacherView(this, host, session, access)
                : new OnlineStudentView(host, session);
        body.add(view, "online");
        adoptNew(view);
        cards.show(body, "online");
        body.revalidate();
        body.repaint();
    }

    private void changePassword() {
        if (onlineSession == null) return;
        var dialog = Ui.dialog(this, "Passwort ändern", 420, 420);
        dialog.setLayout(new BorderLayout());
        var page = new OnlinePassword(onlineSession, null, false, "Abbrechen", dialog::dispose, dialog::dispose);
        dialog.add(page, BorderLayout.CENTER);
        codeatlas.ui.Look.adopt(page);
        dialog.setVisible(true);
    }

    /** Warnung, wenn beim Schließen oder Abmelden noch Abgaben auf den Versand warten; sonst null. */
    String unsentWarning() {
        if (body.getComponentCount() > 0 && body.getComponent(0) instanceof OnlineStudentView view && view.pending() > 0) {
            int n = view.pending();
            return (n == 1 ? "Eine Abgabe wurde noch nicht gesendet" : n + " Abgaben wurden noch nicht gesendet")
                    + " (kein Internet). Sie liegt sicher auf diesem Rechner und wird gesendet, sobald du online bist und "
                    + "\"Jetzt senden\" klickst. Jetzt trotzdem beenden?";
        }
        return null;
    }

    private boolean confirmLeave() {
        String warning = unsentWarning();
        return warning == null || java.awt.GraphicsEnvironment.isHeadless() || JOptionPane.showConfirmDialog(this, warning,
                "Ungesendete Abgaben", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void logout() {
        if (!confirmLeave()) return;
        onlineSession = null;
        showLogin();
    }

    OnlineLogin loginView() {
        return login != null && body.getComponentCount() > 0 && body.getComponent(0) == login ? login : null;
    }

    OnlineTeacherView onlineTeacher() {
        return body.getComponentCount() > 0 && body.getComponent(0) instanceof OnlineTeacherView view ? view : null;
    }

    OnlineStudentView onlineStudent() {
        return body.getComponentCount() > 0 && body.getComponent(0) instanceof OnlineStudentView view ? view : null;
    }

    OnlinePassword passwordPage() {
        return body.getComponentCount() > 0 && body.getComponent(0) instanceof OnlinePassword page ? page : null;
    }

    Session onlineSession() {
        return onlineSession;
    }

    /** Für Tests: direkt mit einem Profil starten, ohne Dateien im Nutzerverzeichnis anzufassen. */
    static SchoolPanel forTest(SchoolHost host, SchoolBackend backend, Profile profile) {
        var panel = new SchoolPanel(host, backend);
        panel.enter(profile);
        return panel;
    }

    TeacherView teacherView() {
        return body.getComponentCount() > 0 && body.getComponent(0) instanceof TeacherView view ? view : null;
    }

    StudentView studentView() {
        return body.getComponentCount() > 0 && body.getComponent(0) instanceof StudentView view ? view : null;
    }
}
