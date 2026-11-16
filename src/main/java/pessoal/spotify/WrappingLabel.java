package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/** Mede novamente o texto após mudar a largura ou a fonte; linhas nunca ficam espremidas. */
final class WrappingLabel extends JLabel {
    private int wrapWidth = 600;

    WrappingLabel(String text, int size, Color color) {
        super(text);
        setForeground(color);
        setFont(new Font("Segoe UI", size >= 20 ? Font.BOLD : Font.PLAIN, size));
        setAlignmentX(LEFT_ALIGNMENT);
    }

    public void setText(String text) {
        super.setText(
                text == null
                        ? ""
                        : text.startsWith("<html>")
                                ? text
                                : "<html>" + UiKit.escape(text) + "</html>");
    }

    void wrapWidth(int width) {
        int value = Math.max(100, width);
        if (wrapWidth != value) {
            wrapWidth = value;
            revalidate();
        }
    }

    public Dimension getPreferredSize() {
        Object renderer = getClientProperty(BasicHTML.propertyKey);
        if (renderer instanceof View view) {
            view.setSize(wrapWidth, 0);
            Insets insets = getInsets();
            return new Dimension(
                    wrapWidth + insets.left + insets.right,
                    (int) Math.ceil(view.getPreferredSpan(View.Y_AXIS))
                            + insets.top
                            + insets.bottom
                            + 3);
        }
        return super.getPreferredSize();
    }

    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    public Dimension getMinimumSize() {
        return new Dimension(0, getPreferredSize().height);
    }
}
