package guitarstudio.live;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.function.Supplier;

import guitarstudio.ui.Theme;
import guitarstudio.video.Camera;

/**
 * The picture that goes on air: the camera on a canvas of fixed size, so the camera can be
 * switched, unplugged or turned off during a stream. Without a camera a plain title card is
 * shown. A wide canvas shows the whole camera picture, a tall one (phone) its middle.
 */
public final class LivePicture {

    private final BufferedImage canvas;
    private final int[] pixels;
    private final Supplier<Camera> camera;

    public LivePicture(int width, int height, Supplier<Camera> camera) {
        canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        pixels = ((DataBufferInt) canvas.getRaster().getDataBuffer()).getData();
        this.camera = camera;
    }

    /** Draws the picture of this moment: width*height pixels as 0x00RRGGBB. The array is reused. */
    public int[] render() {
        int w = canvas.getWidth(), h = canvas.getHeight();
        Camera c = camera.get();
        BufferedImage f = c == null || c.error() != null ? null : c.frame();
        Graphics2D g = canvas.createGraphics();
        try {
            if (f == null) {
                card(g, w, h);
                return pixels;
            }
            double sx = (double) w / f.getWidth(), sy = (double) h / f.getHeight();
            double s = h > w ? Math.max(sx, sy) : Math.min(sx, sy);
            int dw = (int) Math.round(f.getWidth() * s), dh = (int) Math.round(f.getHeight() * s);
            if (dw < w || dh < h) {
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, w, h);
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(f, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
            return pixels;
        } finally {
            g.dispose();
        }
    }

    private static void card(Graphics2D g, int w, int h) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Theme.SURFACE_LOWEST);
        g.fillRect(0, 0, w, h);
        g.setFont(Theme.HEADLINE_LG.deriveFont(Math.min(w, h) / 10f));
        String s = "GuitarStudio";
        int x = (w - g.getFontMetrics().stringWidth(s)) / 2;
        g.setColor(Theme.AMBER);
        g.drawString(s, x, h / 2);
        g.fillRect(x, h / 2 + 24, g.getFontMetrics().stringWidth(s), 4);
    }
}
