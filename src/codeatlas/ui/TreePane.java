package codeatlas.ui;

import codeatlas.model.Trace.Step;
import codeatlas.model.Trace.TreeState;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;

final class TreePane extends JPanel {
    private final TreeCanvas canvas = new TreeCanvas();
    private final JLabel state = Theme.label("", 13, true, Theme.MUTED);
    private final JLabel count = Theme.label("Aufrufstapel", 13, true, Theme.TEXT);
    private final JList<String> calls = new JList<>();

    TreePane(JButton editFields) {
        super(new BorderLayout());
        setBackground(Theme.PANEL);
        JPanel bar = new JPanel(new BorderLayout(7, 0));
        bar.setOpaque(false);
        bar.setBorder(Theme.padding(8, 10, 4));
        bar.add(state, BorderLayout.CENTER);
        bar.add(editFields, BorderLayout.EAST);
        add(bar, BorderLayout.NORTH);
        add(Theme.scroll(canvas), BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(0, 5));
        bottom.setBackground(Theme.PANEL);
        bottom.setBorder(Theme.padding(4, 9, 8));
        var legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 2));
        legend.setOpaque(false);
        legend.add(Theme.label("● Aktiv", 11, false, Theme.GOLD));
        legend.add(Theme.label("● Im Stapel", 11, false, Theme.MINT));
        legend.add(Theme.label("● Besucht", 11, false, Theme.BLUE));
        legend.setToolTipText("Besucht bedeutet: Der Knoten war in einem früheren Schritt aktiv.");
        var title = new JPanel(new BorderLayout());
        title.setOpaque(false);
        title.add(legend, BorderLayout.NORTH);
        count.setBorder(Theme.padding(3, 5, 0));
        title.add(count, BorderLayout.SOUTH);
        bottom.add(title, BorderLayout.NORTH);
        calls.getAccessibleContext().setAccessibleName("Rekursions-Aufrufstapel");
        calls.setFont(Theme.MONO.deriveFont(12f));
        calls.setBackground(Theme.SURFACE);
        calls.setForeground(Theme.MUTED);
        calls.setFixedCellHeight(19);
        calls.setVisibleRowCount(4);
        calls.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                setForeground(selected ? Theme.TEXT : index == 0 ? Theme.GOLD : Theme.MUTED);
                setBackground(selected ? Theme.GREEN_SURFACE : Theme.SURFACE);
                setBorder(Theme.padding(0, 7, 0));
                setHorizontalAlignment(SwingConstants.LEFT);
                return this;
            }
        });
        bottom.add(Theme.scroll(calls), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        show(null);
    }

    void show(Step step) {
        TreeState tree = step == null ? TreeState.EMPTY : step.tree();
        canvas.show(tree);
        String label = "";
        if (tree.nullActive()) {
            label = "Aktiv: null";
        } else if (tree.active() != null) {
            label = "Aktiv: " + tree.nodes().get(tree.active()).label();
        } else if (tree.rootVisible()) {
            label = tree.root() == null ? "Wurzel: null" : tree.nodes().size() + " Knoten";
        } else {
            label = "Binärbaum";
        }
        state.setText(label + (tree.truncated() ? " · Vorschau" : ""));
        state.setToolTipText(state.getText());

        if (step == null || step.callStack().isEmpty()) {
            calls.setListData(new String[0]);
            count.setText("Aufrufstapel");
        } else {
            calls.setListData(step.callStack().toArray(String[]::new));
            calls.ensureIndexIsVisible(0);
            count.setText("Aufrufstapel · " + step.callStack().size());
        }
    }
}
