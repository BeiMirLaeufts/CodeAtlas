package codeatlas.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Taskbar;
import java.awt.Window;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Random;

/**
 * Das App-Symbol: Kompassrose in Messing und Kupfer auf Anthrazit, gerahmt von Walnussholz mit Nietpunkten.
 * Wird ganz mit Java2D gezeichnet, deshalb braucht es keine Bilddateien im Programm. Das Werkzeug
 * {@code tools/Icon.java} schreibt daraus die PNG-Dateien und die macOS-Symboldatei.
 */
public final class AppIcon {
    private AppIcon() {}

    /** Zeichnet das Symbol quadratisch mit der gegebenen Kantenlänge (transparenter Rand für die Rundung). */
    public static BufferedImage render(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.scale(size / 1024.0, size / 1024.0);
        paint(g);
        g.dispose();
        return image;
    }

    /** Alle Größen, die Fenster und Dock brauchen. */
    public static List<BufferedImage> images() {
        return List.of(render(16), render(32), render(64), render(128), render(256), render(512));
    }

    /** Setzt Fenster- und Dock-/Taskleistensymbol; fehlt eine Fähigkeit des Systems, bleibt das Standardsymbol. */
    public static void install(Window window) {
        try {
            window.setIconImages(images());
        } catch (RuntimeException ignored) {
            // kein Fenstersymbol möglich
        }
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                Taskbar.getTaskbar().setIconImage(render(512));
            }
        } catch (RuntimeException ignored) {
            // Taskleiste/Dock unterstützt das nicht
        }
    }

    private static void paint(Graphics2D g) {
        // Holzrahmen in abgerundetem Quadrat
        var body = new RoundRectangle2D.Float(40, 40, 944, 944, 220, 220);
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new RoundRectangle2D.Float(40, 56, 944, 944, 220, 220));
        g.setPaint(new GradientPaint(0, 40, new Color(0x9A6A3F), 0, 984, new Color(0x573520)));
        g.fill(body);
        var clip = g.getClip();
        g.clip(body);
        var random = new Random(11);
        g.setStroke(new BasicStroke(3f));
        for (int i = 0; i < 46; i++) {
            float y = 40 + random.nextFloat() * 944;
            float amplitude = 4 + random.nextFloat() * 16;
            float wave = 180 + random.nextFloat() * 400;
            float phase = random.nextFloat() * 6.28f;
            g.setColor(random.nextBoolean() ? new Color(0x2B1709, false) : new Color(0xD7A06A, false));
            g.setColor(new Color(g.getColor().getRed(), g.getColor().getGreen(), g.getColor().getBlue(), 34));
            var path = new Path2D.Float();
            for (int x = 40; x <= 984; x += 12) {
                float yy = y + (float) Math.sin(x / wave + phase) * amplitude;
                if (x == 40) path.moveTo(x, yy); else path.lineTo(x, yy);
            }
            g.draw(path);
        }
        g.setClip(clip);
        g.setStroke(new BasicStroke(5f));
        g.setColor(new Color(0xE9B67E, false));
        g.setColor(new Color(0xE9, 0xB6, 0x7E, 90));
        g.draw(new RoundRectangle2D.Float(43, 43, 938, 938, 216, 216));

        // anthrazitfarbene Platte
        var plate = new RoundRectangle2D.Float(120, 120, 784, 784, 130, 130);
        g.setPaint(new GradientPaint(0, 120, new Color(0x332B25), 0, 904, new Color(0x1B1714)));
        g.fill(plate);
        g.setStroke(new BasicStroke(6f));
        g.setColor(new Color(0x0F0C0A));
        g.draw(plate);

        // Messingring mit Strichen
        float cx = 512;
        float cy = 512;
        g.setPaint(new RadialGradientPaint(cx, cy, 330, new float[]{0f, 1f}, new Color[]{new Color(0x2B241F), new Color(0x201B17)}));
        g.fill(new Ellipse2D.Float(cx - 330, cy - 330, 660, 660));
        g.setPaint(new GradientPaint(cx - 330, cy - 330, new Color(0xE3B160), cx + 330, cy + 330, new Color(0x9C6C26)));
        g.setStroke(new BasicStroke(22f));
        g.draw(new Ellipse2D.Float(cx - 330, cy - 330, 660, 660));
        g.setStroke(new BasicStroke(5f));
        g.setColor(new Color(0xC8943E));
        g.draw(new Ellipse2D.Float(cx - 292, cy - 292, 584, 584));
        for (int i = 0; i < 72; i++) {
            double angle = Math.toRadians(i * 5);
            double inner = i % 9 == 0 ? 258 : i % 3 == 0 ? 270 : 278;
            g.setStroke(new BasicStroke(i % 9 == 0 ? 7f : 3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(i % 9 == 0 ? new Color(0xE3B160) : new Color(0xA67C3B));
            g.drawLine((int) (cx + Math.cos(angle) * inner), (int) (cy + Math.sin(angle) * inner),
                    (int) (cx + Math.cos(angle) * 288), (int) (cy + Math.sin(angle) * 288));
        }

        // Kompassrose: vier lange Spitzen in Messing, vier kurze in Kupfer
        for (int i = 0; i < 4; i++) {
            star(g, cx, cy, 45 + i * 90, 150, 62, new Color(0xB8693A), new Color(0x7E4220));
        }
        for (int i = 0; i < 4; i++) {
            star(g, cx, cy, i * 90, 262, 52, new Color(0xE8B964), new Color(0x9C6C26));
        }
        g.setPaint(new RadialGradientPaint(cx - 8, cy - 10, 44, new float[]{0f, 1f}, new Color[]{new Color(0xF3D9A2), new Color(0xB8863A)}));
        g.fill(new Ellipse2D.Float(cx - 34, cy - 34, 68, 68));
        g.setColor(new Color(0x2A1D12));
        g.setStroke(new BasicStroke(5f));
        g.draw(new Ellipse2D.Float(cx - 34, cy - 34, 68, 68));
        g.setColor(new Color(0x2A1D12));
        g.fill(new Ellipse2D.Float(cx - 9, cy - 9, 18, 18));

        // Nietpunkte in den Ecken der Platte
        for (float[] spot : new float[][]{{164, 164}, {860, 164}, {164, 860}, {860, 860}}) {
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(new Ellipse2D.Float(spot[0] - 17, spot[1] - 14, 34, 34));
            g.setPaint(new RadialGradientPaint(spot[0] - 5, spot[1] - 6, 22, new float[]{0f, 1f},
                    new Color[]{new Color(0xF1D49B), new Color(0x9C6C26)}));
            g.fill(new Ellipse2D.Float(spot[0] - 16, spot[1] - 16, 32, 32));
        }
        g.setComposite(AlphaComposite.SrcOver);
    }

    /** Eine Kompassspitze: zwei Hälften (hell/dunkel) ergeben den Facetteneffekt. */
    private static void star(Graphics2D g, float cx, float cy, double degrees, float length, float halfWidth,
                             Color light, Color dark) {
        var old = g.getTransform();
        g.translate(cx, cy);
        g.rotate(Math.toRadians(degrees - 90));
        var left = new Path2D.Float();
        left.moveTo(length, 0);
        left.lineTo(0, -halfWidth * 0.5);
        left.lineTo(0, 0);
        left.closePath();
        var right = new Path2D.Float();
        right.moveTo(length, 0);
        right.lineTo(0, halfWidth * 0.5);
        right.lineTo(0, 0);
        right.closePath();
        g.setColor(light);
        g.fill(left);
        g.setColor(dark);
        g.fill(right);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x15100B, false));
        var outline = new Path2D.Float();
        outline.moveTo(length, 0);
        outline.lineTo(0, -halfWidth * 0.5);
        outline.lineTo(0, halfWidth * 0.5);
        outline.closePath();
        g.setColor(new Color(0x15, 0x10, 0x0B, 150));
        g.draw(outline);
        g.setTransform(old);
    }
}
