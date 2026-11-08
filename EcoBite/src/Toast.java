import javax.swing.*;
import java.awt.*;

/** Shows a short-lived, non-blocking notification owned by a frame. */
final class Toast {
    private Toast() {
    }

    /** Displays a fading toast near the bottom of its owner window. */
    static void show(Window owner, String message) {
        if (owner == null || !owner.isShowing()) {
            return;
        }
        JWindow window = new JWindow(owner);
        ToastSurface surface = new ToastSurface(message);
        window.setContentPane(surface);
        window.pack();
        Point location = owner.getLocationOnScreen();
        window.setLocation(location.x + (owner.getWidth() - window.getWidth()) / 2,
                location.y + owner.getHeight() - window.getHeight() - 34);
        Timer timer = new Timer(16, null);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                timer.stop();
            }
        });
        long start = System.currentTimeMillis();
        timer.addActionListener(event -> {
            long elapsed = System.currentTimeMillis() - start;
            surface.alpha = elapsed < 180 ? elapsed / 180f
                    : elapsed > 2300 ? Math.max(0, 1f - (elapsed - 2300) / 180f) : 1f;
            surface.repaint();
            if (elapsed >= 2480) {
                timer.stop();
                window.dispose();
            }
        });
        timer.start();
        window.setVisible(true);
    }

    private static final class ToastSurface extends JPanel {
        private final String message;
        private float alpha;

        ToastSurface(String message) {
            this.message = message;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(13, 20, 13, 20));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Math.max(240, getFontMetrics(LegacyUiStyle.BODY_BOLD)
                    .stringWidth(message) + 40), 52);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
            g.setColor(LegacyUiStyle.SURFACE_RAISED);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
            g.setColor(LegacyUiStyle.GREEN_LIGHT);
            g.fillRoundRect(0, 0, 5, getHeight(), 5, 5);
            g.setFont(LegacyUiStyle.BODY_BOLD);
            g.setColor(Color.WHITE);
            g.drawString(message, 18, getHeight() / 2 + g.getFontMetrics().getAscent() / 3);
            g.dispose();
        }
    }
}
