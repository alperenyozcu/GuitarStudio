package guitarstudio.ui.widgets;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;

import guitarstudio.ui.Theme;

/** Drop-down list in the design's style: dark field, 1 px line, chevron on the right. */
public class FlatComboBoxUI extends BasicComboBoxUI {

    public static ComponentUI createUI(JComponent c) { return new FlatComboBoxUI(); }

    @Override
    public void installUI(JComponent c) {
        super.installUI(c);
        comboBox.setBorder(new LineBorder(Theme.LINE, 4));
        comboBox.setOpaque(false);
        comboBox.setFocusable(false); // the space bar is play/stop for the whole window
    }

    @Override
    protected JButton createArrowButton() {
        JButton b = new JButton(new Glyph(Glyph.CHEVRON, 18, Theme.TEXT_MUTED));
        b.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        b.setContentAreaFilled(false);
        b.setFocusable(false);
        b.setOpaque(false);
        return b;
    }

    @Override
    protected ListCellRenderer<Object> createRenderer() {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, false);
                setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
                setFont(comboBox.getFont());
                if (index < 0) {           // the closed field itself
                    setOpaque(false);
                    setForeground(comboBox.isEnabled() ? Theme.TEXT : Theme.TEXT_MUTED);
                } else {
                    setOpaque(true);
                    setBackground(selected ? Theme.CONTAINER_HIGHEST : Theme.CONTAINER);
                    setForeground(selected ? Theme.AMBER_LIGHT : Theme.TEXT);
                }
                return this;
            }
        };
    }

    @Override
    protected ComboPopup createPopup() {
        BasicComboPopup p = new BasicComboPopup(comboBox);
        p.setBorder(new LineBorder(Theme.OUTLINE, 0));
        p.getList().setBackground(Theme.CONTAINER);
        return p;
    }

    @Override
    public void paint(Graphics g0, JComponent c) {
        java.awt.Graphics2D g = Theme.smooth(g0);
        g.setColor(comboBox.isEnabled() ? Theme.SURFACE_LOWEST : Theme.CONTAINER);
        g.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 8, 8);
        g.dispose();
        super.paint(g0, c);
    }

    @Override
    public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
        // the rounded background is painted in paint()
    }

    @Override
    public Dimension getMinimumSize(JComponent c) {
        Dimension d = super.getMinimumSize(c);
        return new Dimension(d.width, Math.max(d.height, 34));
    }
}
