package pessoal.spotify;

import java.awt.*;

import javax.swing.*;

/** Centraliza o painel em monitores largos e permite rolagem em janelas baixas. */
final class ResponsiveSurface extends JPanel implements Scrollable {
    private final JComponent content;
    private final java.util.function.IntConsumer resize;

    ResponsiveSurface(JComponent content, Color background) {
        this(content, background, width -> {});
    }

    ResponsiveSurface(JComponent content, Color background, java.util.function.IntConsumer resize) {
        this.resize = resize;
        this.content = content;
        setLayout(null);
        setBackground(background);
        add(content);
    }

    public Dimension getPreferredSize() {
        return new Dimension(820, Math.max(760, content.getPreferredSize().height));
    }

    public void doLayout() {
        int width = getWidth();
        resize.accept(width);
        for (Component child : content.getComponents()) {
            if (child instanceof JComponent item) {
                item.setMaximumSize(
                        new Dimension(Integer.MAX_VALUE, item.getPreferredSize().height + 4));
            }
        }
        int height = Math.max(getPreferredSize().height, getHeight());
        content.setBounds(0, 0, width, height);
        content.doLayout();
    }

    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 24;
    }

    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(24, visible.height - 48);
    }

    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport viewport
                && viewport.getHeight() >= getPreferredSize().height;
    }
}
