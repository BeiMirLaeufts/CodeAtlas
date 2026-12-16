package codeatlas.school;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTabbedPane;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Dialog zum Erstellen und Bearbeiten einer Aufgabe samt automatischer Tests. */
final class TaskEditor extends JDialog {
    private final JTextField title = Ui.field(30);
    private final JTextField due = Ui.field(10);
    private final JTextField fileName = Ui.field(12);
    private final JTextArea description = Ui.area(8, true);
    private final JTextArea hints = Ui.area(5, true);
    private final JTextArea starter = Ui.code(12);
    private final DefaultListModel<String> testNames = new DefaultListModel<>();
    private final JList<String> testList = new JList<>(testNames);
    private final List<TestSpec> tests = new ArrayList<>();
    private final JTextField testName = Ui.field(20);
    private final JComboBox<TestSpec.Kind> testKind = new JComboBox<>(TestSpec.Kind.values());
    private final JTextArea testInput = Ui.code(4);
    private final JTextArea testExpected = Ui.code(4);
    private final JSpinner testLimit = new JSpinner(new SpinnerNumberModel(TestSpec.DEFAULT_LIMIT_MS, 500, 60_000, 500));
    private final JSpinner testWeight = new JSpinner(new SpinnerNumberModel(1, 1, TestSpec.MAX_WEIGHT, 1));
    private final JCheckBox testHidden = new JCheckBox(
            "Versteckter Test (Eingabe und erwarteter Wert stehen nicht im Schülerpaket)");
    private final JTextField scheme = Ui.field(14);
    private final JCheckBox hideExpected = new JCheckBox("Erwartete Werte aller Tests im Schülerpaket weglassen");
    private final JLabel inputLabel = Ui.label("", 12, false, Ui.MUTED);
    private final String id;
    private int current = -1;
    private boolean updating;
    private Task result;
    private Task snapshot;

