package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import guitarstudio.audio.ClipEffects;
import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.ClipEffect;
import guitarstudio.model.Param;
import guitarstudio.model.Track;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.HFader;
import guitarstudio.ui.widgets.Knob;

/**
 * "Efektler" of one clip: fades, volume and effects with their knobs. Every change is put on
 * the timeline right away, so it can be heard while it plays; "Vazgeç" puts the old clip back.
 */
final class ClipEffectsDialog extends JDialog {

    private static final int WIDTH = 580;
    private static final int LIST_H = 380;
    static final float MAX_DB = 24;

    private final Studio studio;
    private final Track track;
    private final Clip original;
    private Clip shown;                      // the clip on the track now
    private final Param fadeIn, fadeOut, volume;
    private final Map<String, BuiltInPlugin> effects = new LinkedHashMap<>();
    private final Map<String, JCheckBox> boxes = new LinkedHashMap<>();
    private final Map<String, JPanel> knobRows = new LinkedHashMap<>();
    private final List<Runnable> readouts = new ArrayList<>();
    private final JLabel status = Ui.text(" ", Theme.BODY_SM, Theme.TEXT_MUTED);
    private final FlatButton listen = FlatButton.secondary(tr("Dinle")).icon(Glyph.PLAY, 16, Theme.TEXT).height(40);
    private final FlatButton apply = FlatButton.primary(tr("Uygula")).height(40);

    // the effects are rendered in the background, always for the latest settings
    private List<ClipEffect> renderedFor;
    private AudioData rendered;
    private volatile int wanted;             // number of the latest request; older renders stop
    private boolean working;
    private final Timer soon = new Timer(200, e -> render());
    private final Timer watch = new Timer(100, e -> watchPlayback());
    private boolean listening;
    private boolean applied;

    /** Shows the window and waits. effect = the one to switch on right away, or null. */
    static void open(Window owner, Studio studio, Track track, Clip clip, String effect) {
        new ClipEffectsDialog(owner, studio, track, clip, effect).setVisible(true); // modal
    }

    ClipEffectsDialog(Window owner, Studio studio, Track track, Clip clip, String effect) {
        super(owner, tr("Efektler: {0}", clip.name), ModalityType.APPLICATION_MODAL);
        this.studio = studio;
        this.track = track;
        this.original = clip;
        this.shown = clip;
        this.renderedFor = clip.effects;
        this.rendered = clip.processed;
        setIconImages(Theme.appIcons());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        float longest = Math.max(1, Math.min(10_000, ms(clip.length)));
        fadeIn = new Param("fadeIn", "Fade in (yavaşça açıl)", 0, longest, 0, "ms");
        fadeOut = new Param("fadeOut", "Fade out (yavaşça kısıl)", 0, longest, 0, "ms");
        volume = new Param("gain", "Kaydın sesi", -MAX_DB, MAX_DB, 0, "dB");
        fadeIn.set(ms(clip.fadeIn));
        fadeOut.set(ms(clip.fadeOut));
        volume.set(clip.gainDb);

        JPanel p = Ui.column();
        p.setOpaque(true);
        p.setBackground(Theme.CONTAINER);
        p.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        p.add(slider(fadeIn));
        p.add(Ui.gap(8));
        p.add(slider(fadeOut));
        p.add(Ui.gap(8));
        p.add(slider(volume));
        p.add(Ui.gap(8));
        FlatButton level = FlatButton.secondary(tr("Sesi eşitle"));
        level.setToolTipText(tr("En yüksek yeri -1 dB olacak şekilde kaydı açar ya da kısar"));
        level.addActionListener(e -> {
            Float db = Studio.levelFor(shown);
            if (db == null) say(tr("Bu kayıtta ses yok."), true);
            else {
                volume.set(db);
                levelsChanged();
            }
        });
        p.add(Ui.left(level));
        p.add(Ui.gap(12));

        JPanel list = Ui.column();
        for (String id : ClipEffects.IDS) list.add(effectRow(id));
        JScrollPane scroll = Ui.verticalScroll(list, Theme.CONTAINER);
        scroll.setBorder(Ui.lineAbove(4));
        scroll.setPreferredSize(new Dimension(WIDTH - 40, LIST_H));
        p.add(Ui.full(scroll, LIST_H));
        p.add(Ui.gap(10));
        p.add(Ui.full(status));
        p.add(Ui.gap(10));

        listen.setToolTipText(tr("Kaydı baştan çalar; çalarken ayarları değiştirebilirsin"));
        listen.addActionListener(e -> toggleListen());
        FlatButton none = FlatButton.secondary(tr("Hepsini kaldır")).height(40);
        none.setToolTipText(tr("Kaydı ilk haline getirir"));
        none.addActionListener(e -> {
            for (Param x : new Param[]{fadeIn, fadeOut, volume}) x.set(0);
            boxes.forEach((id, b) -> { b.setSelected(false); knobRows.get(id).setVisible(false); });
            levelsChanged();
            effectsChanged();
        });
        FlatButton cancel = FlatButton.secondary(tr("Vazgeç")).height(40);
        cancel.addActionListener(e -> dispose());
        apply.addActionListener(e -> finish());
        JPanel buttons = new JPanel(new GridLayout(1, 4, 10, 0));
        buttons.setOpaque(false);
        for (FlatButton b : new FlatButton[]{listen, none, cancel, apply}) buttons.add(b);
        p.add(Ui.full(buttons, 40));
        setContentPane(p);

        soon.setRepeats(false);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> toggleListen(), KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        idle();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
        if (effect != null) {
            if (!boxes.get(effect).isSelected()) boxes.get(effect).doClick(0);
            JComponent row = (JComponent) knobRows.get(effect).getParent();
            SwingUtilities.invokeLater(() -> row.scrollRectToVisible(new java.awt.Rectangle(0, 0, row.getWidth(), row.getHeight())));
        }
    }

