package codeatlas.ui;

import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Menüs "Projekt" und "Ansicht" samt Dialogen für Öffnen, Speichern und Dateiverwaltung. */
final class EditorMenus {
    private final Component parent;
    private final java.util.function.Supplier<Container> themeRoot;
    private final ProjectPane project;
    private final BooleanSupplier confirmReplace;
    /** Wird mit dem Pfad einer geöffneten/gespeicherten Einzeldatei aufgerufen, mit null bei Ordnern. */
    java.util.function.Consumer<Path> pathListener = path -> { };
    private final Consumer<String> after;
    /** Wird nach Hell/Dunkel- und Größenwechsel aufgerufen: nur neu zeichnen, die Aufzeichnung bleibt. */
    Runnable restyled = () -> { };

    /**
     * @param confirmReplace fragt bei ungespeicherten Änderungen nach und liefert true, wenn fortgefahren werden darf
     * @param after wird nach jeder Änderung am Projekt mit einer Statusmeldung aufgerufen
     */
    EditorMenus(Component parent, java.util.function.Supplier<Container> themeRoot, ProjectPane project,
                BooleanSupplier confirmReplace, Consumer<String> after) {
        this.parent = parent;
        this.themeRoot = themeRoot;
        this.project = project;
        this.confirmReplace = confirmReplace;
        this.after = after;
    }

    static int shortcut() {
        return java.awt.GraphicsEnvironment.isHeadless()
                ? InputEvent.CTRL_DOWN_MASK : java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    }

    private JMenuItem item(String text, Runnable action) {
        var entry = new JMenuItem(text);
        entry.addActionListener(event -> action.run());
        return entry;
    }

    // ----- Öffnen und Speichern -----

