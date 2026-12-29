package guitarstudio.ui.widgets;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

import javax.swing.JComponent;
import javax.swing.JSlider;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicSliderUI;

import guitarstudio.ui.Theme;

/** Horizontal slider like the design's metronome volume: amber track and a round thumb. */
public class FlatSliderUI extends BasicSliderUI {

    public FlatSliderUI(JSlider s) { super(s); }

    public static ComponentUI createUI(JComponent c) { return new FlatSliderUI((JSlider) c); }

    @Override protected Dimension getThumbSize() { return new Dimension(16, 16); }

    @Override public void paintFocus(Graphics g) { /* no dotted focus box */ }

    @Override
    public void paintTrack(Graphics g0) {
        Graphics2D g = Theme.smooth(g0);
        Rectangle t = trackRect;
        int cy = t.y + t.height / 2;
        int x = thumbRect.x + thumbRect.width / 2;
        g.setColor(Theme.SURFACE_LOWEST);
        g.fillRoundRect(t.x, cy - 3, t.width, 6, 6, 6);
        g.setColor(Theme.OUTLINE);
        g.drawRoundRect(t.x, cy - 3, t.width - 1, 6, 6, 6);
        g.setColor(slider.isEnabled() ? Theme.AMBER : Theme.OUTLINE);
        g.fillRoundRect(t.x, cy - 3, Math.max(0, x - t.x), 7, 6, 6);
        g.dispose();
    }

    @Override
    public void paintThumb(Graphics g0) {
        Graphics2D g = Theme.smooth(g0);
        Rectangle r = thumbRect;
        int s = 16, x = r.x + (r.width - s) / 2, y = r.y + (r.height - s) / 2;
        g.setColor(slider.isEnabled() ? Theme.AMBER : Theme.OUTLINE);
        g.fillOval(x, y, s, s);
        g.dispose();
    }
}