    @Override public Dimension getPreferredSize() { return new Dimension(WIDTH, super.getPreferredSize().height); }

    private float ms(int samples) { return samples * 1000f / studio.project.sampleRate; }

    private int samples(Param ms) { return Math.round(ms.get() / 1000f * studio.project.sampleRate); }

    /** "1,50 sn", "+3,0 dB". */
    private static String text(Param p) {
        return p.unit.equals("ms") ? Studio.seconds(p.get() / 1000) : (p.get() > 0 ? "+" : "") + p.text();
    }

    private JComponent slider(Param p) {
        JLabel name = Ui.text(p.label, Theme.BODY_MD, Theme.TEXT);
        name.setPreferredSize(new Dimension(190, 22));
        JLabel value = Ui.text(text(p), Theme.MONO_MD, Theme.AMBER_LIGHT);
        value.setHorizontalAlignment(JLabel.RIGHT);
        value.setPreferredSize(new Dimension(84, 22));
        HFader fader = new HFader(p, Theme.AMBER, 200, this::levelsChanged);
        fader.setToolTipText(tr("Sürükle: değiştir  ·  Teker: ince ayar  ·  Çift tık: sıfırla"));
        readouts.add(() -> {
            value.setText(text(p));
            fader.repaint();
        });
        JPanel row = Ui.border(12, 0);
        row.add(name, BorderLayout.WEST);
        row.add(fader, BorderLayout.CENTER);
        row.add(value, BorderLayout.EAST);
        return Ui.full(row);
    }

