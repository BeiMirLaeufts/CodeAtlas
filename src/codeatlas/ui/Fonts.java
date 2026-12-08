package codeatlas.ui;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Schriftwahl mit Rückfallliste: Es wird die erste auf dem Rechner vorhandene Familie genommen,
 * sonst die logische Schrift von Java. Öffentlich, damit auch der Schulmodus dieselben Schriften nutzt.
 */
public final class Fonts {
    private static final List<String> SANS = List.of("Inter", "SF Pro Text", "Segoe UI", "Helvetica Neue");
    private static final List<String> MONO = List.of("JetBrains Mono", "SF Mono", "Menlo", "Consolas");
    private static final String SANS_FAMILY = pick(SANS, Font.SANS_SERIF);
    private static final String MONO_FAMILY = pick(MONO, Font.MONOSPACED);

    private Fonts() {}

    private static String pick(List<String> wanted, String fallback) {
        try {
            Set<String> available = new HashSet<>(List.of(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            for (String family : wanted) {
                if (available.contains(family)) return family;
            }
        } catch (RuntimeException ignored) {
            // ohne Schriftdienst bleibt die logische Schrift
        }
        return fallback;
    }

    /** Proportionalschrift für Oberfläche und Beschriftungen. */
    public static Font sans(int style, float size) {
        return new Font(SANS_FAMILY, style, Math.round(size)).deriveFont(size);
    }

    /** Festbreitenschrift für Code. */
    public static Font mono(int style, float size) {
        return new Font(MONO_FAMILY, style, Math.round(size)).deriveFont(size);
    }

    /**
     * Enthält der Text Zeichen, die die gewählte Schrift nicht hat (Symbole wie ▾ ◈ ✔), wird für diesen Text die
     * logische Schrift von Java gleicher Größe benutzt: Sie greift auf Ersatzschriften zurück, damit keine Kästchen
     * erscheinen.
     */
    public static Font safe(Font font, String text) {
        if (font == null || text == null) return font;
        boolean ascii = true;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                ascii = false;
                break;
            }
        }
        if (ascii || font.canDisplayUpTo(text) < 0) return font;
        return new Font(Font.SANS_SERIF, font.getStyle(), font.getSize()).deriveFont(font.getSize2D());
    }
}
