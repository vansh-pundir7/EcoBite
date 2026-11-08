import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;

/** Paints a rounded button with animated interaction states. */
final class RoundedButton extends JButton {
    private Color base = LegacyUiStyle.SURFACE_RAISED;
    private Color target = base;
    private Color current = base;
    private final Timer transition;

    RoundedButton(String text) {
        super(text);
        putClientProperty("ecobite.custom", Boolean.TRUE);
        setFont(LegacyUiStyle.BODY_BOLD);
        setForeground(LegacyUiStyle.TEXT);
        setFocusPainted(false);
        setBorderPainted(false);
        setContentAreaFilled(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(11, 18, 11, 18));
        setPreferredSize(new Dimension(150, 44));
        transition = new Timer(16, null);
        transition.addActionListener(event -> {
            current = blend(current, target, 0.24f);
            repaint();
            if (distance(current, target) < 3) {
                current = target;
                transition.stop();
            }
        });
        addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent event) {
                setTarget(enabledColor());
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent event) {
                setTarget(base);
            }

            @Override
            public void mousePressed(java.awt.event.MouseEvent event) {
                if (isEnabled()) {
                    setTarget(base.darker());
                }
            }

            @Override
            public void mouseReleased(java.awt.event.MouseEvent event) {
                setTarget(getModel().isRollover() ? enabledColor() : base);
            }
        });
        addPropertyChangeListener("enabled", event -> {
            setTarget(isEnabled() ? base : LegacyUiStyle.DISABLED);
            updateForeground();
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0
                    && !isDisplayable()) {
                transition.stop();
            }
        });
    }

    /** Applies the requested visual variant without changing its action. */
    void setVariant(String variant) {
        Color color = "danger".equals(variant) ? LegacyUiStyle.RED
                : "primary".equals(variant) ? LegacyUiStyle.BRAND : LegacyUiStyle.SURFACE_RAISED;
        base = color;
        updateForeground();
        setTarget(isEnabled() ? base : LegacyUiStyle.DISABLED);
    }

    private void updateForeground() {
        setForeground(isEnabled() && "primary".equals(getClientProperty("ecobite.buttonStyle"))
                ? LegacyUiStyle.BACKGROUND : LegacyUiStyle.TEXT);
    }

    private Color enabledColor() {
        return "primary".equals(getClientProperty("ecobite.buttonStyle"))
                ? LegacyUiStyle.GREEN_LIGHT : base.brighter();
    }

    private void setTarget(Color color) {
        target = color;
        if (!isDisplayable()) {
            current = color;
            repaint();
        } else if (!transition.isRunning()) {
            transition.start();
        } else {
            repaint();
        }
    }

    /** Paints the button fill and label with antialiasing. */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color fill = isEnabled() ? current : LegacyUiStyle.DISABLED;
        g.setColor(fill);
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
        if (getModel().isPressed() && isEnabled()) {
            g.setColor(new Color(0, 0, 0, 30));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
        }
        if (hasFocus() && isEnabled()) {
            g.setColor(LegacyUiStyle.GREEN_LIGHT);
            g.setStroke(new BasicStroke(2f));
            g.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 16, 16);
        }
        g.dispose();
        super.paintComponent(graphics);
    }

    private static Color blend(Color from, Color to, float amount) {
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * amount),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * amount),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * amount));
    }

    private static int distance(Color first, Color second) {
        return Math.abs(first.getRed() - second.getRed())
                + Math.abs(first.getGreen() - second.getGreen())
                + Math.abs(first.getBlue() - second.getBlue());
    }
}
