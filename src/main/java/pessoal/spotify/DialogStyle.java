package pessoal.spotify;

import java.awt.*;
import java.awt.event.*;
import java.util.*;

import javax.swing.*;
import javax.swing.border.*;

/** Uma seção de cada vez, com cabeçalho consistente e fechamento por Escape ou clique fora. */
final class DialogStyle {
    private static final Set<JDialog> dialogs = Collections.newSetFromMap(new WeakHashMap<>());

    static void install(JDialog dialog, String title, boolean dispose) {
        dialog.setUndecorated(true);
        Container body = dialog.getContentPane();
        styleScroll(body);
        boolean mainChrome =
                Boolean.TRUE.equals(dialog.getRootPane().getClientProperty("knoob.mainChrome"));
        JPanel shell =
                new JPanel(new BorderLayout()) {
                    protected void paintComponent(Graphics graphics) {
                        super.paintComponent(graphics);
                        if (mainChrome) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            g.setRenderingHint(
                                    RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setColor(
                                    Appearance.mix(
                                            UiKit.text(),
                                            UiKit.bg(),
                                            dialog.isActive() ? .20 : .1));
                            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                            g.dispose();
                        }
                    }
                };
        shell.setBackground(UiKit.bg());
        shell.setBorder(
                new CompoundBorder(
                        new LineBorder(Appearance.mix(UiKit.accent(), UiKit.bg(), .35), 1, true),
                        new EmptyBorder(6, 6, 6, 6)));
        JPanel heading = UiKit.clear();
        heading.setLayout(new BorderLayout(16, 0));
        heading.setBorder(new EmptyBorder(12, 16, 12, 12));
        JPanel labels = UiKit.clear();
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
        labels.add(UiKit.label("DZ KNOOB", 10, UiKit.GREEN));
        labels.add(Box.createVerticalStrut(5));
        labels.add(UiKit.label(title, 21, UiKit.WHITE));
        heading.add(labels, BorderLayout.CENTER);
        Runnable close =
                () -> {
                    if (dispose) {
                        dialog.dispose();
                    } else {
                        dialog.setVisible(false);
                    }
                };
        JButton x = UiKit.button("×", false, close);
        x.setToolTipText("Fechar");
        heading.add(x, BorderLayout.EAST);
        if (mainChrome) {
            shell.setBorder(new EmptyBorder(7, 7, 7, 7));
            heading.setBorder(new EmptyBorder(0, 12, 1, 0));
            labels.removeAll();
            labels.add(UiKit.label("DZ KnooB · " + title, 12, UiKit.WHITE));
            heading.remove(x);
            heading.add(WindowChrome.control("Fechar", 2, close), BorderLayout.EAST);
        }
        shell.add(heading, BorderLayout.NORTH);
        shell.add(body, BorderLayout.CENTER);
        dialog.setContentPane(shell);
        Point[] origin = {null};
        heading.addMouseListener(
                new MouseAdapter() {
                    public void mousePressed(MouseEvent e) {
                        origin[0] = e.getPoint();
                    }
                });
        heading.addMouseMotionListener(
                new MouseMotionAdapter() {
                    public void mouseDragged(MouseEvent e) {
                        if (origin[0] != null) {
                            Point point = e.getLocationOnScreen();
                            dialog.setLocation(point.x - origin[0].x, point.y - origin[0].y);
                        }
                    }
                });
        shell.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        shell.getActionMap()
                .put(
                        "close",
                        new AbstractAction() {
                            public void actionPerformed(ActionEvent e) {
                                close.run();
                            }
                        });
        dialog.getRootPane().putClientProperty("knoob.dispose", dispose);
        dialogs.add(dialog);
        dialog.addComponentListener(
                new ComponentAdapter() {
                    public void componentShown(ComponentEvent e) {
                        for (JDialog other : new ArrayList<>(dialogs)) {
                            if (other != dialog
                                    && other.getOwner() == dialog.getOwner()
                                    && other.isVisible()) {
                                if (Boolean.TRUE.equals(
                                        other.getRootPane().getClientProperty("knoob.dispose"))) {
                                    other.dispose();
                                } else {
                                    other.setVisible(false);
                                }
                            }
                        }
                    }
                });
        AWTEventListener outside =
                event -> {
                    if (event instanceof MouseEvent e
                            && e.getID() == MouseEvent.MOUSE_PRESSED
                            && dialog.isVisible()) {
                        Window window =
                                e.getComponent() == null
                                        ? null
                                        : SwingUtilities.getWindowAncestor(e.getComponent());
                        if (window != null && !belongs(window, dialog)) {
                            close.run();
                        }
                    }
                };
        Toolkit.getDefaultToolkit().addAWTEventListener(outside, AWTEvent.MOUSE_EVENT_MASK);
        dialog.addWindowFocusListener(
                new WindowAdapter() {
                    public void windowLostFocus(WindowEvent e) {
                        Window opposite = e.getOppositeWindow();
                        if (dialog.isVisible() && !belongs(opposite, dialog)) {
                            close.run();
                        }
                    }
                });
        dialog.addWindowListener(
                new WindowAdapter() {
                    public void windowClosed(WindowEvent e) {
                        dialogs.remove(dialog);
                        Toolkit.getDefaultToolkit().removeAWTEventListener(outside);
                    }
                });
        Rectangle bounds =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        dialog.setSize(
                Math.min(dialog.getWidth(), bounds.width - 32),
                Math.min(dialog.getHeight(), bounds.height - 32));
    }

