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
    private Profile profile;
    private Runnable onClose = () -> {};

    SchoolPanel(SchoolHost host, SchoolBackend backend) {
        super(new BorderLayout());
        this.host = host;
        this.backend = backend;
        setBackground(Ui.PANEL);
        setBorder(BorderFactory.createLineBorder(Ui.EDGE));
        setPreferredSize(new Dimension(430, 0));
        add(header(), BorderLayout.NORTH);
        body.setBackground(Ui.PANEL);
        add(body, BorderLayout.CENTER);
        showProfile(Profile.load().orElse(null));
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
        var bar = new JPanel(new BorderLayout(8, 0));
        bar.setBackground(Ui.PANEL);
        bar.setBorder(Ui.padding(11, 14, 8));
        bar.add(Ui.label("Schulmodus", 18, true, Ui.TEXT), BorderLayout.CENTER);
        bar.add(who, BorderLayout.SOUTH);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        var switchRole = Ui.button("Rolle wechseln");
        switchRole.addActionListener(event -> showProfile(null));
        var closeButton = Ui.button("Schließen");
        closeButton.addActionListener(event -> close());
        actions.add(switchRole);
        actions.add(closeButton);
        bar.add(actions, BorderLayout.EAST);
        return bar;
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
        who.setText("Bitte Rolle wählen");
        body.add(profileCard(), "profil");
        cards.show(body, "profil");
        body.revalidate();
        body.repaint();
    }

    private JPanel profileCard() {
        var card = new JPanel(new GridBagLayout());
        card.setBackground(Ui.PANEL);
        var form = Ui.column();
        form.setBorder(Ui.padding(10, 18, 10));
        form.add(Ui.label("Wer arbeitet hier?", 15, true, Ui.TEXT));
        form.add(javax.swing.Box.createVerticalStrut(8));
        var info = Ui.area(4, false);
        info.setText("Die Auswahl wird auf diesem Rechner gespeichert. Lehrkräfte erstellen Aufgaben und werten "
                + "Abgaben aus, Schülerinnen und Schüler bearbeiten Aufgaben und geben Dateien ab.");
        info.setOpaque(false);
        info.setForeground(Ui.MUTED);
        form.add(info);
        form.add(javax.swing.Box.createVerticalStrut(10));
        var role = new JComboBox<>(Role.values());
        Ui.style(role);
        role.setAlignmentX(Component.LEFT_ALIGNMENT);
        var name = Ui.field(18);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(Ui.label("Rolle", 12, false, Ui.MUTED));
        form.add(role);
        form.add(javax.swing.Box.createVerticalStrut(8));
        form.add(Ui.label("Name (steht in Abgaben und Rückmeldungen)", 12, false, Ui.MUTED));
        form.add(name);
        form.add(javax.swing.Box.createVerticalStrut(12));
        var next = Ui.primary("Weiter");
        next.setAlignmentX(Component.LEFT_ALIGNMENT);
        next.addActionListener(event -> {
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
        who.setText(chosen.role() + " · " + chosen.name());
        body.removeAll();
        JPanel view = chosen.role() == Role.LEHRER
                ? new TeacherView(this, host, backend, chosen) : new StudentView(this, host, backend, chosen);
        body.add(view, "rolle");
        cards.show(body, "rolle");
        body.revalidate();
        body.repaint();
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
