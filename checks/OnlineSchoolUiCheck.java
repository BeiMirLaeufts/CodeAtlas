package codeatlas.school;

import codeatlas.school.online.Accounts;
import codeatlas.school.online.Assignment;
import codeatlas.school.online.OnlineSchoolCheck.MockGitHub;
import codeatlas.school.online.Security;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Abnahmetest der Oberfläche des Online-Schulmodus (headless, mit dem Mock-GitHub-Server aus OnlineSchoolCheck):
 * Einrichtungsassistent, Konten, Veröffentlichen, Anmeldung (falsches Passwort, Passwortwechsel-Pflicht), Aufgabe öffnen,
 * Tests, Abgabe, Auswertung, Rückmeldung, Offline-Warteschlange, Reaktionsfähigkeit (kein Netzwerk im Ereignisthread)
 * und Bildschirmfotos in Dunkel und Hell (Ordner mit -Dschool.shots=... wählbar).
 */
public class OnlineSchoolUiCheck {
    private static final String TOKEN = "github_pat_UITEST_1234567890abcdef";
    private static final String TEACHER_PW = "Lehrer-Passwort-123";
    private static final String NEW_PW = "Mein-Neues-Passwort-9";
    private static final String CORRECT = """
            import java.util.Scanner;
            public class Main {
                public static void main(String[] args) {
                    Scanner in = new Scanner(System.in);
                    int a = in.nextInt();
                    int b = in.nextInt();
                    System.out.println(a + b);
                }
            }
            """;
    private static final String STARTER = """
            public class Main {
                public static void main(String[] args) {
                    // TODO: zwei Zahlen lesen und die Summe ausgeben
                }
            }
            """;

    private static final List<String> secrets = new ArrayList<>();
    private static final List<String> seen = new ArrayList<>();
    private static Path shots;

    /** Der Editor der Hauptoberfläche, nachgebildet. */
    static final class FakeHost implements SchoolHost {
        volatile String source = "";
        volatile String file = "Main.java";

        @Override
        public String source() {
            return source;
        }

        @Override
        public String fileName() {
            return file;
        }

        @Override
        public void loadSource(String newSource, String fileName) {
            source = newSource;
            file = fileName;
        }

        @Override
        public boolean confirmReplace() {
            return true;
        }
    }

    // ------------------------------------------------------------------ Hilfen

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void ok(String what) {
        System.out.println("ok  " + what);
    }

