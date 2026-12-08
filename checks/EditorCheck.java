package codeatlas.ui;

import codeatlas.model.Trace.GraphState;
import codeatlas.model.Trace.Step;

import javax.swing.SwingUtilities;
import java.awt.event.ActionEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Editorlogik: Einrückung, Kommentieren, Klammern, Suchen, Haltepunkte, Schrittnavigation, Projektordner. */
public class EditorCheck {
    public static void main(String[] args) throws Exception {
        text();
        navigation();
        SwingUtilities.invokeAndWait(() -> {
            try {
                editor();
                project();
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        System.out.println("OK — Auto-Einrückung, Kommentieren, Klammerpaare, Suchen/Ersetzen, Undo/Redo, Haltepunkte, "
                + "Fehlerzeilen, Schrittnavigation (F10/F11/F8), Projektordner mit Dateibaum und Main-Wahl.");
    }

    private static void text() {
        var plain = EditorText.enter("    int a = 1;", 14);
        check(plain.text().equals("\n    "), "Einrückung übernehmen: '" + plain.text() + "'");
        var block = EditorText.enter("if (x) {", 8);
        check(block.text().equals("\n    "), "Einrückung nach {");
        var pair = EditorText.enter("void f() {}", 10);
        check(pair.text().equals("\n    \n") && pair.caret() == 5, "Klammerpaar aufspalten: '" + pair.text() + "' " + pair.caret());
        var nested = EditorText.enter("    if (x) {}", 12);
        check(nested.text().equals("\n        \n    ") && nested.caret() == 9, "Verschachtelt");

        String code = "int a;\n    int b;\n\nint c;";
        var commented = EditorText.toggleComment(code, 0, code.length());
        check(commented.text().equals("// int a;\n//     int b;\n\n// int c;"), commented.text());
        check(EditorText.toggleComment(commented.text(), commented.selStart(), commented.selEnd()).text().equals(code),
                "Auskommentieren rückgängig");
        var single = EditorText.toggleComment("    x = 1;", 6, 6);
        check(single.text().equals("    // x = 1;") && single.selStart() == 9, single.text() + single.selStart());
        var mixed = EditorText.toggleComment("// a\nb", 0, 6);
        check(mixed.text().equals("// // a\n// b"), "Gemischt wird kommentiert: " + mixed.text());

        var in = EditorText.shiftIndent("a\nb", 0, 3, false);
        check(in.text().equals("    a\n    b"), in.text());
        check(EditorText.shiftIndent(in.text(), 0, in.text().length(), true).text().equals("a\nb"), "Ausrücken");

        String sample = "f(\")\", g[0]) { }";
        check(EditorText.matchBracket(sample, 1) == sample.indexOf(") {"),
                "Klammer in String ignorieren: " + EditorText.matchBracket(sample, 1));
        check(EditorText.matchBracket("{ (a) }", 0) == 6 && EditorText.matchBracket("{ (a) }", 6) == 0, "Paar {}");
        check(EditorText.matchBracket("{ // }\n", 0) == -1, "Klammer im Kommentar ignorieren");
        check(EditorText.matchBracket("((", 0) == -1, "Ungepaarte Klammer");
        check(EditorText.bracketNear("a(b)", 2) == 1 && EditorText.bracketNear("a(b)", 4) == 3, "Klammer am Cursor");

        check(EditorText.findAll("Aa aA a", "a", false).equals(List.of(0, 1, 3, 4, 6)), "Suchen ohne Groß/Klein");
        check(EditorText.findAll("Aa aA a", "a", true).equals(List.of(1, 3, 6)), "Suchen mit Groß/Klein");
        var replaced = EditorText.replaceAll("x = x + x", "x", "wert", true);
        check(replaced.text().equals("wert = wert + wert") && replaced.count() == 3, replaced.text());
    }

    private static Step step(String file, int line, int depth) {
        var stack = new ArrayList<String>();
        for (int i = 0; i < depth; i++) stack.add("m() · Z. " + line);
        return new Step(line, "m", stack, List.of(), GraphState.EMPTY, file);
    }

    private static void navigation() {
        // Tiefe: 1 1 2 2 1 1 2 1
        var steps = List.of(step("A.java", 1, 1), step("A.java", 2, 1), step("B.java", 5, 2), step("B.java", 6, 2),
                step("A.java", 3, 1), step("A.java", 4, 1), step("B.java", 5, 2), step("A.java", 9, 1));
        check(StepNavigator.into(steps, 1) == 2, "F11 geht in die Methode hinein");
        check(StepNavigator.over(steps, 1) == 4, "F10 überspringt den Aufruf: " + StepNavigator.over(steps, 1));
        check(StepNavigator.over(steps, 2) == 3, "F10 innerhalb der Methode");
        check(StepNavigator.over(steps, 7) == 7 && StepNavigator.into(steps, 7) == 7, "Ende bleibt am Ende");
        check(StepNavigator.backOver(steps, 4) == 1, "Shift+F10 zurück über den Aufruf");
        var stops = Set.of(StepNavigator.key("B.java", 5));
        check(StepNavigator.breakpoint(steps, 0, stops, true) == 2, "Haltepunkt vorwärts");
        check(StepNavigator.breakpoint(steps, 2, stops, true) == 6, "nächster Haltepunkt");
        check(StepNavigator.breakpoint(steps, 6, stops, true) == -1, "kein weiterer Haltepunkt");
        check(StepNavigator.breakpoint(steps, 6, stops, false) == 2, "Haltepunkt rückwärts");
        check(StepNavigator.breakpoint(steps, 0, Set.of(), true) == -1, "ohne Haltepunkte");
        // int z = f(g(x)); in Zeile 5: Zeile 5, g (Tiefe 2), Zeile 5, f (Tiefe 2), Zeile 5, dann Zeile 6
        var calls = List.of(step("A.java", 4, 1), step("A.java", 5, 1), step("B.java", 1, 2), step("A.java", 5, 1),
                step("B.java", 8, 2), step("A.java", 5, 1), step("A.java", 6, 1));
        check(StepNavigator.over(calls, 1) == 6, "F10 bleibt nicht dreimal in Zeile 5: " + StepNavigator.over(calls, 1));
        check(StepNavigator.over(calls, 0) == 1, "F10 auf die Zeile");
        check(StepNavigator.backOver(calls, 6) == 1, "Shift+F10 zurück zum Beginn der Zeile 5: "
                + StepNavigator.backOver(calls, 6));
        var line5 = Set.of(StepNavigator.key("A.java", 5));
        check(StepNavigator.breakpoint(calls, 0, line5, true) == 1, "Haltepunkt trifft Zeile 5");
        check(StepNavigator.breakpoint(calls, 1, line5, true) == -1, "Haltepunkt nach Rückkehr nicht erneut");
        check(StepNavigator.breakpoint(calls, 3, line5, true) == -1, "auch mitten in der Zeile nicht erneut");
        check(StepNavigator.breakpoint(calls, 6, line5, false) == 1, "rückwärts zum Beginn der Zeile");
        check(StepNavigator.breakpoint(calls, 5, line5, false) == -1, "rückwärts nicht in dieselbe Ausführung");
    }

    private static void press(javax.swing.JComponent component, String name) {
        var action = component.getActionMap().get(name);
        check(action != null, "Aktion fehlt: " + name);
        action.actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, name));
    }

    private static void editor() {
        var changes = new int[1];
        var editor = new CodeEditor(() -> changes[0]++);
        var pane = editor.textPane();
        editor.source("class A {\n    void f() {\n        int x = 1;\n    }\n}\n");

        pane.setCaretPosition(editor.source().indexOf("int x = 1;") + "int x = 1;".length());
        press(pane, "enter");
        check(editor.source().contains("int x = 1;\n        \n    }"), "Enter übernimmt Einrückung: " + editor.source());
        pane.setCaretPosition(editor.source().indexOf("void f() {") + "void f() {".length());
        press(pane, "enter");
        check(editor.source().contains("void f() {\n        \n        int x"), "Einrückung nach {");

        editor.source("a\nb\n");
        pane.select(0, 3);
        press(pane, "comment");
        check(editor.source().equals("// a\n// b\n"), "Kommentieren: " + editor.source());
        press(pane, "comment");
        check(editor.source().equals("a\nb\n"), "Entkommentieren: " + editor.source());
        press(pane, "undo");
        check(editor.source().equals("// a\n// b\n"), "Undo nach Kommentieren (ein Schritt): " + editor.source());
        press(pane, "redo");
        check(editor.source().equals("a\nb\n"), "Redo");

        editor.source("x\n");
        pane.setCaretPosition(1);
        press(pane, "tab");
        check(editor.source().startsWith("x" + "   " + "\n"), "Tab springt zur nächsten Stufe: '" + editor.source() + "'");

        editor.source("1\n2\n3\n4\n");
        editor.toggleBreakpoint(3);
        check(editor.breakpoints().equals(Set.of(3)), "Haltepunkt gesetzt");
        pane.setCaretPosition(0);
        pane.replaceSelection("0\n");
        check(editor.breakpoints().equals(Set.of(4)), "Haltepunkt wandert mit der Zeile: " + editor.breakpoints());
        editor.toggleBreakpoint(4);
        check(editor.breakpoints().isEmpty(), "Haltepunkt entfernt");
        pane.setCaretPosition(0);
        press(pane, "breakpoint");
        check(editor.breakpoints().equals(Set.of(1)), "F9 setzt Haltepunkt");

        editor.errors(Map.of(2, "Beispielfehler"));
        check(editor.errorLines().equals(Set.of(2)), "Fehlerzeile markiert");
        editor.errors(Map.of());
        check(editor.errorLines().isEmpty(), "Fehlermarkierung entfernt");

        editor.fontSize(20);
        check(editor.fontSize() == 20 && pane.getFont().getSize() == 20, "Schriftgröße");
        editor.fontSize(500);
        check(editor.fontSize() == 48, "Schriftgröße begrenzt");

        var find = new FindBar(() -> editor);
        editor.source("alt neu alt");
        find.query("alt", "neu");
        check(find.find(true) && pane.getSelectionStart() == 0, "Erster Treffer");
        check(find.find(true) && pane.getSelectionStart() == 8, "Zweiter Treffer");
        check(find.find(true) && pane.getSelectionStart() == 0, "Umbruch zum Anfang");
        check(find.find(false) && pane.getSelectionStart() == 8, "Rückwärts");
    }

    private static void project() throws Exception {
        Path dir = Files.createTempDirectory("codeatlas-projekt");
        try {
            Files.writeString(dir.resolve("Main.java"), "public class Main {\n    public static void main(String[] a) {\n        new Hilfe().los();\n    }\n}\n");
            Files.createDirectories(dir.resolve("modell"));
            Files.writeString(dir.resolve("modell/Hilfe.java"), "package modell;\npublic class Hilfe { }\n");
            Files.createDirectories(dir.resolve("build"));
            Files.writeString(dir.resolve("build/Ignoriert.java"), "class Ignoriert {}");
            Files.writeString(dir.resolve("Notizen.txt"), "kein Java");
            int[] structure = {0};
            var pane = new ProjectPane(() -> {}, () -> structure[0]++, () -> {});
            pane.loadFolder(dir);
            check(pane.files().keySet().equals(java.util.Set.of("Main.java", "modell/Hilfe.java")), "Dateien: " + pane.files().keySet());
            check(pane.mainFile().equals("Main.java") && pane.mainCandidates().equals(List.of("Main.java")), "Main erkannt");
            check(pane.multiFile() && pane.describe().contains("2 Dateien") && pane.describe().contains("Main.java"), pane.describe());
            check(structure[0] > 0, "Strukturänderung gemeldet");

            pane.addFile("Konto.java", EditorMenus.template("Konto.java"));
            check(pane.files().containsKey("Konto.java") && pane.currentPath().equals("Konto.java"), "Neue Datei geöffnet");
            check(EditorMenus.template("a/b/C.java").startsWith("package a.b;"), "Vorlage mit Paket");
            check(pane.dirty(), "Neue Datei ist ungespeichert");
            pane.saveAll();
            check(!pane.dirty() && Files.exists(dir.resolve("Konto.java")), "Alle speichern");

            pane.mainFile("Konto.java");
            check(pane.mainFile().equals("Konto.java"), "Main wählbar");
            pane.renameFile("Konto.java", "Girokonto.java");
            check(pane.files().containsKey("Girokonto.java") && pane.mainFile().equals("Girokonto.java"), "Umbenennen übernimmt Main");
            pane.removeFile("Girokonto.java");
            check(!pane.files().containsKey("Girokonto.java") && pane.mainFile().equals("Main.java"), "Entfernen: " + pane.mainFile());

            pane.editor("modell/Hilfe.java").toggleBreakpoint(2);
            check(pane.breakpoints().equals(Set.of("modell/Hilfe.java:2")), "Haltepunkt-Schlüssel: " + pane.breakpoints());
            pane.highlight("modell/Hilfe.java", 2);
            check(pane.currentPath().equals("modell/Hilfe.java"), "Schritt in anderer Datei zeigt deren Tab");

            check(ProjectPane.validate("", Set.of()) != null && ProjectPane.validate("1A.java", Set.of()) != null
                    && ProjectPane.validate("../x.java", Set.of()) != null
                    && ProjectPane.validate("Main.java", Set.of("Main.java")) != null
                    && ProjectPane.validate("Neu.txt", Set.of()) != null
                    && ProjectPane.validate("ok/Neu.java", Set.of()) == null, "Dateinamen prüfen");
        } finally {
            try (var paths = Files.walk(dir)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void check(boolean passed, String details) {
        if (!passed) throw new AssertionError(details);
    }
}
