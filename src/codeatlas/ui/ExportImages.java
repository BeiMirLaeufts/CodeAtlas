package codeatlas.ui;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Bilder für Arbeitsblätter: Ansichten als PNG (doppelte Auflösung) und PDF ohne Bibliothek (je Seite ein
 * JPEG-Bild, DCTDecode). Exportiert wird immer im hellen Design, auch wenn die Oberfläche dunkel ist.
 */
final class ExportImages {
    static final int FACTOR = 2;

    private ExportImages() {}

    /** Zeichnet die Komponente in doppelter Auflösung; bei dunklem Design kurzzeitig hell umgefärbt. */
    static BufferedImage render(Component component) {
        return light(component, () -> paint(component));
    }

    /** Führt die Arbeit im hellen Design aus und stellt das vorherige Design danach wieder her. */
    static <T> T light(Component anywhere, Supplier<T> work) {
        boolean wasLight = Theme.isLight();
        Container root = rootOf(anywhere);
        if (!wasLight) {
            Theme.useLight(true, root);
            refreshEditors(root);
        }
        try {
            return work.get();
        } finally {
            if (!wasLight) {
                Theme.useLight(false, root);
                refreshEditors(root);
            }
        }
    }

    private static void refreshEditors(Container root) {
        for (Component child : root.getComponents()) {
            if (child instanceof Workbench bench) bench.project().refreshTheme();
            if (child instanceof Container group) refreshEditors(group);
        }
    }

    private static Container rootOf(Component component) {
        Component root = SwingUtilities.getRoot(component);
        if (root instanceof Container container) return container;
        Component top = component;
        while (top.getParent() != null) top = top.getParent();
        return top instanceof Container container ? container : null;
    }