    private static void edt(Runnable run) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) run.run();
        else SwingUtilities.invokeAndWait(run);
    }

    private static <T> T edtGet(java.util.function.Supplier<T> supplier) throws Exception {
        var result = new Object[1];
        edt(() -> result[0] = supplier.get());
        @SuppressWarnings("unchecked") T value = (T) result[0];
        return value;
    }

    /** Wartet, bis keine Hintergrundarbeit mehr läuft und die Ergebnisse im Ereignisthread angekommen sind. */
    private static void settle() throws Exception {
        int calm = 0;
        long end = System.currentTimeMillis() + 90_000;
        while (calm < 3) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("Hintergrundarbeit endet nicht (" + Async.RUNNING.get() + " Aufträge)");
            }
            Thread.sleep(25);
            edt(() -> { });
            calm = Async.RUNNING.get() == 0 ? calm + 1 : 0;
        }
    }

    private static void waitFor(BooleanSupplier condition, String what) throws Exception {
        long end = System.currentTimeMillis() + 90_000;
        while (!edtGet(condition::getAsBoolean)) {
            if (System.currentTimeMillis() > end) throw new AssertionError("Zeitüberschreitung: " + what);
            Thread.sleep(40);
        }
    }

    private static void see(String text) {
        if (text != null) seen.add(text);
    }

    private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> match) {
        for (Component component : parent.getComponents()) {
            if (type.isInstance(component) && match.test(type.cast(component))) return type.cast(component);
            if (component instanceof Container group) {
                T child = find(group, type, match);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static JButton button(Container parent, String title) {
        JButton found = find(parent, JButton.class, b -> b.getText().equals(title));
        if (found == null) throw new AssertionError("Schaltfläche fehlt: " + title);
        return found;
    }

    private static boolean hasButton(Container parent, String title) {
        return find(parent, JButton.class, b -> b.getText().equals(title)) != null;
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) if (child instanceof Container c) layout(c);
    }

    private static void shot(String name, Container component, int width, int height) throws Exception {
        edt(() -> {
            component.setSize(width, height);
            layout(component);
            layout(component);
            sweep(component);
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            component.printAll(g);
            g.dispose();
            try {
                ImageIO.write(image, "png", shots.resolve(name + "_" + (light ? "hell" : "dunkel") + ".png").toFile());
            } catch (IOException exception) {
                throw new java.io.UncheckedIOException(exception);
            }
        });
    }

    private static boolean light;

    /** Sammelt alle sichtbaren Texte (außer Klassencode und Passwortfeldern) zur Prüfung auf Geheimnisse. */
    private static void sweep(Component component) {
        if (component instanceof javax.swing.JPasswordField) return;
        String text = null;
        if (component instanceof javax.swing.JLabel label) text = label.getText();
        else if (component instanceof AbstractButton button) text = button.getText();
        else if (component instanceof javax.swing.text.JTextComponent area) text = area.getText();
        if (text != null && !text.startsWith("CA1-") && !text.contains("Klassencode:   CA1-")) see(text);
        if (component instanceof Container container) for (Component child : container.getComponents()) sweep(child);
    }

    /** Bildschirmfoto in beiden Designs. */
    private static void shots(String name, Container component, int width, int height) throws Exception {
        shot(name, component, width, height);
        edt(() -> {
            codeatlas.ui.Look.setLight(true, component);
            light = true;
        });
        shot(name, component, width, height);
        edt(() -> {
            codeatlas.ui.Look.setLight(false, component);
            light = false;
        });
    }

    private static SchoolPanel openPanel(FakeHost host, JPanel[] holderOut) throws Exception {
        var panel = new SchoolPanel[1];
        edt(() -> {
            var holder = new JPanel(new BorderLayout());
            holder.setSize(380, 620);
            panel[0] = new SchoolPanel(host, LocalFolderBackend.standard());
            holder.add(panel[0], BorderLayout.CENTER);
            layout(holder);
            if (holderOut != null) holderOut[0] = holder;
        });
        return panel[0];
    }

    private static void loginAs(SchoolPanel panel, String code, String user, String password) throws Exception {
        edt(() -> {
            OnlineLogin login = panel.loginView();
            check(login != null, "Anmeldeseite fehlt");
            login.code.setText(code);
            login.user.setText(user);
            login.password.setText(password);
            login.login.doClick();
        });
        settle();
    }

    /** Misst, ob der Ereignisthread während einer langsamen Netzwerkantwort weiterläuft. */
    static final class EdtWatch {
        private volatile long last;
        volatile long maxGap;
        volatile int ticks;
        private final javax.swing.Timer timer = new javax.swing.Timer(10, event -> {
            long now = System.nanoTime();
            if (last != 0) maxGap = Math.max(maxGap, (now - last) / 1_000_000);
            last = now;
            ticks++;
        });

        void start() {
            last = 0;
            maxGap = 0;
            ticks = 0;
            timer.start();
        }

        void stop() {
            timer.stop();
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    // ------------------------------------------------------------------ Ablauf

    public static void main(String[] args) throws Exception {
        Path home = Files.createTempDirectory("codeatlas-onlineui-");
        System.setProperty("codeatlas.home", home.resolve("nutzer").toString());
        String shotsDir = System.getProperty("school.shots");
        shots = shotsDir != null ? Path.of(shotsDir) : home.resolve("shots");
        Files.createDirectories(shots);
        Security.forTests();
        Security.maxFailures = 50;
        var mock = new MockGitHub();
        mock.start();
        mock.validToken = TOKEN;
        OnlinePrefs.apiBase = mock.url();
        secrets.addAll(List.of(TOKEN, TEACHER_PW, NEW_PW));
        try {
            run(home, mock);
            for (String text : seen) {
                for (String secret : secrets) check(!text.contains(secret), "Geheimnis in einer Anzeige: " + text.replace(secret, "***"));
            }
            check(Async.RUNNING.get() == 0, "Hintergrundaufträge laufen noch");
            System.out.println("OnlineSchoolUiCheck: alle Prüfungen bestanden (" + seen.size() + " Anzeigen auf Geheimnisse geprüft)");
        } finally {
            mock.stop();
            if (shotsDir == null) deleteTree(home);
            else deleteTree(home.resolve("nutzer"));
        }
    }

    private static void run(Path home, MockGitHub mock) throws Exception {
        var host = new FakeHost();
        var holder = new JPanel[1];
        var sHolder = new JPanel[1];
        SchoolPanel teacherPanel = openPanel(host, holder);

        // ---- Modus wählen: lokal bleibt wie bisher, online führt zur Anmeldung
        edt(() -> {
            check(hasButton(teacherPanel, "Weiter") && find(teacherPanel, javax.swing.JComboBox.class, c -> true) != null,
                    "Profilkarte mit Rolle fehlt");
            check(find(teacherPanel, javax.swing.JRadioButton.class, r -> r.getText().startsWith("Lokal")) != null
                    && find(teacherPanel, javax.swing.JRadioButton.class, r -> r.getText().startsWith("Klasse online")) != null,
                    "Moduswahl fehlt");
        });
        shots("00_modus", holder[0], 380, 620);
        edt(() -> {
            find(teacherPanel, javax.swing.JRadioButton.class, r -> r.getText().startsWith("Klasse online")).doClick();
            button(teacherPanel, "Weiter").doClick();
            check(teacherPanel.loginView() != null, "Anmeldeseite erscheint nicht");
            check(OnlinePrefs.load().online(), "Moduswahl wird nicht gemerkt");
        });
        ok("Moduswahl lokal/online, Entscheidung gemerkt");

        // ---- Klassencode: Rückmeldung zur Prüfziffer
        edt(() -> {
            OnlineLogin login = teacherPanel.loginView();
            login.code.setText("CA1-abc");
            see(login.codeHintText());
            check(login.codeHintText().contains("unvollständig") || login.codeHintText().contains("Prüfziffer"), "Hinweis zum Code: " + login.codeHintText());
            login.code.setText("CA1-QUJDREVGRw-ABCD");
            check(login.codeHintText().contains("Prüfziffer"), "Prüfziffer-Fehler: " + login.codeHintText());
            login.code.setText("");
            login.attempt();
            see(login.busy.message());
            check(login.busy.message().contains("Klassencode"), "Leerer Klassencode: " + login.busy.message());
        });
        shots("01_anmeldung", holder[0], 380, 620);

        // ---- Speicherort wählen (Ordner) mit Datenschutz-Hinweis
        var storageHolder = new StorageSetup[1];
        var storageDone = new Object[1];
        edt(() -> storageHolder[0] = new StorageSetup((access, pw) -> storageDone[0] = access, () -> storageDone[0] = "github", () -> { }));
        StorageSetup storage = storageHolder[0];
        Path sharedFolder = Files.createDirectories(home.resolve("netzlaufwerk"));
        edt(() -> {
            check(StorageSetup.EXPLAIN.contains("US-Anbieter") && StorageSetup.EXPLAIN.contains("Datenschutzbeauftragten"), "Erklärung Speicherort");
            check(storage.webdav.isSelected() && !storage.finish.isEnabled(), "WebDAV vorausgewählt, Fertig gesperrt");
            storage.github.doClick();
            check(storage.finish.isEnabled() && storage.finish.getText().contains("GitHub"), "GitHub führt in den Assistenten");
            storage.folder.doClick();
            storage.path.setText(sharedFolder.toString());
            storage.className.setText("Informatik Q1");
            storage.password.setText(TEACHER_PW);
            storage.repeat.setText(TEACHER_PW);
            storage.setup.doClick();
        });
        waitFor(() -> storage.access() != null, "Ordner einrichten");
        edt(() -> {
            check(storage.classCode.getText().startsWith("CA2-") && storage.finish.isEnabled(), "Ordner-Klassencode");
            storage.finish.doClick();
            check(storageDone[0] instanceof codeatlas.school.online.ClassAccess, "Fertig liefert Zugang");
        });
        shots("02a_speicherort", storage, 640, 720);
        ok("Speicherort: Erklärung, Ordner einrichten, CA2-Klassencode");

        // ---- Einrichtungsassistent
        var finished = new Object[2];
        var wizardHolder = new OnlineWizard[1];
        edt(() -> wizardHolder[0] = new OnlineWizard((access, pw) -> {
            finished[0] = access;
            finished[1] = pw;
        }, () -> finished[0] = "abgebrochen"));
        OnlineWizard wizard = wizardHolder[0];
        shots("02_assistent_schritt1", wizard, 600, 640);
        edt(() -> {
            check(!wizard.next.isEnabled(), "Weiter ohne Token");
            wizard.token.setText("falsches-Token-XYZ");
            wizard.checkToken.doClick();
        });
        settle();
        edt(() -> check(wizard.busy.message().contains("ungültig") || wizard.busy.message().contains("abgelaufen"),
                "falsches Token: " + wizard.busy.message()));
        edt(() -> {
            see(wizard.busy.message());
            wizard.token.setText(TOKEN);
            wizard.checkToken.doClick();
        });
        settle();
        edt(() -> {
            check(wizard.next.isEnabled(), "Token wird nicht akzeptiert");
            wizard.next.doClick();
            check(wizard.step() == 2, "Schritt 2 erwartet");
            wizard.owner.setText("lehrerin");
            wizard.repo.setText("klasse10a");
            mock.publicRepo = true;
            wizard.checkRepo.doClick();
        });
        settle();
        edt(() -> check(!wizard.next.isEnabled(), "Öffentliches Repository darf nicht weiterführen"));
        shots("03_assistent_schritt2_oeffentlich", wizard, 600, 640);
        edt(() -> {
            mock.publicRepo = false;
            wizard.checkRepo.doClick();
        });
        settle();
        edt(() -> {
            check(wizard.next.isEnabled(), "Repository-Prüfung bestanden, Weiter gesperrt");
            wizard.next.doClick();
            check(wizard.step() == 3, "Schritt 3 erwartet");
        });
        edt(() -> {
            wizard.className.setText("Klasse 10a");
            wizard.password.setText("kurz");
            wizard.repeat.setText("kurz");
            wizard.setUp();
            check(wizard.access() == null, "Zu kurzes Passwort wurde akzeptiert");
            wizard.password.setText(TEACHER_PW);
            wizard.repeat.setText(TEACHER_PW + "x");
            wizard.setUp();
            check(wizard.access() == null, "Ungleiche Passwörter akzeptiert");
            wizard.repeat.setText(TEACHER_PW);
            wizard.setUp();
        });
        settle();
        Path keyCopy = home.resolve("schluessel-sicherung.json");
        Path codeText = home.resolve("klassencode.txt");
        edt(() -> {
            check(wizard.access() != null, "Einrichtung fehlgeschlagen: " + wizard.busy.message());
            check(wizard.exportKeyTo(keyCopy), "Schlüsseldatei sichern");
            check(Files.isRegularFile(keyCopy), "Schlüsseldatei fehlt");
            try {
                check(!Files.readString(keyCopy).contains(TEACHER_PW), "Passwort in der Schlüsseldatei");
            } catch (IOException exception) {
                throw new AssertionError(exception);
            }
            check(wizard.next.isEnabled(), "Weiter nach Einrichtung gesperrt");
        });
        shots("04_assistent_schritt3", wizard, 600, 640);
        edt(() -> wizard.next.doClick());
        edt(() -> {
            check(wizard.step() == 4 && wizard.classCode.getText().startsWith("CA1-"), "Klassencode in Schritt 4");
            check(wizard.saveCodeTo(codeText), "Klassencode als Textdatei");
            check(wizard.busy.message().contains("Gespeichert"), "Meldung nach Speichern");
        });
        shots("05_assistent_schritt4", wizard, 600, 640);
        String classCode = edtGet(() -> wizard.classCode.getText());
        edt(() -> wizard.next.doClick());
        check(finished[0] instanceof codeatlas.school.online.ClassAccess && finished[1] instanceof char[], "Assistent liefert Zugang und Passwort");
        ok("Einrichtungsassistent: Token, Repository (öffentlich abgelehnt), Passwort, Schlüsseldatei, Klassencode");

        // ---- Lehrkraft meldet sich an (erst falsches Passwort)
        loginAs(teacherPanel, classCode, "lehrkraft", "falsch-falsch");
        edt(() -> {
            OnlineLogin login = teacherPanel.loginView();
            see(login.busy.message());
            check(login.busy.message().contains("Benutzername oder Passwort stimmt nicht"), "Meldung falsches Passwort: " + login.busy.message());
        });
        loginAs(teacherPanel, classCode, "lehrkraft", TEACHER_PW);
        edt(() -> check(teacherPanel.onlineTeacher() != null, "Lehrkraftansicht fehlt (Rolle aus dem Konto)"));
        String prefsText = Files.readString(OnlinePrefs.file());
        check(!prefsText.contains(TEACHER_PW) && prefsText.contains("lehrkraft") && prefsText.contains("CA1-"), "Gemerkte Angaben: nur Code und Benutzername");
        OnlineTeacherView teacher = teacherPanel.onlineTeacher();
        ok("Anmeldung: falsches Passwort, Lehrkraft-Login, nur Code/Benutzername gemerkt");

        // ---- Konten
        edt(() -> teacher.classPanel.create("Anna Müller", "anna.mueller", ""));
        settle();
        var annaPw = edtGet(() -> teacher.classPanel.lastShown().get(0).startPassword());
        secrets.add(annaPw);
        edt(() -> {
            check(teacher.classPanel.lastShown().get(0).user().equals("anna.mueller"), "Benutzername übernommen");
            check(teacher.classPanel.infos().size() == 1, "Kontenliste");
        });
        String list = "Name;Benutzer;Passwort\nBob Beispiel;bob\nCarla Cäsar;carla;Start-Passwort-1\nX;a b\n# Kommentar\nDora Dörte\n";
        var preview = OnlineClassPanel.preview(list, Set.of("anna.mueller"));
        check(preview.size() == 4 && preview.get(2).problem().contains("ungültig") && preview.get(3).user().equals("s01"),
                "Importvorschau: " + preview);
        check(OnlineClassPanel.preview("Anna Müller;anna.mueller", Set.of("anna.mueller")).get(0).problem().contains("vergeben"), "Vorschau: doppelt");
        edt(() -> teacher.classPanel.importText(list));
        settle();
        var shown = edtGet(() -> teacher.classPanel.lastShown());
        check(shown.size() == 3, "Import: 3 Konten, war " + shown.size());
        for (var created : shown) secrets.add(created.startPassword());
        String carlaPw = "Start-Passwort-1";
        String bobPw = shown.stream().filter(c -> c.user().equals("bob")).findFirst().orElseThrow().startPassword();
        edt(() -> {
            see(teacher.busy.message());
            check(teacher.busy.message().contains("Zeile 4") && teacher.busy.message().contains("übersprungen"), "Fehlerzeile im Import: " + teacher.busy.message());
            check(teacher.classPanel.infos().size() == 4, "4 Konten");
            teacher.classPanel.select("bob");
            teacher.classPanel.setDisabled("bob", true);
        });
        settle();
        edt(() -> check(OnlineClassPanel.status(teacher.classPanel.infos().stream().filter(i -> i.user().equals("bob")).findFirst().orElseThrow()).equals("gesperrt"), "gesperrt"));
        edt(() -> teacher.classPanel.setDisabled("bob", false));
        settle();
        edt(() -> teacher.classPanel.delete("dora.doerte"));
        settle();
        edt(() -> teacher.classPanel.select("anna.mueller"));
        edt(() -> teacher.tabs.setSelectedIndex(0));
        shots("06_klasse", holder[0], 380, 620);
        var sheets = OnlineSheets.paginate(List.of("A\nA2", "B\nB2", "C\nC2"), 7, 40);
        check(sheets.size() == 2 && sheets.get(0).contains("B") && !sheets.get(0).contains("C"), "Druckseiten je Abschnitt: " + sheets);
        ok("Konten: anlegen, Import mit Vorschau und Fehlerzeile, sperren, löschen, Startpasswörter nur einmalig");

        // ---- Aufgabe anlegen (Entwurf), veröffentlichen (ausgewählte, Frist)
        var tests = List.of(
                new TestSpec("Summe 3 + 4", TestSpec.Kind.AUSGABE, "3\n4\n", "7", 2500),
                new TestSpec("versteckt 10 + 20", TestSpec.Kind.AUSGABE, "10\n20\n", "30", 2500, 2, true));
        Task task = new Task(null, "Summe zweier Zahlen", "Lies zwei Zahlen ein und gib ihre Summe aus.", "Nutze Scanner.", STARTER,
                "Main.java", "", tests);
        edt(() -> teacher.saveTask(task, false, "Aufgabe gespeichert."));
        settle();
        edt(() -> {
            check(teacher.taskRows().size() == 1 && !teacher.taskRows().get(0).published(), "Neue Aufgabe ist ein Entwurf");
            teacher.selectTask(task.id());
            teacher.publish(task, "31.12.", Assignment.everyone());
        });
        settle();
        edt(() -> {
            see(teacher.busy.message());
            check(teacher.busy.message().contains("kein Datum") && !teacher.taskRows().get(0).published(), "Ungültige Frist: " + teacher.busy.message());
            teacher.publish(task, "2099-12-31", Assignment.only(Set.of("anna.mueller", "bob")));
        });
        settle();
        edt(() -> {
            var row = teacher.taskRows().get(0);
            check(row.published() && row.state().contains("2 ausgewählte") && row.task().due().equals("2099-12-31"), "Veröffentlicht: " + row.state());
        });
        edt(() -> teacher.tabs.setSelectedIndex(1));
        shots("07_aufgaben", holder[0], 380, 620);
        edt(() -> teacher.tabs.setSelectedIndex(2));
        ok("Aufgabe: Entwurf, ungültige Frist abgelehnt, veröffentlicht für Auswahl mit Frist");

        // ---- Schüler: falsches Passwort, Pflicht zum Passwortwechsel
        SchoolPanel studentPanel = openPanel(host, sHolder);
        check(edtGet(() -> studentPanel.loginView() != null), "Gemerkter Modus: Schüler-Panel startet bei der Anmeldung");
        check(edtGet(() -> studentPanel.loginView().code.getText().equals(classCode.replaceAll("\\s+", ""))), "Gemerkter Klassencode wird vorbelegt");
        loginAs(studentPanel, classCode, "anna.mueller", "falsches-Passwort");
        edt(() -> {
            see(studentPanel.loginView().busy.message());
            check(studentPanel.loginView().busy.message().equals("Benutzername oder Passwort stimmt nicht."), "Meldung: " + studentPanel.loginView().busy.message());
        });
        loginAs(studentPanel, classCode, "anna.mueller", annaPw);
        edt(() -> check(studentPanel.passwordPage() != null && studentPanel.onlineStudent() == null, "Passwortwechsel ist Pflicht beim ersten Login"));
        shots("08_passwort_pflicht", sHolder[0], 380, 620);
        edt(() -> {
            OnlinePassword page = studentPanel.passwordPage();
            page.first.setText("kurz");
            page.second.setText("kurz");
            page.submit();
            see(page.busy.message());
            check(page.busy.message().contains("mindestens"), "kurzes Passwort: " + page.busy.message());
            page.first.setText(NEW_PW);
            page.second.setText(NEW_PW + "x");
            page.submit();
            check(page.busy.message().contains("nicht gleich"), "ungleiche Passwörter");
            page.second.setText(NEW_PW);
            page.submit();
        });
        settle();
        edt(() -> check(studentPanel.onlineStudent() != null, "Schüleransicht nach Passwortwechsel: " + (studentPanel.passwordPage() == null ? "" : studentPanel.passwordPage().busy.message())));
        OnlineStudentView student = studentPanel.onlineStudent();
        edt(() -> {
            check(student.taskCount() == 1, "Schüler sieht die zugewiesene Aufgabe");
            check(student.statusOf(task.id()).equals("neu"), "Status neu: " + student.statusOf(task.id()));
            check(!student.offline(), "online");
        });
        ok("Schüler: falsches Passwort, Pflicht-Passwortwechsel, Aufgabenliste");

        // ---- Aufgabe öffnen, Tests, Abgabe
        edt(() -> {
            student.select(task.id());
            student.openSelected();
            check(host.source().equals(STARTER) && host.fileName().equals("Main.java"), "Startcode im Editor");
            check(student.statusOf(task.id()).equals("in Arbeit"), "Status in Arbeit");
            check(student.descriptionShown().contains("Summe"), "Beschreibung im Panel");
            host.source = "public class Main { public static void main(String[] a) { System.out.println(1); } }";
            student.runTests();
        });
        waitFor(() -> !student.summaryText().startsWith("Tests laufen") && !student.summaryText().startsWith("Noch nicht"), "Tests (falsch)");
        edt(() -> {
            check(student.resultsText().contains("✘"), "Falsche Lösung: Test schlägt fehl: " + student.resultsText());
            check(student.resultsText().contains("Test 1") && !student.resultsText().contains("versteckt 10"), "Versteckter Test erscheint nicht im Klartext");
            host.source = CORRECT;
            student.runTests();
        });
        waitFor(() -> student.resultsText().contains("✔"), "Tests (richtig)");
        edt(() -> student.submit());
        settle();
        edt(() -> {
            see(student.busy.message());
            check(student.lastSent().equals("gesendet") && student.busy.message().contains("letzte Version"), "Abgabe gesendet: " + student.busy.message());
            check(student.statusOf(task.id()).equals("abgegeben"), "Status abgegeben");
            host.source = CORRECT + "\n// zweite Version\n";
            student.submit();
        });
        settle();
        shots("09_schueler", sHolder[0], 380, 620);
        ok("Schüler: Aufgabe öffnen, Tests (richtig/falsch), mehrfach abgeben");

        // ---- Lehrkraft sieht Abgabe, wertet aus, sendet Rückmeldung
        // Eine beschädigte Abgabe von bob zusätzlich (Warnsymbol)
        byte[] garbage = "kaputt".getBytes();
        String bad = "submissions/" + task.id() + "/bob/20990101T000000000.casub.enc";
        mock.files.put(bad, garbage);
        mock.shas.put(bad, MockGitHub.gitSha(garbage));
        edt(() -> teacher.loadRows(null));
        settle();
        edt(() -> {
            check(teacher.rows().size() == 2, "Zwei Abgaben (anna, bob): " + teacher.rows().size());
            var anna = teacher.rows().stream().filter(r -> r.user.equals("anna.mueller")).findFirst().orElseThrow();
            var bob = teacher.rows().stream().filter(r -> r.user.equals("bob")).findFirst().orElseThrow();
            check(anna.statusText().equals("OK") && anna.name.equals("Anna Müller"), "Anna OK");
            check(bob.statusText().startsWith("⚠") && !bob.evaluable(), "Beschädigte Abgabe mit Warnsymbol: " + bob.statusText());
            teacher.select("bob");
            see(teacher.detailShown());
            check(teacher.detailShown().contains("nicht lesbar"), "Warntext: " + teacher.detailShown());
            teacher.select("anna.mueller");
            teacher.evaluateAll();
        });
        waitFor(() -> teacher.rows().stream().filter(r -> r.user.equals("anna.mueller")).findFirst().orElseThrow().outcome != null && !teacher.running(), "Auswertung");
        settle();
        edt(() -> {
            var anna = teacher.rows().stream().filter(r -> r.user.equals("anna.mueller")).findFirst().orElseThrow();
            check(anna.outcome.passed() == 2 && anna.outcome.total() == 2, "Auswertung inkl. versteckter Tests: " + anna.testsText());
            check(anna.suggestion(task) == 1, "Notenvorschlag 1");
            check(teacher.detailShown().contains("2/2") || teacher.detailShown().contains("bestanden"), "Auswertung im Detail");
        });
        waitFor(() -> teacher.historyShown().contains("Version"), "Historie");
        edt(() -> check(teacher.historyShown().split("\n").length >= 2, "Historie: " + teacher.historyShown()));
        edt(() -> {
            teacher.typeFeedback("1", "Sehr gut gelöst!");
            teacher.sendFeedback();
        });
        settle();
        edt(() -> {
            see(teacher.busy.message());
            check(teacher.busy.message().contains("gesendet"), "Rückmeldung gesendet: " + teacher.busy.message());
        });
        shots("10_abgaben", holder[0], 380, 620);
        edt(() -> {
            student.refresh(null);
        });
        settle();
        edt(() -> {
            check(student.statusOf(task.id()).equals("Rückmeldung da"), "Status Rückmeldung da");
            check(student.feedbackShown().contains("Sehr gut gelöst") && student.feedbackShown().contains("Note: 1"), "Rückmeldung beim Schüler: " + student.feedbackShown());
        });
        ok("Lehrkraft: Abgaben mit Prüfstatus (Warnsymbol), Auswertung, Historie, Rückmeldung; Schüler liest sie");

        // ---- Sichtbarkeit: Carla bekommt die Aufgabe nicht
        SchoolPanel carlaPanel = openPanel(host, null);
        loginAs(carlaPanel, classCode, "carla", carlaPw);
        edt(() -> {
            OnlinePassword page = carlaPanel.passwordPage();
            check(page != null, "Carla: Passwortwechsel");
            page.first.setText(NEW_PW + "c");
            page.second.setText(NEW_PW + "c");
            page.submit();
        });
        settle();
        edt(() -> check(carlaPanel.onlineStudent() != null && carlaPanel.onlineStudent().taskCount() == 0, "Nicht zugewiesene Aufgabe bleibt unsichtbar"));

        // ---- Offline: Warteschlange
        mock.stop();
        edt(() -> {
            host.source = CORRECT + "\n// dritte Version (offline)\n";
            student.submit();
        });
        settle();
        edt(() -> {
            see(student.busy.message());
            check(student.lastSent().equals("wartet") && student.pending() == 1, "Offline: Abgabe wartet");
            check(student.busy.message().contains("Kein Internet"), "Offline-Meldung: " + student.busy.message());
            check(studentPanel.unsentWarning() != null && studentPanel.unsentWarning().contains("nicht gesendet"), "Warnung beim Schließen");
            student.refresh(null);
        });
        settle();
        edt(() -> {
            check(student.offline() && student.taskCount() == 1, "Offline: gecachte Aufgabe bleibt sichtbar");
            check(hasButton(student, "Jetzt senden") && button(student, "Jetzt senden").isVisible(), "Jetzt senden sichtbar");
        });
        edt(() -> {
            var page = (javax.swing.JScrollPane) student.getComponent(1);
            check(page.getViewport().getViewPosition().y == 0, "Hinweistexte scrollen die Schüleransicht: y=" + page.getViewport().getViewPosition().y);
        });
        shots("11_schueler_offline", sHolder[0], 380, 620);
        mock.start();
        edt(() -> student.flush());
        settle();
        edt(() -> {
            check(student.pending() == 0 && studentPanel.unsentWarning() == null, "Warteschlange leer nach Senden");
            student.refresh(null);
        });
        settle();
        edt(() -> check(!student.offline(), "wieder online"));
        long versions = mock.files.keySet().stream().filter(p -> p.startsWith("submissions/" + task.id() + "/anna.mueller/")).count();
        check(versions == 3, "Drei Versionen im Repository: " + versions);
        ok("Offline: Warteschlange, gecachte Aufgaben, Warnung beim Schließen, Jetzt senden");

        // ---- Zurückziehen
        edt(() -> teacher.unpublish(task.id()));
        settle();
        edt(() -> {
            check(!teacher.taskRows().get(0).published(), "Zurückgezogen");
            student.refresh(null);
        });
        settle();
        edt(() -> check(student.taskCount() == 0, "Zurückgezogene Aufgabe verschwindet beim Schüler"));

        // ---- Reaktionsfähigkeit: langsame Antworten blockieren den Ereignisthread nicht
        var watch = new EdtWatch();
        mock.delayMs = 500;
        watch.start();
        edt(() -> teacher.refreshTasks(null));
        Thread.sleep(150);
        edt(() -> check(teacher.busy.busy(), "Fortschrittsanzeige während der Wartezeit"));
        settle();
        watch.stop();
        check(watch.ticks > 40 && watch.maxGap < 400, "Aufgaben laden blockiert den Ereignisthread (Ticks " + watch.ticks + ", größte Lücke " + watch.maxGap + " ms)");
        System.out.println("    Aufgaben laden: " + watch.ticks + " Ereignisse, größte Lücke " + watch.maxGap + " ms");
        watch.start();
        edt(() -> student.refresh(null));
        settle();
        watch.stop();
        check(watch.ticks > 20 && watch.maxGap < 400, "Aktualisieren blockiert den Ereignisthread (Ticks " + watch.ticks + ", Lücke " + watch.maxGap + " ms)");
        System.out.println("    Aktualisieren: " + watch.ticks + " Ereignisse, größte Lücke " + watch.maxGap + " ms");
        // Anmeldung mit Verzögerung, danach Abbrechen
        SchoolPanel slow = openPanel(host, null);
        watch.start();
        edt(() -> {
            OnlineLogin login = slow.loginView();
            login.code.setText(classCode);
            login.user.setText("carla");
            login.password.setText(NEW_PW + "c");
            login.login.doClick();
            check(!login.login.isEnabled() && login.busy.busy(), "Anmelden gesperrt, Fortschritt sichtbar");
        });
        settle();
        watch.stop();
        check(slow.onlineStudent() != null && watch.ticks > 40 && watch.maxGap < 400, "Anmeldung blockiert den Ereignisthread (Ticks " + watch.ticks + ", Lücke " + watch.maxGap + " ms)");
        System.out.println("    Anmeldung: " + watch.ticks + " Ereignisse, größte Lücke " + watch.maxGap + " ms");
        SchoolPanel cancelled = openPanel(host, null);
        edt(() -> {
            OnlineLogin login = cancelled.loginView();
            login.code.setText(classCode);
            login.user.setText("carla");
            login.password.setText("irgendwas-falsch");
            login.login.doClick();
            login.busy.cancelNow();
            check(login.login.isEnabled() && !login.busy.busy(), "Abbrechen gibt die Anmeldung frei");
        });
        Thread.sleep(2500);
        edt(() -> check(cancelled.loginView() != null && cancelled.onlineStudent() == null, "Abgebrochene Anmeldung bleibt ohne Folgen"));
        mock.delayMs = 0;
        settle();
        ok("Reaktionsfähigkeit: kein Netzwerkaufruf im Ereignisthread (500 ms Verzögerung), Abbrechen");

        // ---- Schlüssel auf zweitem Rechner: Import
        Path keyFile = codeatlas.school.online.TeacherSetup.keyFile(teacher.accessForTest());
        byte[] keyBytes = Files.readAllBytes(keyFile);
        Files.delete(keyFile);
        SchoolPanel second = openPanel(host, null);
        loginAs(second, classCode, "lehrkraft", TEACHER_PW);
        edt(() -> {
            OnlineLogin login = second.loginView();
            see(login.busy.message());
            check(login.importKey.isVisible(), "Schlüsselimport wird angeboten: " + login.busy.message());
            check(login.importKeyFrom(keyCopy), "Schlüsseldatei importieren");
        });
        loginAs(second, classCode, "lehrkraft", TEACHER_PW);
        edt(() -> check(second.onlineTeacher() != null, "Lehrkraft-Login nach Schlüsselimport"));
        check(java.util.Arrays.equals(keyBytes, Files.readAllBytes(keyFile)), "Schlüsseldatei identisch");
        ok("Zweiter Rechner: Schlüsseldatei importieren, anmelden");

        // ---- Abmelden, Skalierung 200 %
        edt(() -> {
            button(studentPanel, "Abmelden").doClick();
            check(studentPanel.loginView() != null, "Abmelden führt zur Anmeldung");
        });
        loginAs(studentPanel, classCode, "anna.mueller", NEW_PW);
        edt(() -> check(studentPanel.onlineStudent() != null, "Anmeldung mit neuem Passwort"));
        shot("12_schueler_skaliert", scaled(sHolder[0]), 760, 1100);
        for (String text : List.of(edtGet(() -> studentPanel.onlineStudent().busy.message()))) see(text);
        ok("Abmelden, Anmeldung mit eigenem Passwort, 200-%-Ansicht");

        // alles aufräumen
        edt(() -> {
            codeatlas.ui.Look.setScale(1.0, sHolder[0]);
        });
    }

    private static Container scaled(JPanel holder) throws Exception {
        edt(() -> codeatlas.ui.Look.setScale(2.0, holder));
        return holder;
    }
}
