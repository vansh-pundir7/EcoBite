import javax.swing.*;
import java.awt.*;

/** Paints a rounded vertical gradient behind its child components. */
class GradientPanel extends JPanel {
    private final Color start;
    private final Color end;
    private final int radius;

    GradientPanel(LayoutManager layout, Color start, Color end, int radius) {
        super(layout);
        this.start = start;
        this.end = end;
        this.radius = radius;
        setOpaque(false);
    }

    GradientPanel(LayoutManager layout, Color start, Color end) {
        this(layout, start, end, 20);
    }

    /** Paints the gradient surface with antialiased rounded corners. */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, start, getWidth(), getHeight(), end));
        g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
        g.dispose();
        super.paintComponent(graphics);
    }
}
