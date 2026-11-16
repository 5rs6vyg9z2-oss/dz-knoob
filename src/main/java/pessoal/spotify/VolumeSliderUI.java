package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.plaf.basic.BasicSliderUI;

/** Trilha arredondada; mantém arraste, foco e teclado do slider Swing. */
final class VolumeSliderUI extends BasicSliderUI {
    VolumeSliderUI(JSlider slider) {
        super(slider);
    }

    protected Dimension getThumbSize() {
        return new Dimension(22, 22);
    }

    public void paintTrack(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int x = trackRect.x + (trackRect.width - 10) / 2,
                top = yPositionForValue(100),
                bottom = yPositionForValue(0),
                level = yPositionForValue(slider.getValue());
        Color accent = UiKit.accent();
        g.setColor(Appearance.mix(UiKit.text(), UiKit.bg(), .12));
        g.fillRoundRect(x, top, 10, bottom - top + 1, 10, 10);
        if (slider.isEnabled()) {
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28));
            g.fillRoundRect(x - 5, level, 20, bottom - level + 1, 20, 20);
            g.setPaint(new GradientPaint(x, level, accent.brighter(), x, bottom, accent));
            g.fillRoundRect(x, level, 10, Math.max(1, bottom - level + 1), 10, 10);
        }
        g.dispose();
    }

    public void paintThumb(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int x = thumbRect.x, y = thumbRect.y;
        Color accent = UiKit.accent();
        g.setColor(new Color(0, 0, 0, 65));
        g.fillOval(x + 2, y + 3, 19, 19);
        g.setColor(slider.isEnabled() ? accent : Appearance.mix(UiKit.text(), UiKit.bg(), .3));
        g.fillOval(x, y, 22, 22);
        g.setColor(
                slider.isEnabled() ? UiKit.text() : Appearance.mix(UiKit.text(), UiKit.bg(), .6));
        g.fillOval(x + 4, y + 4, 14, 14);
        g.dispose();
    }

    public void paintFocus(Graphics graphics) {
        if (!slider.isFocusOwner()) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        g.setColor(UiKit.accent());
        g.setStroke(new BasicStroke(1));
        g.drawRoundRect(thumbRect.x - 3, thumbRect.y - 3, 28, 28, 28, 28);
        g.dispose();
    }

    protected void scrollDueToClickInTrack(int direction) {
        Point point = slider.getMousePosition();
        if (point != null) {
            slider.setValue(valueForYPosition(point.y));
        } else {
            super.scrollDueToClickInTrack(direction);
        }
    }
}
