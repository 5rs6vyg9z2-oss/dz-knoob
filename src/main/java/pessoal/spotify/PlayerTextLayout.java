package pessoal.spotify;

import java.awt.*;

/** Linhas do player mantêm a altura medida, inclusive durante o redimensionamento. */
final class PlayerTextLayout implements LayoutManager {
    public void addLayoutComponent(String name, Component component) {}

    public void removeLayoutComponent(Component component) {}

    public Dimension preferredLayoutSize(Container parent) {
        Insets insets = parent.getInsets();
        int width = 0, height = 0;
        for (Component child : parent.getComponents()) {
            if (child.isVisible()) {
                Dimension size = child.getPreferredSize();
                width = Math.max(width, size.width);
                height += size.height;
            }
        }
        return new Dimension(
                width + insets.left + insets.right, height + insets.top + insets.bottom);
    }

    public Dimension minimumLayoutSize(Container parent) {
        return preferredLayoutSize(parent);
    }

    public void layoutContainer(Container parent) {
        Insets insets = parent.getInsets();
        int y = insets.top, width = Math.max(0, parent.getWidth() - insets.left - insets.right);
        for (Component child : parent.getComponents()) {
            if (child.isVisible()) {
                int height = child.getPreferredSize().height;
                child.setBounds(insets.left, y, width, height);
                y += height;
            }
        }
    }
}
