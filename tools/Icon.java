import codeatlas.ui.AppIcon;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Erzeugt das App-Symbol von CodeAtlas: PNG-Dateien in mehreren Größen und packaging/CodeAtlas.icns.
 * Aufruf (nach java Build.java), aus dem Projektordner:
 *   java -Djava.awt.headless=true -cp build/CodeAtlas.jar tools/Icon.java
 * Die Zeichnung steckt in codeatlas.ui.AppIcon (Java2D, keine Bilddateien im Programm).
 * Die icns-Datei wird von Hand geschrieben: Kopf "icns" + Gesamtlänge, dann je Größe ein Block
 * (Typ, Länge, PNG-Bytes): ic07 = 128, ic08 = 256, ic09 = 512, ic10 = 1024 Pixel.
 */
public class Icon {
    public static void main(String[] args) throws Exception {
        File folder = new File(args.length > 0 ? args[0] : "packaging/icon");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("Ordner fehlt: " + folder);
        for (int size : new int[]{16, 32, 64, 128, 256, 512, 1024}) {
            ImageIO.write(AppIcon.render(size), "png", new File(folder, "CodeAtlas-" + size + ".png"));
        }
        var chunks = new ByteArrayOutputStream();
        var out = new DataOutputStream(chunks);
        String[] types = {"ic07", "ic08", "ic09", "ic10"};
        int[] sizes = {128, 256, 512, 1024};
        for (int i = 0; i < types.length; i++) {
            byte[] png = Files.readAllBytes(new File(folder, "CodeAtlas-" + sizes[i] + ".png").toPath());
            out.write(types[i].getBytes(StandardCharsets.US_ASCII));
            out.writeInt(8 + png.length);
            out.write(png);
        }
        var icns = new ByteArrayOutputStream();
        var head = new DataOutputStream(icns);
        head.write("icns".getBytes(StandardCharsets.US_ASCII));
        head.writeInt(8 + chunks.size());
        head.write(chunks.toByteArray());
        File parent = folder.getAbsoluteFile().getParentFile();
        File target = new File(parent, "CodeAtlas.icns");
        Files.write(target.toPath(), icns.toByteArray());
        System.out.println("Geschrieben: " + folder + "/CodeAtlas-*.png und " + target);
    }
}