    static BufferedImage paint(Component component) {
        layout(component);
        int width = Math.max(1, component.getWidth());
        int height = Math.max(1, component.getHeight());
        var image = new BufferedImage(width * FACTOR, height * FACTOR, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(FACTOR, FACTOR);
        component.printAll(g);
        g.dispose();
        return image;
    }

    private static void layout(Component component) {
        component.doLayout();
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) layout(child);
        }
    }

    static void writePng(BufferedImage image, Path target) throws IOException {
        if (!ImageIO.write(image, "png", target.toFile())) throw new IOException("PNG nicht verfügbar");
    }

    /** Ein PDF mit je einem Bild pro Seite (A4 quer oder hoch, je nach Bild), ohne Fremdbibliothek. */
    static void writePdf(List<BufferedImage> pages, Path target) throws IOException {
        try (OutputStream out = Files.newOutputStream(target)) {
            out.write(pdf(pages));
        }
    }

    static byte[] pdf(List<BufferedImage> pages) throws IOException {
        var out = new ByteArrayOutputStream();
        var offsets = new ArrayList<Integer>();
        write(out, "%PDF-1.4\n%âãÏÓ\n");
        int n = pages.size();
        // Objekte: 1 Katalog, 2 Seitenbaum, dann je Seite: Seite, Inhalt, Bild
        offsets.add(out.size());
        write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        var kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(3 + 3 * i).append(" 0 R ");
        offsets.add(out.size());
        write(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>\nendobj\n");
        for (int i = 0; i < n; i++) {
            BufferedImage image = pages.get(i);
            boolean landscape = image.getWidth() >= image.getHeight();
            double pageW = landscape ? 842 : 595;
            double pageH = landscape ? 595 : 842;
            double margin = 28;
            double scale = Math.min((pageW - 2 * margin) / image.getWidth(), (pageH - 2 * margin) / image.getHeight());
            double w = image.getWidth() * scale;
            double h = image.getHeight() * scale;
            double x = (pageW - w) / 2;
            double y = pageH - margin - h;
            int page = 3 + 3 * i;
            offsets.add(out.size());
            write(out, page + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + fmt(pageW) + " " + fmt(pageH)
                    + "] /Resources << /XObject << /Im" + i + " " + (page + 2) + " 0 R >> >> /Contents "
                    + (page + 1) + " 0 R >>\nendobj\n");
            String content = "q " + fmt(w) + " 0 0 " + fmt(h) + " " + fmt(x) + " " + fmt(y) + " cm /Im" + i + " Do Q\n";
            offsets.add(out.size());
            write(out, (page + 1) + " 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content
                    + "endstream\nendobj\n");
            byte[] jpeg = jpeg(image);
            offsets.add(out.size());
            write(out, (page + 2) + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + image.getWidth()
                    + " /Height " + image.getHeight() + " /ColorSpace /DeviceRGB /BitsPerComponent 8"
                    + " /Filter /DCTDecode /Length " + jpeg.length + " >>\nstream\n");
            out.write(jpeg);
            write(out, "\nendstream\nendobj\n");
        }
        int xref = out.size();
        var table = new StringBuilder("xref\n0 " + (offsets.size() + 1) + "\n0000000000 65535 f \n");
        for (int offset : offsets) table.append(String.format("%010d 00000 n \n", offset));
        table.append("trailer\n<< /Size ").append(offsets.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        write(out, table.toString());
        return out.toByteArray();
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        BufferedImage rgb = image;
        if (image.getType() != BufferedImage.TYPE_INT_RGB) {
            rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.drawImage(image, 0, 0, Color.WHITE, null);
            g.dispose();
        }
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var params = writer.getDefaultWriteParam();
        params.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        params.setCompressionQuality(0.92f);
        var bytes = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(stream);
            writer.write(null, new javax.imageio.IIOImage(rgb, null, null), params);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static void write(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    // ---- Dialoge ----------------------------------------------------------------------------------------------------

    /** Fragt nach einem Zielpfad; null bei Abbruch. Endung wird ergänzt. */
    static Path choose(Component parent, String suggested, String extension) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle("Exportieren als " + extension.toUpperCase());
        chooser.setFileFilter(new FileNameExtensionFilter(extension.toUpperCase() + "-Datei", extension));
        chooser.setSelectedFile(new java.io.File(suggested + "." + extension));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        Path path = chooser.getSelectedFile().toPath();
        if (!path.getFileName().toString().toLowerCase().endsWith("." + extension)) {
            path = path.resolveSibling(path.getFileName() + "." + extension);
        }
        return path;
    }

    /** Speichert die Komponente nach Rückfrage als PNG oder PDF (Endung entscheidet). */
    static void saveInteractive(Component parent, Component what, String name) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle("Als Bild speichern");
        var png = new FileNameExtensionFilter("PNG-Bild", "png");
        var pdf = new FileNameExtensionFilter("PDF-Dokument", "pdf");
        chooser.addChoosableFileFilter(png);
        chooser.addChoosableFileFilter(pdf);
        chooser.setFileFilter(png);
        chooser.setSelectedFile(new java.io.File(name + ".png"));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        Path path = chooser.getSelectedFile().toPath();
        String lower = path.getFileName().toString().toLowerCase();
        boolean asPdf = lower.endsWith(".pdf") || (!lower.endsWith(".png") && chooser.getFileFilter() == pdf);
        if (!lower.endsWith(".pdf") && !lower.endsWith(".png")) {
            path = path.resolveSibling(path.getFileName() + (asPdf ? ".pdf" : ".png"));
        }
        try {
            BufferedImage image = render(what);
            if (asPdf) writePdf(List.of(image), path);
            else writePng(image, path);
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(parent, "Speichern fehlgeschlagen: " + exception.getMessage(),
                    "Exportieren", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Kleine Schaltfläche „Als Bild speichern“ für SQL-Stufentabelle und Automaten. */
    static JButton saveButton(Supplier<? extends JComponent> what, String name) {
        JButton button = Theme.button("Als Bild speichern", false);
        button.setToolTipText("PNG (doppelte Auflösung) oder PDF, immer im hellen Design");
        button.addActionListener(event -> saveInteractive(button, what.get(), name));
        return button;
    }
}