    private TaskEditor(Window owner, Task existing, Supplier<String> editorSource) {
        super(owner, existing == null ? "Neue Aufgabe" : "Aufgabe bearbeiten", ModalityType.APPLICATION_MODAL);
        id = existing == null ? null : existing.id();
        getContentPane().setBackground(Ui.PANEL);
        if (existing != null) {
            title.setText(existing.title());
            due.setText(existing.due());
            fileName.setText(existing.fileName());
            description.setText(existing.description());
            hints.setText(existing.hints());
            starter.setText(existing.starterCode());
            tests.addAll(existing.tests());
            scheme.setText(existing.gradeScheme());
            hideExpected.setSelected(existing.hideExpected());
        } else {
            fileName.setText("Main.java");
        }
        for (TestSpec test : tests) testNames.addElement(test.name());
        Ui.style(testKind);

        var tabs = new JTabbedPane();
        tabs.addTab("Aufgabe", aufgabeTab());
        tabs.addTab("Startcode", startTab(editorSource));
        tabs.addTab("Tests", testsTab());
        add(tabs, BorderLayout.CENTER);

        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.setBackground(Ui.PANEL);
        var cancel = Ui.button("Abbrechen");
        cancel.addActionListener(event -> cancel());
        var ok = Ui.primary("Speichern");
        ok.addActionListener(event -> accept());
        buttons.add(cancel);
        buttons.add(ok);
        add(buttons, BorderLayout.SOUTH);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent event) {
                cancel();
            }
        });
        testList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updating) selectTest(testList.getSelectedIndex());
        });
        testKind.addActionListener(event -> updateInputLabel());
        updateInputLabel();
        setSize(760, 600);
        setMinimumSize(new Dimension(640, 480));
        setLocationRelativeTo(owner);
        if (!tests.isEmpty()) testList.setSelectedIndex(0);
        snapshot = currentTask();
    }

    static Task edit(Component parent, Task existing, Supplier<String> editorSource) {
        Window owner = parent == null ? null : javax.swing.SwingUtilities.getWindowAncestor(parent);
        var dialog = new TaskEditor(owner, existing, editorSource);
        dialog.setVisible(true);
        return dialog.result;
    }

    /** Beim Abbrechen nachfragen, wenn etwas geändert wurde (sonst gehen Eingaben stillschweigend verloren). */
    private void cancel() {
        commitCurrent();
        Task now = currentTask();
        if (!now.equals(snapshot) && !java.awt.GraphicsEnvironment.isHeadless()) {
            int choice = javax.swing.JOptionPane.showConfirmDialog(this,
                    "Es gibt ungespeicherte Änderungen. Wirklich verwerfen?", "Änderungen verwerfen",
                    javax.swing.JOptionPane.YES_NO_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE);
            if (choice != javax.swing.JOptionPane.YES_OPTION) return;
        }
        dispose();
    }

    private Task currentTask() {
        return new Task(id, title.getText(), description.getText(), hints.getText(), starter.getText(),
                fileName.getText().strip(), due.getText(), new ArrayList<>(tests), scheme.getText(),
                hideExpected.isSelected());
    }

    private JPanel aufgabeTab() {
        var panel = form();
        row(panel, 0, "Titel", title);
        row(panel, 1, "Abgabefrist (JJJJ-MM-TT, optional)", due);
        row(panel, 2, "Dateiname (Klasse, z. B. Main.java)", fileName);
        row(panel, 3, "Beschreibung für die Schüler", Ui.scroll(description));
        row(panel, 4, "Hinweise (werden erst auf Wunsch angezeigt)", Ui.scroll(hints));
        row(panel, 5, "Notenschema: Mindestprozent für Note 1/2/3/4/5, darunter 6 (leer = " + Task.DEFAULT_SCHEME + ")", scheme);
        var note = Ui.label("Schülerpakete (.catask) sind ZIP-Dateien: sichtbare Tests und ihre erwarteten Werte sind darin lesbar.",
                11, false, Ui.MUTED);
        hideExpected.setOpaque(false);
        hideExpected.setForeground(Ui.MUTED);
        row(panel, 6, null, hideExpected);
        row(panel, 7, null, note);
        return panel;
    }

    private JPanel startTab(Supplier<String> editorSource) {
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(10, 12, 10));
        panel.add(Ui.label("Code, mit dem die Schüler beginnen (darf leer sein):", 12, false, Ui.MUTED), BorderLayout.NORTH);
        panel.add(Ui.scroll(starter), BorderLayout.CENTER);
        var take = Ui.button("Code aus dem Editor übernehmen");
        take.addActionListener(event -> starter.setText(editorSource.get()));
        var south = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        south.setOpaque(false);
        south.add(take);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel testsTab() {
        var panel = new JPanel(new BorderLayout(10, 0));
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(10, 12, 10));
        var left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);
        testList.setBackground(Ui.SURFACE);
        testList.setForeground(Ui.TEXT);
        testList.setSelectionBackground(Ui.EDGE);
        testList.setSelectionForeground(Ui.TEXT);
        var scroll = Ui.scroll(testList);
        scroll.setPreferredSize(new Dimension(180, 100));
        left.add(scroll, BorderLayout.CENTER);
        var add = Ui.button("Test hinzufügen");
        add.addActionListener(event -> addTest());
        var remove = Ui.button("Test entfernen");
        remove.addActionListener(event -> removeTest());
        var buttons = new JPanel(new java.awt.GridLayout(2, 1, 0, 6));
        buttons.setOpaque(false);
        buttons.add(add);
        buttons.add(remove);
        left.add(buttons, BorderLayout.SOUTH);
        panel.add(left, BorderLayout.WEST);

        var right = form();
        row(right, 0, "Name des Tests", testName);
        row(right, 1, "Art", testKind);
        row(right, 2, "", inputLabel);
        row(right, 3, null, Ui.scroll(testInput));
        row(right, 4, "Erwartete Ausgabe bzw. erwarteter Rückgabewert", Ui.scroll(testExpected));
        row(right, 5, "Zeitlimit in Millisekunden", testLimit);
        row(right, 6, "Gewicht (Punkte, Standard 1)", testWeight);
        testHidden.setOpaque(false);
        testHidden.setForeground(Ui.MUTED);
        row(right, 7, null, testHidden);
        panel.add(right, BorderLayout.CENTER);
        return panel;
    }

    private void updateInputLabel() {
        boolean call = testKind.getSelectedItem() == TestSpec.Kind.AUFRUF;
        inputLabel.setText(call ? "Java-Ausdruck, z. B. Main.quadrat(7)  (Ergebnis wird wie System.out.print ausgegeben)"
                : "Tastatureingabe für das Programm (eine Zeile pro Eingabe, darf leer sein)");
    }

    private static JPanel form() {
        var panel = new JPanel(new GridBagLayout());
        panel.setBackground(Ui.PANEL);
        panel.setBorder(Ui.padding(8, 12, 8));
        return panel;
    }

    private static void row(JPanel panel, int row, String label, Component field) {
        var c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row * 2;
        c.anchor = GridBagConstraints.WEST;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new java.awt.Insets(6, 0, 2, 0);
        if (label != null && !label.isEmpty()) panel.add(Ui.label(label, 12, false, Ui.MUTED), c);
        c.gridy = row * 2 + 1;
        c.insets = new java.awt.Insets(0, 0, 0, 0);
        boolean tall = field instanceof javax.swing.JScrollPane;
        if (tall) {
            c.weighty = 1;
            c.fill = GridBagConstraints.BOTH;
        }
        panel.add(field, c);
    }

    // ---- Testliste ----

    private void commitCurrent() {
        if (current < 0 || current >= tests.size()) return;
        var spec = new TestSpec(testName.getText(), (TestSpec.Kind) testKind.getSelectedItem(), testInput.getText(),
                testExpected.getText(), (Integer) testLimit.getValue(), (Integer) testWeight.getValue(),
                testHidden.isSelected());
        tests.set(current, spec);
        updating = true;
        testNames.set(current, spec.name());
        testList.setSelectedIndex(current);
        updating = false;
    }

    private void selectTest(int index) {
        commitCurrent();
        current = index;
        boolean has = index >= 0 && index < tests.size();
        testName.setEnabled(has);
        testKind.setEnabled(has);
        testInput.setEnabled(has);
        testExpected.setEnabled(has);
        testLimit.setEnabled(has);
        testWeight.setEnabled(has);
        testHidden.setEnabled(has);
        if (!has) return;
        TestSpec spec = tests.get(index);
        testName.setText(spec.name());
        testKind.setSelectedItem(spec.kind());
        testInput.setText(spec.input());
        testExpected.setText(spec.expected());
        testLimit.setValue(spec.timeLimitMs());
        testWeight.setValue(spec.weight());
        testHidden.setSelected(spec.hidden());
    }

    private void addTest() {
        commitCurrent();
        var spec = new TestSpec("Test " + (tests.size() + 1), TestSpec.Kind.AUSGABE, "", "", TestSpec.DEFAULT_LIMIT_MS);
        tests.add(spec);
        testNames.addElement(spec.name());
        testList.setSelectedIndex(tests.size() - 1);
    }

    private void removeTest() {
        int index = testList.getSelectedIndex();
        if (index < 0) return;
        current = -1;
        updating = true;
        tests.remove(index);
        testNames.remove(index);
        updating = false;
        if (!tests.isEmpty()) testList.setSelectedIndex(Math.min(index, tests.size() - 1));
        else selectTest(-1);
    }

    private void accept() {
        commitCurrent();
        String problem = problem();
        if (problem != null) {
            Ui.error(this, "Aufgabe unvollständig", problem);
            return;
        }
        result = currentTask();
        dispose();
    }

    private String problem() {
        if (title.getText().isBlank()) return "Bitte einen Titel eingeben.";
        if (!fileName.getText().strip().matches(Task.FILE_PATTERN)) {
            return "Der Dateiname muss ein gültiger Java-Klassenname mit .java sein, z. B. Main.java.";
        }
        if (!due.getText().isBlank()) {
            try {
                LocalDate.parse(due.getText().strip());
            } catch (DateTimeParseException exception) {
                return "Die Frist muss im Format JJJJ-MM-TT stehen, z. B. 2026-12-18.";
            }
        }
        if (Grading.parseScheme(scheme.getText()) == null) {
            return "Das Notenschema muss fünf absteigende Prozentwerte haben, z. B. " + Task.DEFAULT_SCHEME + ".";
        }
        for (TestSpec test : tests) {
            if (test.kind() == TestSpec.Kind.AUFRUF && test.input().isBlank()) {
                return "Beim Test \"" + test.name() + "\" fehlt der Methodenaufruf.";
            }
        }
        return null;
    }
}
