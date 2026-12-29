package guitarstudio.ui.widgets;

import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

import javax.swing.Icon;

import guitarstudio.ui.Theme;

/**
 * An icon from the Material Icons font in fonts\ (the icons the design uses), drawn in any
 * colour and size. Each constant is the font's code point for that icon.
 */
public final class Glyph implements Icon {

    public static final char TO_START = '\ue045';    // skip_previous
    public static final char PLAY = '\ue037';        // play_arrow
    public static final char PAUSE = '\ue034';
    public static final char STOP = '\ue047';
    public static final char RECORD = '\ue061';      // fiber_manual_record
    public static final char FOLDER = '\ue2c8';      // folder_open
    public static final char TIMER = '\ue425';
    public static final char BELL = '\ue7f7';        // notifications_active
    public static final char BELL_OFF = '\ue7f6';
    public static final char ADD = '\ue145';
    public static final char AUDIO_FILE = '\ueb82';
    public static final char CUT = '\uf08b';         // content_cut
    public static final char DELETE = '\ue872';
    public static final char SAVE = '\ue161';
    public static final char TUNE = '\ue429';
    public static final char WARNING = '\ue002';
    public static final char ERROR = '\ue000';
    public static final char INFO = '\ue88e';
    public static final char HELP = '\ue8fd';
    public static final char DOWNLOAD = '\uf090';
    public static final char CHECKLIST = '\uf0c5';   // fact_check
    public static final char EQUALIZER = '\ue1b8';   // graphic_eq, the logo
    public static final char CHEVRON = '\ue5cf';     // expand_more
    public static final char CHECK = '\ue5ca';
    public static final char CAMERA = '\ue04b';      // videocam
    public static final char CAMERA_OFF = '\ue04c';
    public static final char CLOSE = '\ue5cd';
    public static final char SETTINGS = '\ue8b8';    // settings (gear)
    public static final char LEFT = '\ue5cb';        // chevron_left
    public static final char RIGHT = '\ue5cc';       // chevron_right
    public static final char UP = '\ue5d8';          // arrow_upward
    public static final char DOWN = '\ue5db';        // arrow_downward
    public static final char KEYBOARD = '\ue312';
    public static final char LANGUAGE = '\ue894';    // globe
    public static final char PEDAL = '\ue1b8';       // graphic_eq: tones and pedals
    public static final char POWER = '\ue8ac';       // power_settings_new: footswitch
    public static final char RESTORE = '\ue042';     // replay
    public static final char NEW_FOLDER = '\ue2cc';  // create_new_folder
    public static final char MUSIC = '\ue405';       // music_note
    public static final char HISTORY = '\ue889';     // history: recent projects
    public static final char SEARCH = '\ue8b6';
    public static final char YOUTUBE = '\ue63a';   // ondemand_video: YouTube button
    public static final char LIVE = '\ue51e';      // sensors: live stream
    public static final char UNDO = '\ue166';
    public static final char LOOP = '\ue040';       // repeat: the looper
    public static final char VOLUME = '\ue050';     // volume_up: track is heard
    public static final char VOLUME_OFF = '\ue04f'; // muted track
    public static final char STAR = '\ue838';       // filled star: favourite
    public static final char STAR_BORDER = '\ue83a'; // empty star

    private final char code;
    private final int size;
    private final Color color;

    public Glyph(char code, int size, Color color) {
        this.code = code;
        this.size = size;
        this.color = color;
    }

    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    @Override
    public void paintIcon(Component c, Graphics g0, int x, int y) {
        Graphics2D g = Theme.smooth(g0);
        if (code == RECORD) {          // the design uses the filled dot, the outlined font only has a ring
            g.setColor(color);
            int d = Math.round(size * 0.6f);
            g.fillOval(x + (size - d) / 2, y + (size - d) / 2, d, d);
            g.dispose();
            return;
        }
        Font f = Theme.ICONS.deriveFont((float) size);
        g.setFont(f);
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics();
        String s = String.valueOf(code);
        int w = fm.stringWidth(s);
        // icon fonts put the glyph on the baseline with the full em above it
        g.drawString(s, x + (size - w) / 2f, y + size * 0.875f);
        g.dispose();
    }
}
