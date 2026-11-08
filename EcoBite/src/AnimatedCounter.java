import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.text.DecimalFormat;

/** Animates a numeric label toward its latest target value. */
final class AnimatedCounter extends JLabel {
    private static final DecimalFormat FORMAT = new DecimalFormat("#,##0.##");
    private double value;
    private double target;
    private final Timer timer;

    AnimatedCounter(Color color) {
        super("--", SwingConstants.CENTER);
        setFont(new Font("SansSerif", Font.BOLD, 23));
        setForeground(color);
        putClientProperty("ecobite.keepStyle", Boolean.TRUE);
        timer = new Timer(16, null);
        timer.addActionListener(event -> {
            value += (target - value) * 0.18;
            if (Math.abs(target - value) < 0.05) {
                value = target;
                timer.stop();
            }
            setText(FORMAT.format(value));
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0
                    && !isDisplayable()) {
                timer.stop();
            }
        });
    }

    /** Starts a count-up or count-down animation to the given value. */
    void setValue(double next) {
        target = next;
        timer.restart();
    }
}
