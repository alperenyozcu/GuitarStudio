package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.HashMap;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

import guitarstudio.model.Param;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.vst.VstPlugin;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Knob;

/**
 * Opens a plugin's window: VST plugins draw their own (Guitar Rig's amp rack, for example),
 * built-in effects get a small window with one knob per setting.
 */
final class PluginWindows {

    private static final Map<Plugin, JDialog> OPEN = new HashMap<>();

    private PluginWindows() {}

    static void open(Component parent, Plugin p, String trackName) {
        if (p instanceof VstPlugin) {
            VstPlugin v = (VstPlugin) p;
            if (v.hasEditor()) v.openEditor();
            return;
        }
        if (!(p instanceof BuiltInPlugin)) return;
        JDialog d = OPEN.get(p);
        if (d == null) {
            d = create(parent, (BuiltInPlugin) p, trackName);
            OPEN.put(p, d);
        }
        d.setVisible(true);
        d.toFront();
    }

    static void close(Plugin p) {
        if (p instanceof VstPlugin) {
            ((VstPlugin) p).closeEditor();
            return;
        }
        JDialog d = OPEN.remove(p);
        if (d != null) d.dispose();
    }

    private static JDialog create(Component parent, BuiltInPlugin p, String trackName) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, p.name() + "  ·  " + trackName);
        d.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Theme.CONTAINER);
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

        JLabel title = Ui.text(p.name(), Theme.HEADLINE_LG, Theme.TEXT);
        title.setBorder(Ui.lineBelow(10));
        root.add(title, BorderLayout.NORTH);

        JPanel knobs = new JPanel(new GridLayout(1, 0, 14, 0));
        knobs.setOpaque(false);
        for (Param prm : p.params()) knobs.add(knobCell(prm));
        root.add(knobs, BorderLayout.CENTER);

        FlatButton reset = FlatButton.secondary(tr("Varsayılan"));
        reset.addActionListener(e -> {
            for (Param prm : p.params()) prm.reset();
            knobs.removeAll();
            for (Param prm : p.params()) knobs.add(knobCell(prm));
            knobs.revalidate();
            knobs.repaint();
        });
        JLabel hint = Ui.text(tr("Sürükle: değiştir  ·  Çift tık: varsayılan"), Theme.BODY_SM, Theme.TEXT_MUTED);
        JPanel bottom = new JPanel(new BorderLayout(16, 0));
        bottom.setOpaque(false);
        bottom.add(hint, BorderLayout.CENTER);
        bottom.add(reset, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);

        d.setContentPane(root);
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(owner);
        return d;
    }

    private static JPanel knobCell(Param prm) {
        JLabel value = Ui.text(prm.text(), Theme.MONO_MD, Theme.AMBER_LIGHT);
        value.setHorizontalAlignment(JLabel.CENTER);
        Knob knob = new Knob(prm, 58, () -> value.setText(prm.text()));
        knob.setToolTipText(prm.label);
        JLabel label = Ui.text(prm.label, Theme.LABEL_SM, Theme.TEXT_MUTED);
        label.setHorizontalAlignment(JLabel.CENTER);

        JPanel knobRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        knobRow.setOpaque(false);
        knobRow.add(knob);
        JPanel cell = new JPanel(new BorderLayout(0, 6));
        cell.setOpaque(false);
        cell.add(label, BorderLayout.NORTH);
        cell.add(knobRow, BorderLayout.CENTER);
        cell.add(value, BorderLayout.SOUTH);
        return cell;
    }
}