    /** One effect: a check box, and its knobs while it is on. */
    private JComponent effectRow(String id) {
        BuiltIns.Pedal about = BuiltIns.pedal(id);
        ClipEffect set = null;
        for (ClipEffect e : original.effects) if (e.id().equals(id)) set = e;
        BuiltInPlugin plugin = ClipEffects.plugin(set != null ? set : new ClipEffect(id, Map.of()));
        effects.put(id, plugin);

        JCheckBox box = new JCheckBox(about.name(), set != null);
        box.setFont(Theme.TITLE_SM);
        box.setIconTextGap(8);
        box.setOpaque(false);
        box.setFocusable(false);
        boxes.put(id, box);
        JPanel head = Ui.border(12, 0);
        head.add(box, BorderLayout.WEST);
        head.add(Ui.text(about.description(), Theme.BODY_SM, Theme.TEXT_MUTED), BorderLayout.CENTER);

        JPanel knobs = new JPanel(new GridLayout(1, 5, 8, 0));
        knobs.setOpaque(false);
        knobs.setBorder(BorderFactory.createEmptyBorder(8, 28, 0, 0));
        for (Param k : plugin.params()) {
            JLabel value = Ui.text(k.text(), Theme.MONO_SM, Theme.TEXT);
            Knob knob = new Knob(k, 36, () -> {
                value.setText(k.text());
                effectsChanged();
            });
            JPanel cell = Ui.column();
            JLabel label = Ui.text(k.label, Theme.LABEL_SM, Theme.TEXT_MUTED);
            for (JComponent c : new JComponent[]{knob, label, value}) {
                c.setAlignmentX(CENTER_ALIGNMENT);
                cell.add(c);
            }
            knob.setMaximumSize(knob.getPreferredSize());
            knobs.add(cell);
        }
        while (knobs.getComponentCount() < 5) knobs.add(javax.swing.Box.createGlue());
        knobs.setVisible(box.isSelected());
        knobRows.put(id, knobs);
        box.addActionListener(e -> {
            knobs.setVisible(box.isSelected());
            knobs.getParent().revalidate();
            effectsChanged();
        });

        JPanel row = Ui.column();
        row.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 8));
        row.add(Ui.full(head));
        row.add(Ui.full(knobs));
        return Ui.full(row);
    }

    private List<ClipEffect> chosen() {
        List<ClipEffect> list = new ArrayList<>();
        boxes.forEach((id, b) -> { if (b.isSelected()) list.add(ClipEffects.settingsOf(effects.get(id))); });
        return list;
    }

    // ---- changes: straight onto the timeline ----

    private void levelsChanged() {
        for (Runnable r : readouts) r.run();
        show(original.withEffects(renderedFor, rendered));
    }

    private void show(Clip c) {
        c = c.withLevels(volume.get(), samples(fadeIn), samples(fadeOut));
        if (!track.swapClips(List.of(shown), List.of(c))) return;
        if (studio.selectedClip == shown) studio.selectedClip = c;
        shown = c;
    }

    private void effectsChanged() {
        wanted++; // an older render is not needed any more
        working = true;
        apply.setEnabled(false);
        say(tr("Efekt hazırlanıyor..."), false);
        soon.restart();
    }

    private void render() {
        int mine = wanted;
        List<ClipEffect> list = chosen();
        Thread t = new Thread(() -> {
            AudioData out = null;
            String problem = null;
            try {
                out = ClipEffects.render(original, list, () -> wanted != mine);
            } catch (OutOfMemoryError e) {
                problem = tr("Bu kayıt efekt için çok uzun: önce kısa parçalara böl ya da dosyayı kısalt.");
            } catch (RuntimeException e) {
                problem = tr("Olmadı: {0}", e.getMessage());
            }
            AudioData sound = out;
            String wrong = problem;
            SwingUtilities.invokeLater(() -> {
                if (wanted != mine) return;
                working = false;
                apply.setEnabled(wrong == null);
                if (wrong != null) {
                    say(wrong, true);
                    return;
                }
                renderedFor = list;
                rendered = sound;
                show(original.withEffects(list, sound));
                idle();
            });
        }, "clip-effects");
        t.setDaemon(true);
        t.start();
    }

    private void idle() { say(tr("Kaydın dosyası değişmez: efektleri istediğin zaman değiştirebilir ya da kaldırabilirsin."), false); }

    private void say(String text, boolean wrong) {
        status.setText(text);
        status.setForeground(wrong ? Theme.ERROR_TEXT : Theme.TEXT_MUTED);
    }

    // ---- listening ----

    private void toggleListen() {
        if (listening) {
            stopListening();
            return;
        }
        if (!studio.engine.isRunning()) {
            say(tr("Dinlemek için önce Aygıtlar ekranından ses kartına bağlan."), true);
            return;
        }
        studio.engine.seek(shown.start);
        if (!studio.engine.isPlaying()) studio.play();
        listening = true;
        listen.setText(tr("Durdur"));
        listen.icon(Glyph.STOP, 16, Theme.TEXT);
        watch.start();
    }

    private void watchPlayback() {
        if (!studio.engine.isPlaying() || studio.engine.position() >= shown.end()) stopListening();
    }

    private void stopListening() {
        if (!listening) return;
        listening = false;
        watch.stop();
        if (studio.engine.isPlaying()) studio.stop();
        studio.engine.seek(original.start);
        listen.setText(tr("Dinle"));
        listen.icon(Glyph.PLAY, 16, Theme.TEXT);
    }

    // ---- closing ----

    private void finish() {
        if (working) return;
        applied = true;
        dispose();
    }

    @Override
    public void dispose() {
        if (!isDisplayable() && shown == original) {
            super.dispose();
            return;
        }
        wanted++; // stops a render that is still running
        soon.stop();
        stopListening();
        Clip result = shown;
        if (shown != original) {
            track.swapClips(List.of(shown), List.of(original));
            if (studio.selectedClip == shown) studio.selectedClip = original;
            shown = original;
        }
        if (applied && result != original) studio.editClip(track, original, result);
        applied = false;
        super.dispose();
    }
}
