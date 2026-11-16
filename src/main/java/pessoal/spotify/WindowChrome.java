package pessoal.spotify;

import java.awt.*;
import java.awt.event.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Moldura integrada: preserva mover, redimensionar e os controles de janela. */
final class WindowChrome {
    private static final int EDGE = 7;

    static void install(JFrame frame) {
        Container body = frame.getContentPane();
        JPanel shell =
                new JPanel(new BorderLayout()) {
                    protected void paintComponent(Graphics graphics) {
                        super.paintComponent(graphics);
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(UiKit.bg());
                        g.fillRect(0, 0, getWidth(), getHeight());
                        g.setColor(
                                Appearance.mix(
                                        UiKit.text(), UiKit.bg(), frame.isActive() ? .20 : .1));
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                        g.dispose();
                    }
                };
        shell.setBorder(new EmptyBorder(EDGE, EDGE, EDGE, EDGE));
        JPanel titlebar =
                new JPanel(new BorderLayout(12, 0)) {
                    protected void paintComponent(Graphics g) {
                        super.paintComponent(g);
                        g.setColor(Appearance.mix(UiKit.text(), UiKit.bg(), .09));
                        g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                    }
                };
        titlebar.setOpaque(false);
        titlebar.setBorder(new EmptyBorder(0, 12, 1, 0));
        JLabel title = UiKit.label("DZ KnooB", 12, UiKit.WHITE);
        title.setBorder(new EmptyBorder(0, 4, 0, 0));
        JPanel left = UiKit.clear();
        left.setLayout(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.add(title);
        titlebar.add(left, BorderLayout.WEST);
        JPanel controls = UiKit.clear();
        controls.setLayout(new GridLayout(1, 3, 0, 0));
        controls.add(
                control(
                        "Minimizar",
                        0,
                        () -> frame.setExtendedState(frame.getExtendedState() | Frame.ICONIFIED)));
        controls.add(control("Maximizar / restaurar", 1, () -> maximize(frame)));
        controls.add(
                control(
                        "Fechar janela — manter na bandeja",
                        2,
                        () ->
                                frame.dispatchEvent(
                                        new WindowEvent(frame, WindowEvent.WINDOW_CLOSING))));
        titlebar.add(controls, BorderLayout.EAST);
        shell.add(titlebar, BorderLayout.NORTH);
        shell.add(body, BorderLayout.CENTER);
        frame.setContentPane(shell);
        MouseAdapter drag =
                new MouseAdapter() {
                    Point origin;
                    Rectangle initial;

                    public void mousePressed(MouseEvent e) {
                        if (!SwingUtilities.isLeftMouseButton(e)) {
                            return;
                        }
                        origin = e.getLocationOnScreen();
                        initial = frame.getBounds();
                    }

                    public void mouseDragged(MouseEvent e) {
                        if (origin == null) {
                            return;
                        }
                        Point point = e.getLocationOnScreen();
                        if ((frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0) {
                            frame.setExtendedState(Frame.NORMAL);
                            frame.setLocation(point.x - frame.getWidth() / 2, point.y - 18);
                            origin = point;
                            initial = frame.getBounds();
                        } else {
                            frame.setLocation(
                                    initial.x + point.x - origin.x, initial.y + point.y - origin.y);
                        }
                    }

                    public void mouseReleased(MouseEvent e) {
                        origin = null;
                    }

                    public void mouseClicked(MouseEvent e) {
                        if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                            maximize(frame);
                        }
                    }
                };
        for (Component target : new Component[] {titlebar, left, title}) {
            target.addMouseListener(drag);
            target.addMouseMotionListener(drag);
        }
        MouseAdapter resize =
                new MouseAdapter() {
                    Point origin;
                    Rectangle initial;
                    int edge;

                    public void mouseMoved(MouseEvent e) {
                        shell.setCursor(
                                Cursor.getPredefinedCursor(
                                        cursor(edges(e.getPoint(), shell.getSize()))));
                    }

                    public void mouseExited(MouseEvent e) {
                        if (origin == null) {
                            shell.setCursor(Cursor.getDefaultCursor());
                        }
                    }

                    public void mousePressed(MouseEvent e) {
                        if (!SwingUtilities.isLeftMouseButton(e)
                                || (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0) {
                            return;
                        }
                        edge = edges(e.getPoint(), shell.getSize());
                        if (edge != 0) {
                            origin = e.getLocationOnScreen();
                            initial = frame.getBounds();
                        }
                    }

                    public void mouseDragged(MouseEvent e) {
                        if (origin != null) {
                            Point point = e.getLocationOnScreen();
                            frame.setBounds(
                                    resized(
                                            initial,
                                            edge,
                                            point.x - origin.x,
                                            point.y - origin.y,
                                            frame.getMinimumSize()));
                        }
                    }

                    public void mouseReleased(MouseEvent e) {
                        origin = null;
                    }
                };
        shell.addMouseListener(resize);
        shell.addMouseMotionListener(resize);
        frame.addWindowListener(
                new WindowAdapter() {
                    public void windowActivated(WindowEvent e) {
                        shell.repaint();
                    }

                    public void windowDeactivated(WindowEvent e) {
                        shell.repaint();
                    }
                });
        frame.setMaximizedBounds(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds());
    }

    private static void maximize(JFrame frame) {
        frame.setExtendedState(
                (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0
                        ? Frame.NORMAL
                        : Frame.MAXIMIZED_BOTH);
    }

    static JButton control(String name, int type, Runnable action) {
        JButton button =
                new JButton() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (getModel().isRollover() || hasFocus()) {
                            g.setColor(
                                    type == 2
                                            ? new Color(190, 45, 60)
                                            : Appearance.mix(UiKit.text(), UiKit.bg(), .12));
                            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                        }
                        g.setColor(UiKit.text());
                        g.setStroke(new BasicStroke(1.3f));
                        int x = getWidth() / 2 - 5, y = getHeight() / 2 - 5;
                        if (type == 0) {
                            g.drawLine(x, y + 8, x + 10, y + 8);
                        } else if (type == 1) {
                            g.drawRect(x, y, 10, 10);
                        } else {
                            g.drawLine(x, y, x + 10, y + 10);
                            g.drawLine(x + 10, y, x, y + 10);
                        }
                        g.dispose();
                    }
                };
        button.setPreferredSize(new Dimension(44, 36));
        button.setBorder(new EmptyBorder(0, 0, 0, 0));
        button.setContentAreaFilled(false);
        button.setToolTipText(name);
        button.getAccessibleContext().setAccessibleName(name);
        button.addActionListener(e -> action.run());
        return button;
    }

    private static int edges(Point point, Dimension size) {
        return (point.x < EDGE ? 1 : point.x >= size.width - EDGE ? 2 : 0)
                | (point.y < EDGE ? 4 : point.y >= size.height - EDGE ? 8 : 0);
    }

    private static int cursor(int edge) {
        return switch (edge) {
            case 1 -> Cursor.W_RESIZE_CURSOR;
            case 2 -> Cursor.E_RESIZE_CURSOR;
            case 4 -> Cursor.N_RESIZE_CURSOR;
            case 8 -> Cursor.S_RESIZE_CURSOR;
            case 5, 10 -> Cursor.NW_RESIZE_CURSOR;
            case 6, 9 -> Cursor.NE_RESIZE_CURSOR;
            default -> Cursor.DEFAULT_CURSOR;
        };
    }

    static Rectangle resized(Rectangle initial, int edge, int dx, int dy, Dimension minimum) {
        Rectangle result = new Rectangle(initial);
        if ((edge & 1) != 0) {
            result.width = Math.max(minimum.width, initial.width - dx);
            result.x = initial.x + initial.width - result.width;
        }
        if ((edge & 2) != 0) {
            result.width = Math.max(minimum.width, initial.width + dx);
        }
        if ((edge & 4) != 0) {
            result.height = Math.max(minimum.height, initial.height - dy);
            result.y = initial.y + initial.height - result.height;
        }
        if ((edge & 8) != 0) {
            result.height = Math.max(minimum.height, initial.height + dy);
        }
        return result;
    }

    static void verify() {
        Rectangle start = new Rectangle(80, 90, 1100, 800);
        Dimension min = new Dimension(760, 520);
        for (int edge : new int[] {1, 2, 4, 8, 5, 6, 9, 10}) {
            for (int delta : new int[] {-2000, -20, 0, 20, 2000}) {
                Rectangle end = resized(start, edge, delta, delta, min);
                if (end.width < min.width || end.height < min.height) {
                    throw new AssertionError("Tamanho mínimo violado");
                }
                if ((edge & 1) != 0 && end.x + end.width != start.x + start.width) {
                    throw new AssertionError("Borda oposta deslocada");
                }
                if ((edge & 4) != 0 && end.y + end.height != start.y + start.height) {
                    throw new AssertionError("Borda oposta deslocada");
                }
            }
        }
        System.out.println("Moldura: oito direções de redimensionamento e limites verificados.");
    }
}
