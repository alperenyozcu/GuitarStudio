package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import guitarstudio.project.ProjectStore;
import guitarstudio.ui.widgets.FlatButton;

/** The "Yeni proje" window: name, place, tempo and first track. It only returns the answers. */
final class NewProjectDialog extends JDialog {

    private static final int WIDTH = 480;
    private static final int[] BEATS = {4, 3, 2, 5, 6};

    private final JTextField name = field();
    private final JTextField place = field();
    private final JTextField bpm = field();
    private final JComboBox<String> meter = new JComboBox<>(new String[]{"4/4", "3/4", "2/4", "5/4", "6/8"});
    private final JTextField track = field();
    private final JCheckBox metronome = box(tr("Metronom açık"));
    private final JCheckBox countIn = box(tr("Kayıttan önce bir ölçü say"));
    private final JLabel info = Ui.text(" ", Theme.BODY_SM, Theme.TEXT_MUTED);
    private final FlatButton create = FlatButton.primary(tr("Projeyi oluştur")).height(40);
    private ProjectStore.NewProject result;

    /** Shows the window and waits. Null when the user cancelled. */
    static ProjectStore.NewProject ask(Window owner) {
        NewProjectDialog d = new NewProjectDialog(owner);
        d.setVisible(true); // modal
        return d.result;
    }

    NewProjectDialog(Window owner) {
        super(owner, tr("Yeni proje"), ModalityType.APPLICATION_MODAL);
        setIconImages(Theme.appIcons());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        name.setText(ProjectStore.freshFolder().getName());
        place.setText(ProjectStore.defaultRoot().getPath());
        place.setFont(Theme.MONO_SM);
        bpm.setText("112");
        track.setText(tr("Gitar"));

        JPanel p = Ui.column();
        p.setOpaque(true);
        p.setBackground(Theme.CONTAINER);
        p.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        p.add(Ui.field(tr("Proje adı"), name));
        p.add(Ui.gap(12));
        JPanel placeRow = Ui.border(6, 0);
        placeRow.add(place, BorderLayout.CENTER);
        FlatButton pick = FlatButton.secondary("...");
        pick.setToolTipText(tr("Klasör seç"));
        pick.addActionListener(e -> {
            File dir = FileDialogs.pickFolder(this, tr("Projenin kaydedileceği yer"), new File(place.getText().trim()), tr("Klasörü seç"));
            if (dir != null) place.setText(dir.getAbsolutePath());
        });
        placeRow.add(pick, BorderLayout.EAST);
        p.add(Ui.field(tr("Projenin kaydedileceği yer"), placeRow));
        p.add(Ui.gap(6));
        p.add(Ui.full(info));
        p.add(Ui.gap(12));
        JPanel row = new JPanel(new GridLayout(1, 3, 12, 0));
        row.setOpaque(false);
        row.add(Ui.field(tr("Tempo (BPM)"), bpm));
        row.add(Ui.field(tr("Ölçü"), meter));
        row.add(Ui.field(tr("İlk kanalın adı"), track));
        p.add(Ui.full(row));
        p.add(Ui.gap(12));
        p.add(Ui.left(metronome));
        p.add(Ui.gap(6));
        p.add(Ui.left(countIn));
        p.add(Ui.gap(18));
        FlatButton cancel = FlatButton.secondary(tr("Vazgeç")).height(40);
        cancel.addActionListener(e -> dispose());
        create.addActionListener(e -> finish());
        JPanel buttons = new JPanel(new GridLayout(1, 2, 12, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(create);
        p.add(Ui.full(buttons, 40));
        setContentPane(p);

        DocumentListener check = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { check(); }
            @Override public void removeUpdate(DocumentEvent e) { check(); }
            @Override public void changedUpdate(DocumentEvent e) { check(); }
        };
        for (JTextField f : new JTextField[]{name, place, bpm, track}) {
            f.getDocument().addDocumentListener(check);
            f.addActionListener(e -> finish()); // Enter
        }
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) {
                name.requestFocusInWindow();
                name.selectAll(); // typing replaces the suggested name
            }
        });
        check();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    @Override public Dimension getPreferredSize() { return new Dimension(WIDTH, super.getPreferredSize().height); }

    private static JTextField field() {
        JTextField f = new JTextField();
        f.setFont(Theme.BODY_MD);
        f.setBorder(Theme.field(6, 8));
        return f;
    }

    private static JCheckBox box(String text) {
        JCheckBox b = new JCheckBox(text);
        b.setFont(Theme.BODY_MD);
        b.setIconTextGap(6);
        b.setOpaque(false);
        return b;
    }

    private File folder() { return new File(place.getText().trim(), ProjectStore.folderName(name.getText())); }

    private double tempo() {
        try {
            return Double.parseDouble(bpm.getText().trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** What has to be corrected, or null. */
    private String problem() {
        if (ProjectStore.folderName(name.getText()).isEmpty()) return tr("Projeye bir ad yaz.");
        if (!new File(place.getText().trim()).isAbsolute()) return tr("Projenin kaydedileceği klasörü seç.");
        String[] inside = folder().list();
        if (folder().isFile() || (inside != null && inside.length > 0)) return tr("Bu adda bir klasör zaten var: başka bir ad yaz.");
        double t = tempo();
        if (!(t >= 30 && t <= 300)) return tr("Tempo 30 ile 300 arasında olmalı.");
        if (track.getText().isBlank()) return tr("İlk kanala bir ad yaz.");
        return null;
    }

    /** Shows where the project will be, or what is wrong. */
    private void check() {
        String wrong = problem();
        create.setEnabled(wrong == null);
        say(wrong != null ? wrong : tr("Klasör: {0}", Theme.shortPath(folder())), wrong != null);
    }

    private void say(String text, boolean wrong) {
        info.setText(text);
        info.setToolTipText(wrong ? null : folder().getPath());
        info.setForeground(wrong ? Theme.ERROR_TEXT : Theme.TEXT_MUTED);
    }

    private void finish() {
        if (problem() != null) return;
        File folder = folder();
        try { // can the project be written there? (read-only place, unplugged drive...)
            boolean existed = folder.isDirectory();
            Files.createDirectories(folder.toPath());
            Files.delete(Files.createTempFile(folder.toPath(), "test", null));
            if (!existed) Files.delete(folder.toPath()); // made again when the project is saved
        } catch (IOException | RuntimeException e) {
            say(tr("Bu klasöre yazılamıyor: başka bir yer seç."), true);
            return;
        }
        result = new ProjectStore.NewProject(name.getText().trim(), folder, tempo(), BEATS[meter.getSelectedIndex()],
                metronome.isSelected(), countIn.isSelected(), track.getText().trim());
        dispose();
    }
}
