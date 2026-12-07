package codeatlas.ui;

import codeatlas.theory.Modul;
import codeatlas.theory.Progress;
import codeatlas.theory.Tasks;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Gemeinsame kleine Bausteine der Theorie-Oberfläche. */
final class TheoryUi {
    private TheoryUi() {}

    static JTextArea area(boolean editable, int rows) {
        var area = new JTextArea(rows, 24);
        area.setFont(Theme.MONO);
        area.setBackground(Theme.SURFACE);
        area.setForeground(Theme.TEXT);
        area.setCaretColor(Theme.TEXT);
        area.setEditable(editable);
        area.setBorder(Theme.padding(6, 8, 6));
        return area;
    }

    /** Umbrechender, nicht editierbarer Erklärtext. */
    static JTextArea info(String text) {
        var area = new JTextArea(text);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setForeground(Theme.MUTED);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        area.setBorder(Theme.padding(4, 2, 4));
        return area;
    }

    static JPanel flow(Component... parts) {
        var row = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 6, 4));
        row.setOpaque(false);
        for (Component c : parts) row.add(c);
        return row;
    }

    static JPanel vertical() {
        var panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Theme.PANEL);
        panel.setBorder(Theme.padding(8, 10, 8));
        return panel;
    }

    static JTextField field(String text, int columns) {
        var field = new JTextField(text, columns);
        field.setFont(Theme.MONO);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.EDGE), Theme.padding(4, 6, 4)));
        return field;
    }

    static JToggleButton chip(String title) {
        var chip = new JToggleButton(title) {
            @Override
            protected void paintComponent(Graphics graphics) {
                var g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(isSelected() ? Theme.MINT : Theme.SURFACE);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g.setColor(Theme.EDGE);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g.dispose();
                setForeground(isSelected() ? Theme.BG : Theme.TEXT);
                super.paintComponent(graphics);
            }
        };
        chip.setContentAreaFilled(false);
        chip.setFocusPainted(false);
        chip.setOpaque(false);
        chip.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        chip.setBorder(Theme.padding(6, 10, 6));
        chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return chip;
    }

    /** Geteiltes Feld im dunklen Stil; {@code weight} ist der Anteil, den die linke/obere Seite beim Vergrößern bekommt. */
    static JSplitPane split(int orientation, Component first, Component second, double weight) {
        var split = new JSplitPane(orientation, first, second);
        split.setResizeWeight(weight);
        split.setBackground(Theme.BG);
        split.setBorder(null);
        split.setDividerSize(8);
        return split;
    }

    /** Rechte Seitenleiste mit fester Wunschbreite. */
    static JSplitPane withSidebar(Component main, JComponent sidebar) {
        sidebar.setPreferredSize(new Dimension(400, 100));
        // Bei Platzmangel (kleines Fenster, große Schrift) wechselt die Teilung von nebeneinander zu untereinander;
        // sonst behalten beide Seiten ihre Mindestbreite.
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, main, sidebar) {
            private boolean placed;

            @Override
            public void doLayout() {
                int minMain = Theme.scaled(300);
                int minSide = Theme.scaled(260);
                int w = getWidth();
                if (w > 0) {
                    boolean narrow = w < minMain + minSide + getDividerSize();
                    boolean horizontal = getOrientation() == HORIZONTAL_SPLIT;
                    if (narrow && horizontal) {
                        setOrientation(VERTICAL_SPLIT);
                        setDividerLocation(0.55);
                    } else if (!narrow && !horizontal) {
                        setOrientation(HORIZONTAL_SPLIT);
                        setDividerLocation(Math.max(minMain, w - Theme.scaled(400)));
                    } else if (!narrow && !placed) {
                        placed = true;
                        setDividerLocation(Math.max(minMain, w - Theme.scaled(400)));
                    } else if (!narrow) {
                        int loc = getDividerLocation();
                        int clamped = Math.max(minMain, Math.min(loc, w - minSide - getDividerSize()));
                        if (clamped != loc) setDividerLocation(clamped);
                    }
                }
                super.doLayout();
            }
        };
        split.setResizeWeight(1.0);
        split.setBackground(Theme.BG);
        split.setBorder(null);
        split.setDividerSize(8);
        return split;
    }

    static JPanel titled(String title, Component content) {
        var card = Theme.card();
        var head = Theme.label(title, 15, true, Theme.TEXT);
        head.setBorder(Theme.padding(9, 12, 6));
        card.add(head, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    static String load(Component parent) {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("CodeAtlas-Modell (*.txt, *.ca)", "txt", "ca"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        try {
            return Files.readString(chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(parent, "Datei nicht lesbar: " + e.getMessage());
            return null;
        }
    }

    static void save(Component parent, String text, String suggestedName) {
        var chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File(suggestedName));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.writeString(chooser.getSelectedFile().toPath(), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(parent, "Datei nicht speicherbar: " + e.getMessage());
        }
    }

    /** Zeitleiste mit Zurück / Abspielen / Weiter für eine Folge von Schritten. */
    static final class TimelineBar extends JPanel {
        private final JButton back = Theme.button("Zurück", false);
        private final JButton play = Theme.button("Abspielen", false);
        private final JButton next = Theme.button("Weiter", true);
        private final JSlider slider = new JSlider(0, 0, 0);
        private final JLabel label = Theme.label("", 12, false, Theme.MUTED);
        private final Timer timer;
        private final IntConsumer onShow;
        private boolean adjusting;

        TimelineBar(IntConsumer onShow, int delayMs) {
            super(new BorderLayout(8, 0));
            this.onShow = onShow;
            setOpaque(false);
            timer = new Timer(delayMs, e -> {
                if (slider.getValue() >= slider.getMaximum()) pause();
                else go(slider.getValue() + 1);
            });
            slider.setOpaque(false);
            slider.getAccessibleContext().setAccessibleName("Zeitleiste");
            var buttons = flow(back, play, next);
            add(buttons, BorderLayout.WEST);
            add(slider, BorderLayout.CENTER);
            add(label, BorderLayout.EAST);
            back.addActionListener(e -> { pause(); go(slider.getValue() - 1); });
            next.addActionListener(e -> { pause(); go(slider.getValue() + 1); });
            play.addActionListener(e -> {
                if (timer.isRunning()) {
                    pause();
                } else if (slider.getMaximum() > 0) {
                    if (slider.getValue() >= slider.getMaximum()) go(0);
                    play.setText("Pause");
                    timer.start();
                }
            });
            slider.addChangeListener(e -> {
                if (!adjusting) {
                    pause();
                    emit();
                }
            });
        }

        void pause() {
            timer.stop();
            play.setText("Abspielen");
        }

        int index() { return slider.getValue(); }

        int last() { return slider.getMaximum(); }

        /** Setzt die Anzahl der Schritte (0 bis max) neu und springt an den Anfang. */
        void reset(int max) {
            pause();
            adjusting = true;
            slider.setMaximum(Math.max(0, max));
            slider.setValue(0);
            adjusting = false;
            slider.setEnabled(max > 0);
            emit();
        }

        void go(int index) {
            int target = Math.max(0, Math.min(slider.getMaximum(), index));
            adjusting = true;
            slider.setValue(target);
            adjusting = false;
            emit();
        }

        private void emit() {
            int i = slider.getValue();
            back.setEnabled(i > 0);
            next.setEnabled(i < slider.getMaximum());
            label.setText("Schritt " + i + " / " + slider.getMaximum());
            onShow.accept(i);
        }
    }

    /** Aufgabenkarten mit automatischer Rückmeldung und Fortschrittsanzeige. */
    static final class TaskPanel extends JPanel {
        private final Modul module;
        private final Supplier<String> submission;
        private final Progress progress;
        private final Runnable changed;
        private final JComboBox<Tasks.Task> chooser = new JComboBox<>();
        private final JTextArea text = info("");
        private final JTextArea hint = info("");
        private final JTextArea feedback = info("");
        private final JTextField answer = field("", 10);
        private final JLabel count = Theme.label("", 12, true, Theme.GOLD);
        private final JButton check = Theme.button("Prüfen", true);
        private final JButton hintButton = Theme.button("Tipp", false);

        TaskPanel(Modul module, Supplier<String> submission, Progress progress, Runnable changed) {
            super(new BorderLayout());
            this.module = module;
            this.submission = submission;
            this.progress = progress;
            this.changed = changed;
            setBackground(Theme.PANEL);
            for (var task : Tasks.forModule(module)) chooser.addItem(task);
            chooser.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                    var task = (Tasks.Task) value;
                    return super.getListCellRendererComponent(list, (task != null && progress.isDone(task.id()) ? "✓ " : "○ ")
                            + (task == null ? "" : task.title()), index, selected, focus);
                }
            });
            var body = vertical();
            count.setAlignmentX(LEFT_ALIGNMENT);
            chooser.setAlignmentX(LEFT_ALIGNMENT);
            body.add(count);
            body.add(Box.createVerticalStrut(6));
            body.add(chooser);
            body.add(Box.createVerticalStrut(6));
            body.add(left(text));
            body.add(left(flow(check, hintButton, answer)));
            body.add(left(hint));
            body.add(left(feedback));
            var wrap = new JPanel(new BorderLayout());
            wrap.setBackground(Theme.PANEL);
            wrap.add(body, BorderLayout.NORTH);
            add(Theme.scroll(wrap));
            chooser.addActionListener(e -> select());
            check.addActionListener(e -> evaluate());
            answer.addActionListener(e -> evaluate());
            hintButton.addActionListener(e -> {
                var task = (Tasks.Task) chooser.getSelectedItem();
                if (task != null) hint.setText("Tipp: " + task.hint());
            });
            select();
        }

        private static JComponent left(JComponent c) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            return c;
        }

        /** Wählt eine Aufgabe über ihre ID (z. B. aus dem Lernpfad). */
        void select(String id) {
            for (int i = 0; i < chooser.getItemCount(); i++) if (chooser.getItemAt(i).id().equals(id)) chooser.setSelectedIndex(i);
        }

        private void select() {
            var task = (Tasks.Task) chooser.getSelectedItem();
            if (task == null) return;
            text.setText(task.text());
            hint.setText("");
            feedback.setText("");
            answer.setVisible(task.input() == Tasks.Input.ZAHL);
            check.setText(task.input() == Tasks.Input.ZAHL ? "Antwort prüfen" : "Mein Modell prüfen");
            refreshCount();
        }

        private void refreshCount() {
            count.setText("Gelöst: " + progress.doneCount(module) + " von " + progress.totalCount(module));
            chooser.repaint();
        }

        void evaluate() {
            var task = (Tasks.Task) chooser.getSelectedItem();
            if (task == null) return;
            var result = task.check(task.input() == Tasks.Input.ZAHL ? answer.getText() : submission.get());
            feedback.setForeground(result.ok() ? Theme.MINT : Theme.GOLD);
            feedback.setText((result.ok() ? "✓ " : "✗ ") + result.message());
            if (result.ok()) {
                progress.markDone(task.id());
                refreshCount();
                changed.run();
            }
        }

        void refresh() { refreshCount(); }

        String feedbackText() { return feedback.getText(); }
    }
}
