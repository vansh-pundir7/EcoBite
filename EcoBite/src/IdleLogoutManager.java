import java.awt.AWTEvent;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.Timer;

/** Logs out an account after fifteen minutes without input. */
final class IdleLogoutManager {
    private static final long WARNING_AFTER = 14 * 60 * 1000L + 30_000L;
    private static final long LOGOUT_AFTER = 15 * 60 * 1000L;
    private final JFrame owner;
    private final AWTEventListener activityListener;
    private final Timer timer;
    private long lastActivity = System.currentTimeMillis();
    private boolean warningShown;

    /** Starts idle monitoring for one signed-in dashboard. */
    IdleLogoutManager(JFrame owner) {
        this.owner = owner;
        activityListener = this::activity;
        Toolkit.getDefaultToolkit().addAWTEventListener(activityListener,
                AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK
                        | AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK);
        timer = new Timer(1000, event -> checkIdle());
        timer.start();
        owner.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                stop();
            }
        });
    }

    /** Stops the timer and global input listener. */
    void stop() {
        timer.stop();
        Toolkit.getDefaultToolkit().removeAWTEventListener(activityListener);
    }

    /** Records keyboard and mouse input from EcoBite windows. */
    private void activity(AWTEvent event) {
        if (event.getSource() instanceof java.awt.Component component
                && javax.swing.SwingUtilities.getWindowAncestor(component) != null) {
            lastActivity = System.currentTimeMillis();
            warningShown = false;
        }
    }

    /** Shows a warning and ends the session at the idle limit. */
    private void checkIdle() {
        long idle = System.currentTimeMillis() - lastActivity;
        if (idle >= LOGOUT_AFTER) {
            logout();
        } else if (idle >= WARNING_AFTER && !warningShown) {
            warningShown = true;
            int answer = JOptionPane.showOptionDialog(owner,
                    "You will be signed out in 30 seconds due to inactivity.",
                    "Session Timeout", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, new String[]{"Stay Signed In", "Log Out"}, "Stay Signed In");
            if (answer == 0) {
                lastActivity = System.currentTimeMillis();
                warningShown = false;
            } else {
                logout();
            }
        }
    }

    /** Writes the logout event and returns to sign in. */
    private void logout() {
        timer.stop();
        Toolkit.getDefaultToolkit().removeAWTEventListener(activityListener);
        try {
            ActivityLog.record("LOGOUT", "Signed out after inactivity.");
        } catch (Exception ex) {
            System.err.println("EcoBite logout log failed: " + ex.getMessage());
        }
        Session.clear();
        Session.closeOpenFrames();
        new LoginFrame().setVisible(true);
    }
}