    private static boolean belongs(Window window, Window dialog) {
        for (Window current = window; current != null; current = current.getOwner()) {
            if (current == dialog) {
                return true;
            }
        }
        return false;
    }

    private static void styleScroll(Component component) {
        if (component instanceof JScrollPane scroll) {
            scroll.setBorder(null);
            scroll.getViewport().setBackground(UiKit.bg());
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setUnitIncrement(24);
            bar.setPreferredSize(new Dimension(10, 0));
            bar.setUI(
                    new javax.swing.plaf.basic.BasicScrollBarUI() {
                        protected void configureScrollBarColors() {
                            thumbColor = Appearance.mix(UiKit.accent(), UiKit.bg(), .35);
                            trackColor = UiKit.bg();
                        }

                        protected JButton createDecreaseButton(int orientation) {
                            JButton button = new JButton();
                            button.setPreferredSize(new Dimension(0, 0));
                            return button;
                        }

                        protected JButton createIncreaseButton(int orientation) {
                            return createDecreaseButton(orientation);
                        }
                    });
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                styleScroll(child);
            }
        }
    }

    static void verify() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    JFrame frame = new JFrame();
                    JDialog first = new JDialog(frame), second = new JDialog(frame);
                    try {
                        frame.setSize(600, 400);
                        first.setSize(350, 220);
                        second.setSize(350, 220);
                        install(first, "Primeira", false);
                        install(second, "Segunda", false);
                        first.setVisible(true);
                        second.setVisible(true);
                        second.dispatchEvent(
                                new ComponentEvent(second, ComponentEvent.COMPONENT_SHOWN));
                        if (first.isVisible() || !second.isVisible()) {
                            throw new AssertionError("Janelas acumuladas");
                        }
                        JButton outside = new JButton();
                        frame.add(outside);
                        outside.dispatchEvent(
                                new MouseEvent(
                                        outside,
                                        MouseEvent.MOUSE_PRESSED,
                                        System.currentTimeMillis(),
                                        0,
                                        1,
                                        1,
                                        1,
                                        false));
                        if (second.isVisible()) {
                            throw new AssertionError("Clique fora não fechou");
                        }
                        System.out.println(
                                "Janelas verificadas: exclusividade e fechamento ao clicar fora.");
                    } finally {
                        first.dispose();
                        second.dispose();
                        frame.dispose();
                    }
                });
    }
}
