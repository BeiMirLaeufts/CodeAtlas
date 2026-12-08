package codeatlas.school;

import codeatlas.school.online.GitHubStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Merkt sich die Wahl "Lokal" oder "Klasse online" sowie den zuletzt genutzten Klassencode und Benutzernamen
 * (~/.codeatlas/school/online-prefs.properties). Passwörter werden nie gespeichert. Der Klassencode enthält das
 * Klassen-Token, deshalb ist die Datei nur für den Nutzer lesbar.
 */
record OnlinePrefs(boolean online, String classCode, String user) {
    /** API-Adresse des Speichers; Tests (und GitHub Enterprise) können sie ändern. */
    static volatile String apiBase = GitHubStore.DEFAULT_API;

    OnlinePrefs {
        classCode = classCode == null ? "" : classCode;
        user = user == null ? "" : user;
    }

    static Path file() {
        return Profile.home().resolve("school").resolve("online-prefs.properties");
    }

    static OnlinePrefs load() {
        try {
            Path file = file();
            if (!Files.isRegularFile(file)) return new OnlinePrefs(false, "", "");
            Props props = Props.parse(Files.readString(file, StandardCharsets.UTF_8));
            return new OnlinePrefs("online".equals(props.get("mode")), props.get("class"), props.get("user"));
        } catch (IOException | RuntimeException exception) {
            return new OnlinePrefs(false, "", "");
        }
    }

    void save() {
        try {
            Path file = file();
            Files.createDirectories(file.getParent());
            Files.writeString(file, new Props().put("mode", online ? "online" : "local").put("class", classCode)
                    .put("user", user).text(), StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Dateisystem ohne POSIX-Rechte
            }
        } catch (IOException ignored) {
            // Merken ist eine Bequemlichkeit; ohne Schreibrecht geht alles andere weiter.
        }
    }

    OnlinePrefs withOnline(boolean value) {
        return new OnlinePrefs(value, classCode, user);
    }

    OnlinePrefs withLogin(String code, String name) {
        return new OnlinePrefs(online, code, name);
    }
}
