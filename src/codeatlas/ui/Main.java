package codeatlas.ui;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Theme.apply();
            var app = new Workbench();
            var window = new JFrame("CodeAtlas");
            var tabs = new javax.swing.JTabbedPane();
            tabs.setBackground(Theme.BG);
            tabs.addTab("Java", app);
            tabs.addTab("SQL", new SqlPanel());
            tabs.addTab("Theoretische Informatik", new TheoryPane());
            window.setContentPane(tabs);
            AppIcon.install(window);
            window.setMinimumSize(new Dimension(960, 600));
            window.setSize(1380, 810);
            window.setLocationRelativeTo(null);
            window.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            window.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    app.shutdown();
                }
            });
            window.setVisible(true);
            Tour.autoStart(window.getRootPane(), 700);
        });
    }
}
