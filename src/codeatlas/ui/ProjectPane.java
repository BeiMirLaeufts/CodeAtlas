package codeatlas.ui;

import codeatlas.model.Problem;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Das Projekt im Editor: mehrere .java-Dateien mit Dateibaum und Tabs, Main-Datei, Haltepunkte,
 * Fehlermarkierung und Suchleiste. Ein einzelnes Programm ist ein Projekt mit einer Datei.
 */
final class ProjectPane {
    private static final Pattern PATH = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*/)*[A-Za-z_][A-Za-z0-9_]*\\.java");
    private static final Set<String> SKIPPED_FOLDERS = Set.of("build", "out", "target", "bin", "node_modules");
    static final int MAX_FILES = 100;

    private static final class Tab {
        final String path;
        final CodeEditor editor;
        String saved;

        Tab(String path, CodeEditor editor, String saved) {
            this.path = path;
            this.editor = editor;
            this.saved = saved;
        }
    }

    private final Map<String, Tab> tabs = new LinkedHashMap<>();
    private final JTabbedPane pages = new JTabbedPane();
    private final JTree tree = new JTree(new DefaultTreeModel(new DefaultMutableTreeNode("Projekt")));
    private final javax.swing.JScrollPane treeScroll = Theme.scroll(tree);
    private final FindBar find = new FindBar(this::currentEditor);
    private final JPanel root = new JPanel(new BorderLayout());
    private final Runnable onSourceChanged;
    private final Runnable onStructureChanged;
    private boolean ready;
    private final Runnable breakpointsChanged;
    private Path folder;
    private String mainFile = "Main.java";
    private boolean editable = true;
    private boolean syncing;
    private int fontSize = 14;
    private String highlightedFile = "";
    private int highlightedLine;

    ProjectPane(Runnable sourceChanged, Runnable structureChanged, Runnable breakpointsChanged) {
        this.onSourceChanged = sourceChanged;
        this.onStructureChanged = structureChanged;
        this.breakpointsChanged = breakpointsChanged;
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setBackground(Theme.PANEL);
        tree.setRowHeight(0);
        tree.getAccessibleContext().setAccessibleName("Dateibaum");
        tree.setCellRenderer(new TreeRenderer());
        tree.addTreeSelectionListener(event -> {
            if (syncing) return;
            var node = tree.getLastSelectedPathComponent();
            if (node instanceof DefaultMutableTreeNode leaf && leaf.getUserObject() instanceof Leaf file) show(file.path);
        });
        treeScroll.setPreferredSize(new Dimension(Theme.scaled(170), 10));
        pages.addChangeListener(event -> {
            if (syncing) return;
            selectInTree(currentPath());
            structureChanged();
        });
        var editorArea = new JPanel(new BorderLayout());
        editorArea.add(pages);
        editorArea.add(find, BorderLayout.SOUTH);
        root.add(editorArea);
        root.add(treeScroll, BorderLayout.WEST);
        loadSingle("Main.java", "");
        ready = true;
    }

    private void structureChanged() {
        if (ready) onStructureChanged.run();
    }

    private void sourceChanged() {
        if (ready) onSourceChanged.run();
    }

    JComponent component() { return root; }

    // ----- Zugriff -----

    /** Alle Dateien (Pfad zu Quelltext) in Tab-Reihenfolge. */
    Map<String, String> files() {
        var map = new LinkedHashMap<String, String>();
        tabs.forEach((path, tab) -> map.put(path, tab.editor.source()));
        return map;
    }

    String currentPath() {
        int index = pages.getSelectedIndex();
        return index < 0 ? "" : pathAt(index);
    }

    private String pathAt(int index) {
        return pages.getComponentAt(index).getName();
    }

    CodeEditor currentEditor() {
        Tab tab = tabs.get(currentPath());
        return tab == null ? null : tab.editor;
    }

    CodeEditor editor(String path) {
        Tab tab = tabs.get(path);
        return tab == null ? null : tab.editor;
    }

    /** Quelltext der geöffneten Datei. */
    String source() {
        CodeEditor editor = currentEditor();
        return editor == null ? "" : editor.source();
    }

    String mainFile() { return mainFile; }
    Path folder() { return folder; }
    int fileCount() { return tabs.size(); }
    boolean multiFile() { return tabs.size() > 1 || folder != null; }

    void mainFile(String path) {
        if (tabs.containsKey(path)) {
            mainFile = path;
            refreshTabs();
            tree.repaint();
            structureChanged();
        }
    }

    /** Dateien, die eine passende main-Methode enthalten. */
    List<String> mainCandidates() {
        var list = new ArrayList<String>();
        tabs.forEach((path, tab) -> {
            if (hasMain(tab.editor.source())) list.add(path);
        });
        return list;
    }

    static boolean hasMain(String source) {
        return Pattern.compile("\\bstatic\\s+void\\s+main\\s*\\(").matcher(source).find();
    }

    /** Text für die Titelzeile: Dateiname oder Projektordner mit Main-Datei. */
    String describe() {
        if (tabs.isEmpty()) return "";
        if (!multiFile()) return tabs.keySet().iterator().next();
        return (folder == null ? "Projekt" : folder.getFileName() == null ? folder.toString()
                : folder.getFileName().toString()) + " · " + tabs.size() + " Dateien · Main: " + mainFile;
    }

    boolean dirty() {
        return tabs.values().stream().anyMatch(tab -> !tab.editor.source().equals(tab.saved));
    }

    void markSaved() {
        tabs.values().forEach(tab -> tab.saved = tab.editor.source());
        refreshTabs();
    }

    // ----- Projekt laden und ändern -----

    /** Ersetzt das Projekt durch genau eine Datei. */
    void loadSingle(String name, String source) {
        replaceAll(new LinkedHashMap<>(Map.of(name, source)), name, null);
    }

    /** Liest alle .java-Dateien eines Ordners (rekursiv). */
    void loadFolder(Path directory) throws IOException {
        var found = new TreeMap<String, String>();
        try (var stream = Files.walk(directory, 6)) {
            for (Path path : (Iterable<Path>) stream.sorted()::iterator) {
                Path relative = directory.relativize(path);
                boolean skipped = false;
                for (Path part : relative) {
                    String name = part.toString();
                    if (name.startsWith(".") || SKIPPED_FOLDERS.contains(name)) skipped = true;
                }
                if (skipped || !Files.isRegularFile(path) || !path.toString().endsWith(".java")) continue;
                String key = relative.toString().replace('\\', '/');
                if (!PATH.matcher(key).matches()) continue;
                if (Files.size(path) > 1_000_000) continue;
                if (found.size() >= MAX_FILES) throw new IOException("Der Ordner enthält mehr als " + MAX_FILES + " Java-Dateien.");
                String text = Files.readString(path, StandardCharsets.UTF_8);
                found.put(key, text.startsWith("﻿") ? text.substring(1) : text);
            }
        }
        if (found.isEmpty()) throw new IOException("Im Ordner wurden keine Java-Dateien gefunden.");
        String main = null;
        for (var entry : found.entrySet()) {
            if (hasMain(entry.getValue()) && (main == null || entry.getKey().equals("Main.java"))) main = entry.getKey();
        }
        replaceAll(new LinkedHashMap<>(found), main != null ? main : found.keySet().iterator().next(), directory);
    }

    private void replaceAll(Map<String, String> sources, String main, Path directory) {
        syncing = true;
        tabs.clear();
        pages.removeAll();
        folder = directory;
        mainFile = main;
        sources.forEach((path, text) -> addTab(path, text, true));
        syncing = false;
        rebuildTree();
        if (pages.getTabCount() > 0) pages.setSelectedIndex(Math.max(0, indexOf(main)));
        selectInTree(currentPath());
        treeScroll.setVisible(multiFile());
        root.revalidate();
        structureChanged();
    }

    /** Prüft einen neuen Dateipfad; liefert eine deutsche Fehlermeldung oder null. */
    static String validate(String path, Collection<String> existing) {
        if (path.isBlank()) return "Bitte einen Dateinamen eingeben.";
        if (!path.endsWith(".java")) return "Der Name muss auf .java enden, zum Beispiel Konto.java.";
        if (!PATH.matcher(path).matches()) {
            return "Der Name darf nur Buchstaben, Ziffern und _ enthalten und nicht mit einer Ziffer beginnen.";
        }
        if (existing.contains(path)) return "Diese Datei gibt es schon.";
        return null;
    }

    /** Fügt eine neue Datei hinzu und öffnet sie. */
    void addFile(String path, String source) {
        addTab(path, source, false);
        rebuildTree();
        treeScroll.setVisible(true);
        root.revalidate();
        show(path);
        structureChanged();
        sourceChanged();
    }

    void removeFile(String path) {
        Tab tab = tabs.remove(path);
        if (tab == null || tabs.isEmpty()) {
            if (tab != null) tabs.put(path, tab);
            return;
        }
        pages.remove(indexOf(path));
        if (path.equals(mainFile)) mainFile = mainCandidates().stream().findFirst().orElse(tabs.keySet().iterator().next());
        rebuildTree();
        treeScroll.setVisible(multiFile());
        root.revalidate();
        selectInTree(currentPath());
        structureChanged();
        sourceChanged();
    }

    void renameFile(String from, String to) {
        Tab old = tabs.get(from);
        if (old == null) return;
        var rebuilt = new LinkedHashMap<String, String>();
        tabs.forEach((path, tab) -> rebuilt.put(path.equals(from) ? to : path, tab.editor.source()));
        String main = mainFile.equals(from) ? to : mainFile;
        Path directory = folder;
        replaceAll(rebuilt, main, directory);
        show(to);
        sourceChanged();
    }

    private void addTab(String path, String source, boolean saved) {
        var editor = new CodeEditor(() -> {
            refreshTabs();
            sourceChanged();
        });
        editor.source(source);
        editor.fontSize(fontSize);
        editor.editable(editable);
        editor.onBreakpointsChanged(breakpointsChanged);
        var tab = new Tab(path, editor, saved ? editor.source() : "");
        tabs.put(path, tab);
        var content = editor.component();
        content.setName(path);
        pages.addTab(path.substring(path.lastIndexOf('/') + 1), content);
        pages.setToolTipTextAt(pages.getTabCount() - 1, path);
    }

    private int indexOf(String path) {
        for (int i = 0; i < pages.getTabCount(); i++) {
            if (path.equals(pathAt(i))) return i;
        }
        return -1;
    }

    void show(String path) {
        int index = indexOf(path);
        if (index >= 0 && index != pages.getSelectedIndex()) pages.setSelectedIndex(index);
        selectInTree(path);
    }

    private void refreshTabs() {
        for (int i = 0; i < pages.getTabCount(); i++) {
            Tab tab = tabs.get(pathAt(i));
            if (tab == null) continue;
            String name = tab.path.substring(tab.path.lastIndexOf('/') + 1);
            boolean changed = !tab.editor.source().equals(tab.saved);
            pages.setTitleAt(i, (tab.path.equals(mainFile) && multiFile() ? "▶ " : "") + name + (changed ? " •" : ""));
        }
    }

    // ----- Baum -----

    private record Leaf(String path) {
        @Override
        public String toString() {
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    private void rebuildTree() {
        var top = new DefaultMutableTreeNode("Projekt");
        var folders = new LinkedHashMap<String, DefaultMutableTreeNode>();
        for (String path : new TreeSet<>(tabs.keySet())) {
            DefaultMutableTreeNode parent = top;
            String prefix = "";
            String[] parts = path.split("/");
            for (int i = 0; i < parts.length - 1; i++) {
                prefix += parts[i] + "/";
                final DefaultMutableTreeNode owner = parent;
                parent = folders.computeIfAbsent(prefix, key -> {
                    var node = new DefaultMutableTreeNode(key.substring(0, key.length() - 1)
                            .substring(key.substring(0, key.length() - 1).lastIndexOf('/') + 1));
                    owner.add(node);
                    return node;
                });
            }
            parent.add(new DefaultMutableTreeNode(new Leaf(path)));
        }
        syncing = true;
        ((DefaultTreeModel) tree.getModel()).setRoot(top);
        for (int row = 0; row < tree.getRowCount(); row++) tree.expandRow(row);
        syncing = false;
        refreshTabs();
    }

    private void selectInTree(String path) {
        var top = (DefaultMutableTreeNode) tree.getModel().getRoot();
        var nodes = top.depthFirstEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof Leaf leaf && leaf.path.equals(path)) {
                syncing = true;
                tree.setSelectionPath(new TreePath(node.getPath()));
                syncing = false;
                return;
            }
        }
    }

    private final class TreeRenderer extends DefaultTreeCellRenderer {
        TreeRenderer() {
            setOpenIcon(null);
            setClosedIcon(null);
            setLeafIcon(null);
        }

        @Override
        public Component getTreeCellRendererComponent(JTree jTree, Object value, boolean selected, boolean expanded,
                boolean leaf, int row, boolean focus) {
            super.getTreeCellRendererComponent(jTree, value, selected, expanded, leaf, row, focus);
            boolean main = value instanceof DefaultMutableTreeNode node
                    && node.getUserObject() instanceof Leaf file && file.path.equals(mainFile);
            if (main) setText("▶ " + getText());
            setFont(Theme.MONO.deriveFont((float) Math.max(11, Theme.MONO.getSize() - 1)));
            setBackgroundNonSelectionColor(Theme.PANEL);
            setBackgroundSelectionColor(Theme.SURFACE);
            setTextNonSelectionColor(leaf ? Theme.TEXT : Theme.MUTED);
            setTextSelectionColor(Theme.MINT);
            setForeground(selected ? Theme.MINT : leaf ? Theme.TEXT : Theme.MUTED);
            setBorderSelectionColor(Theme.GOLD);
            return this;
        }
    }

    // ----- Anzeige: Schritt, Fehler, Haltepunkte -----

    /** Markiert die Zeile des aktuellen Schritts und zeigt, falls nötig, die zugehörige Datei. */
    void highlight(String file, int line) {
        highlightedFile = file;
        highlightedLine = line;
        for (Tab tab : tabs.values()) {
            tab.editor.highlight(line > 0 && tab.path.equals(fileOrOnly(file)) ? line : 0);
        }
        if (line > 0 && tabs.containsKey(fileOrOnly(file))) show(fileOrOnly(file));
    }

    private String fileOrOnly(String file) {
        return tabs.containsKey(file) ? file : tabs.size() == 1 ? tabs.keySet().iterator().next() : file;
    }

    /** Fehler im Quelltext markieren; Probleme ohne Datei gehören zur Main-Datei (oder zur einzigen Datei). */
    void problems(List<Problem> problems) {
        var perFile = new LinkedHashMap<String, Map<Integer, String>>();
        for (Problem problem : problems) {
            if (problem.line() <= 0) continue;
            String file = problem.file().isEmpty() ? mainFile : problem.file();
            perFile.computeIfAbsent(fileOrOnly(file), key -> new TreeMap<>()).merge(problem.line(),
                    problem.title(), (a, b) -> a + "\n" + b);
        }
        for (Tab tab : tabs.values()) tab.editor.errors(perFile.getOrDefault(tab.path, Map.of()));
    }

    /** Springt zur Stelle eines Problems und fokussiert den Editor. */
    void goTo(String file, int line) {
        String path = fileOrOnly(file.isEmpty() ? mainFile : file);
        Tab tab = tabs.get(path);
        if (tab == null) return;
        show(path);
        tab.editor.goToLine(line);
        tab.editor.textPane().requestFocusInWindow();
    }

    /** Haltepunkte als "Datei:Zeile". */
    Set<String> breakpoints() {
        var keys = new TreeSet<String>();
        tabs.forEach((path, tab) -> tab.editor.breakpoints().forEach(row -> keys.add(StepNavigator.key(path, row))));
        return keys;
    }

    // ----- Allgemeines -----

    void editable(boolean value) {
        editable = value;
        tabs.values().forEach(tab -> tab.editor.editable(value));
    }

    int fontSize() { return fontSize; }

    void fontSize(int points) {
        fontSize = Math.max(8, Math.min(48, points));
        tabs.values().forEach(tab -> tab.editor.fontSize(fontSize));
    }

    void refreshTheme() {
        tabs.values().forEach(tab -> tab.editor.refreshTheme());
        tree.setBackground(Theme.PANEL);
        tree.repaint();
    }

    FindBar findBar() { return find; }

    void find() { find.open(); }

    /** Schreibt alle Dateien in den Projektordner (legt Unterordner bei Bedarf an). */
    void saveTo(Path directory) throws IOException {
        for (var entry : files().entrySet()) {
            Path target = directory.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, entry.getValue(), StandardCharsets.UTF_8);
        }
        folder = directory;
        markSaved();
        treeScroll.setVisible(true);
        structureChanged();
    }

    /** Speichert alle Dateien in den Ordner, aus dem das Projekt geöffnet wurde. */
    void saveAll() throws IOException {
        if (folder == null) throw new IllegalStateException("Kein Projektordner");
        saveTo(folder);
    }

    /** Merkt sich nach dem Speichern einer Einzeldatei (Dateiwahl-Dialog) den neuen Namen. */
    void renameSingle(String name) {
        if (tabs.size() != 1) return;
        String source = source();
        loadSingle(name, source);
        markSaved();
    }

    int highlightedLine() { return highlightedLine; }
    String highlightedFile() { return highlightedFile; }
}