    /** Öffnet eine .java-Datei oder einen Projektordner. */
    void open() {
        if (!confirmReplace.getAsBoolean()) return;
        var chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setDialogTitle("Java-Datei oder Projektordner öffnen");
        chooser.setFileFilter(new FileNameExtensionFilter("Java-Quellcode (*.java)", "java"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        openPath(chooser.getSelectedFile().toPath());
    }

    void openFolder() {
        if (!confirmReplace.getAsBoolean()) return;
        var chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Projektordner öffnen");
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        openPath(chooser.getSelectedFile().toPath());
    }

    void openPath(Path path) {
        try {
            if (Files.isDirectory(path)) {
                project.loadFolder(path);
                pathListener.accept(null);
                after.accept("Projektordner geöffnet");
            } else {
                String name = path.getFileName().toString();
                if (!name.endsWith(".java")) throw new IOException("Bitte eine .java-Datei oder einen Ordner wählen.");
                String source = Files.readString(path, StandardCharsets.UTF_8);
                project.loadSingle(name, source.startsWith("﻿") ? source.substring(1) : source);
                pathListener.accept(path);
                after.accept("Datei geöffnet");
            }
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(parent, exception.getMessage(), "Öffnen fehlgeschlagen", JOptionPane.ERROR_MESSAGE);
        }
    }

    void save() {
        try {
            if (project.folder() != null) {
                project.saveAll();
                after.accept("Projekt gespeichert");
            } else if (project.fileCount() == 1) {
                saveSingle();
            } else {
                var chooser = new JFileChooser();
                chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                chooser.setDialogTitle("Ordner für das Projekt wählen");
                if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
                project.saveTo(chooser.getSelectedFile().toPath());
                after.accept("Projekt gespeichert");
            }
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(parent, exception.getMessage(), "Speichern fehlgeschlagen", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void saveSingle() throws IOException {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Java-Quellcode (*.java)", "java"));
        chooser.setSelectedFile(new java.io.File(project.currentPath()));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        var path = chooser.getSelectedFile().toPath();
        if (!path.getFileName().toString().endsWith(".java")) path = path.resolveSibling(path.getFileName() + ".java");
        if (Files.exists(path) && JOptionPane.showConfirmDialog(parent, "Vorhandene Datei ersetzen?",
                "Datei speichern", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        Files.writeString(path, project.source(), StandardCharsets.UTF_8);
        String name = path.getFileName().toString();
        if (!name.equals(project.currentPath())) project.renameSingle(name);
        project.markSaved();
        pathListener.accept(path);
        after.accept("Datei gespeichert");
    }

    // ----- Projekt-Menü -----

    void showProject(Component invoker) {
        var menu = new JPopupMenu();
        menu.add(item("Projektordner öffnen …", this::openFolder));
        menu.add(item("Neue Datei …", this::newFile));
        var rename = item("Datei umbenennen …", this::renameFile);
        rename.setEnabled(project.fileCount() > 0);
        menu.add(rename);
        var remove = item("Datei aus Projekt entfernen", this::removeFile);
        remove.setEnabled(project.fileCount() > 1);
        menu.add(remove);
        menu.addSeparator();
        var mainMenu = new javax.swing.JMenu("Main-Klasse wählen");
        var group = new ButtonGroup();
        var candidates = project.mainCandidates();
        for (String path : project.files().keySet()) {
            var entry = new JRadioButtonMenuItem(path, path.equals(project.mainFile()));
            entry.setEnabled(candidates.contains(path));
            entry.setToolTipText(candidates.contains(path) ? null : "Diese Datei hat keine main-Methode");
            entry.addActionListener(event -> {
                project.mainFile(path);
                after.accept("Main-Klasse: " + path);
            });
            group.add(entry);
            mainMenu.add(entry);
        }
        menu.add(mainMenu);
        menu.show(invoker, 0, invoker.getHeight());
    }

    void newFile() {
        String error = null;
        String text = "";
        while (true) {
            Object answer = JOptionPane.showInputDialog(parent,
                    error == null ? "Dateiname (z. B. Konto.java oder schule/Konto.java):" : error,
                    "Neue Java-Datei", JOptionPane.PLAIN_MESSAGE, null, null, text);
            if (answer == null) return;
            text = answer.toString().strip();
            if (!text.isEmpty() && !text.endsWith(".java")) text += ".java";
            error = ProjectPane.validate(text, project.files().keySet());
            if (error == null) break;
        }
        project.addFile(text, template(text));
        after.accept("Datei angelegt: " + text);
    }

    static String template(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
        String pack = path.contains("/") ? "package " + path.substring(0, path.lastIndexOf('/')).replace('/', '.') + ";\n\n" : "";
        return pack + "public class " + name + " {\n    \n}\n";
    }

    private void renameFile() {
        String from = project.currentPath();
        String to = from;
        String error = null;
        while (true) {
            Object answer = JOptionPane.showInputDialog(parent, error == null ? "Neuer Name für " + from + ":" : error,
                    "Datei umbenennen", JOptionPane.PLAIN_MESSAGE, null, null, to);
            if (answer == null) return;
            to = answer.toString().strip();
            if (!to.isEmpty() && !to.endsWith(".java")) to += ".java";
            if (to.equals(from)) return;
            error = ProjectPane.validate(to, project.files().keySet());
            if (error == null) break;
        }
        project.renameFile(from, to);
        after.accept("Datei umbenannt");
    }

    private void removeFile() {
        String path = project.currentPath();
        if (JOptionPane.showConfirmDialog(parent, path + " aus dem Projekt entfernen?\n(Die Datei auf der Festplatte bleibt erhalten.)",
                "Datei entfernen", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        project.removeFile(path);
        after.accept("Datei entfernt");
    }

    // ----- Ansicht-Menü -----

    void showView(Component invoker) {
        var menu = new JPopupMenu();
        int shortcut = shortcut();
        var find = item("Suchen und Ersetzen", project::find);
        find.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F, shortcut));
        menu.add(find);
        menu.addSeparator();
        var theme = new JCheckBoxMenuItem("Helles Design", Theme.isLight());
        theme.addActionListener(event -> setLight(theme.isSelected()));
        menu.add(theme);
        var abitur = new JCheckBoxMenuItem("NRW-Abiturklassen bereitstellen", codeatlas.lesson.Abitur.always());
        abitur.setToolTipText("<html>List, Queue, Stack, BinaryTree, BinarySearchTree, Graph, Vertex, Edge, "
                + "DatabaseConnector … ohne import.<br>Aus: nur, wenn das Programm sie benutzt (automatische Erkennung).</html>");
        abitur.addActionListener(event -> codeatlas.lesson.Abitur.setAlways(abitur.isSelected()));
        menu.add(abitur);
        var bigger = item("Schrift größer", () -> fontDelta(1));
        bigger.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, shortcut));
        var smaller = item("Schrift kleiner", () -> fontDelta(-1));
        smaller.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, shortcut));
        var reset = item("Schriftgröße zurücksetzen", () -> project.fontSize(14));
        reset.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_0, shortcut));
        menu.add(bigger);
        menu.add(smaller);
        menu.add(reset);
        menu.addSeparator();
        var scale = new javax.swing.JMenu("Oberfläche skalieren (Beamer)");
        var group = new ButtonGroup();
        for (int percent : new int[]{100, 125, 150, 200}) {
            var entry = new JRadioButtonMenuItem(percent + " %", Math.abs(Theme.scale() - percent / 100.0) < 0.01);
            entry.addActionListener(event -> setScale(percent / 100.0));
            group.add(entry);
            scale.add(entry);
        }
        menu.add(scale);
        if (present != null) {
            var beamer = item("Präsentationsmodus (Beamer)", present);
            beamer.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0));
            menu.add(beamer);
        }
        menu.show(invoker, 0, invoker.getHeight());
    }

    void fontDelta(int delta) {
        project.fontSize(project.fontSize() + delta);
    }

    /** Präsentationsmodus umschalten (vom Java-Tab gesetzt), sonst null. */
    Runnable present;

    void setLight(boolean light) {
        Container root = themeRoot.get();
        Theme.useLight(light, root);
        project.refreshTheme();
        root.repaint();
        restyled.run();
    }

    void setScale(double factor) {
        Theme.scaleUi(factor, themeRoot.get());
        project.fontSize(project.fontSize());
        restyled.run();
    }

    /** Tastenkürzel für Schriftgröße und Suche, die überall im Fenster gelten. */
    void install(JComponent target) {
        int shortcut = shortcut();
        put(target, "find", KeyStroke.getKeyStroke(KeyEvent.VK_F, shortcut), project::find);
        put(target, "bigger", KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, shortcut), () -> fontDelta(1));
        put(target, "bigger2", KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, shortcut), () -> fontDelta(1));
        put(target, "bigger3", KeyStroke.getKeyStroke(KeyEvent.VK_ADD, shortcut), () -> fontDelta(1));
        put(target, "smaller", KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, shortcut), () -> fontDelta(-1));
        put(target, "smaller2", KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, shortcut), () -> fontDelta(-1));
        put(target, "reset", KeyStroke.getKeyStroke(KeyEvent.VK_0, shortcut), () -> project.fontSize(14));
        put(target, "save", KeyStroke.getKeyStroke(KeyEvent.VK_S, shortcut), this::save);
    }

    static void put(JComponent target, String name, KeyStroke key, Runnable action) {
        target.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(key, name);
        target.getActionMap().put(name, new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                action.run();
            }
        });
    }
}
