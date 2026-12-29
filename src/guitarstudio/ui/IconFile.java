package guitarstudio.ui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Writes the logo as a Windows .ico file (for the GuitarStudio shortcut).
 * build.bat runs it: java guitarstudio.ui.IconFile GuitarStudio.ico
 * An .ico is a small header, a directory entry per size, then each size as a PNG.
 */
public final class IconFile {

    private IconFile() {}

    public static void main(String[] args) throws IOException {
        write(new File(args.length > 0 ? args[0] : "GuitarStudio.ico"));
    }

    public static void write(File file) throws IOException {
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        List<byte[]> pngs = new ArrayList<>();
        for (int size : sizes) {
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = img.createGraphics();
            Theme.paintLogo(g, 0, 0, size);
            g.dispose();
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(img, "png", png);
            pngs.add(png.toByteArray());
        }
        ByteBuffer head = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        head.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length); // reserved, type 1 = icon, count
        int offset = 6 + 16 * sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i] >= 256 ? 0 : sizes[i]; // 0 means 256
            head.put((byte) s).put((byte) s).put((byte) 0).put((byte) 0); // width, height, colours, reserved
            head.putShort((short) 1).putShort((short) 32);                // planes, bits per pixel
            head.putInt(pngs.get(i).length).putInt(offset);
            offset += pngs.get(i).length;
        }
        try (OutputStream out = Files.newOutputStream(file.toPath())) {
            out.write(head.array());
            for (byte[] p : pngs) out.write(p);
        }
    }
}
