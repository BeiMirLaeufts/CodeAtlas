package codeatlas.ui;

import codeatlas.theory.Progress;

import javax.swing.*;
import java.awt.*;

/** Lernbereich »Theoretische Informatik«: ein Tab je Modul plus Lernpfad und Glossar. */
public final class TheoryPane extends JPanel {
    private final JTabbedPane tabs = new JTabbedPane();
    private final LearnPanel learn;
    private final AutomatonPanel automata;
    private final RegexPanel regex;
    private final GrammarPanel grammar;
    private final PushdownPanel pushdown;
    private final TuringPanel turing;
    private final ComplexityPanel complexity;
    private final Progress progress;

    public TheoryPane() {
        this(new Progress(Progress.defaultLocation()));
    }

    TheoryPane(Progress progress) {
        super(new BorderLayout());
        this.progress = progress;
        setBackground(Theme.BG);
        Runnable changed = this::progressChanged;
        learn = new LearnPanel(progress, tabs::setSelectedIndex);
        automata = new AutomatonPanel(progress, changed);
        regex = new RegexPanel(progress, changed);
        grammar = new GrammarPanel(progress, changed);
        pushdown = new PushdownPanel(progress, changed);
        turing = new TuringPanel(progress, changed);
        complexity = new ComplexityPanel(progress, changed);
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.addTab("Lernpfad", learn);
        tabs.addTab("1 Automaten", automata);
        tabs.addTab("2 Reguläre Ausdrücke", regex);
        tabs.addTab("3 Grammatiken", grammar);
        tabs.addTab("4 Kellerautomaten", pushdown);
        tabs.addTab("5 Turingmaschinen", turing);
        tabs.addTab("6 Komplexität", complexity);
        tabs.addTab("Glossar", LearnPanel.glossary());
        add(tabs, BorderLayout.CENTER);
    }

    private void progressChanged() {
        learn.refresh();
    }

    // ---------- Zugriff für Tests ----------
    JTabbedPane tabs() { return tabs; }
    LearnPanel learn() { return learn; }
    AutomatonPanel automata() { return automata; }
    RegexPanel regex() { return regex; }
    GrammarPanel grammar() { return grammar; }
    PushdownPanel pushdown() { return pushdown; }
    TuringPanel turing() { return turing; }
    ComplexityPanel complexity() { return complexity; }
    Progress progress() { return progress; }

    static JButton findButton(Container parent, String text) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JButton b && b.getText().equals(text)) return b;
            if (c instanceof Container inner) {
                JButton found = findButton(inner, text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
