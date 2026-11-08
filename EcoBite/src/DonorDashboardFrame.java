import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows the signed-in donor's donation totals and shortcuts. */
public class DonorDashboardFrame extends JFrame {
    private final JLabel clock = new JLabel();
    private final JLabel[] values = new JLabel[5];
    private final JButton bell = new RoundedButton("NOTIFICATIONS");
    private final Timer refreshTimer;
    private final Timer clockTimer;
    private final IdleLogoutManager idleLogout;

    /** Creates the home screen for donor users. */
    public DonorDashboardFrame() {
        Access.requireDonor();
        LegacyUiStyle.prepare();
        setSize(980, 650);
        setMinimumSize(new Dimension(820, 560));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Donor Dashboard", Session.fullName()), BorderLayout.NORTH);
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.setBorder(BorderFactory.createEmptyBorder(12, 20, 6, 20));
        heading.add(LegacyUiStyle.createIntro("Your food donations",
                "Track every donation from listing to delivery."), BorderLayout.WEST);
        clock.setForeground(LegacyUiStyle.GREEN_LIGHT);
        heading.add(clock, BorderLayout.EAST);
        content.add(heading, BorderLayout.NORTH);
        JPanel cards = new JPanel(new GridLayout(1, 5, 10, 0));
        cards.setOpaque(false);
        String[] labels = {"Donated KG", "Available", "Requested", "Completed", "Discarded"};
        for (int i = 0; i < labels.length; i++) {
            values[i] = new JLabel("0", SwingConstants.CENTER);
            addCard(cards, labels[i], values[i]);
        }
        content.add(cards, BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(content), BorderLayout.CENTER);

        JPanel menu = new JPanel(new GridLayout(2, 4, 8, 8));
        menu.setBorder(BorderFactory.createEmptyBorder(12, 18, 18, 18));
        menu.add(nav("ADD FOOD", () -> new AddFoodFrame().setVisible(true)));
        menu.add(nav("MY DONATIONS", () -> new MyDonationsFrame(false).setVisible(true)));
        menu.add(nav("MY HISTORY", () -> new MyDonationsFrame(true).setVisible(true)));
        menu.add(bell);
        menu.add(nav("PROFILE", () -> new ProfileFrame().setVisible(true)));
        menu.add(nav("CHANGE PASSWORD", () -> new ChangePasswordFrame(false).setVisible(true)));
        menu.add(nav("HELP / ABOUT", () -> new HelpFrame().setVisible(true)));
        menu.add(nav("LOG OUT", this::logout));
        add(menu, BorderLayout.SOUTH);
        bell.addActionListener(event -> new NotificationsFrame().setVisible(true));

        refreshTimer = new Timer(15_000, event -> loadSummary());
        clockTimer = new Timer(1000, event -> updateClock());
        refreshTimer.start();
        clockTimer.start();
        idleLogout = new IdleLogoutManager(this);
        loadSummary();
        updateClock();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                refreshTimer.stop();
                clockTimer.stop();
                idleLogout.stop();
            }
        });
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads totals for donations belonging to the signed-in donor. */
    private void loadSummary() {
        Access.requireDonor();
        String sql = "SELECT COALESCE(SUM(quantity),0), "
                + "COALESCE(SUM(CASE WHEN status='AVAILABLE' THEN quantity ELSE 0 END),0), "
                + "COALESCE(SUM(CASE WHEN status='REQUESTED' THEN quantity ELSE 0 END),0), "
                + "COALESCE(SUM(CASE WHEN status='COMPLETED' THEN quantity ELSE 0 END),0), "
                + "COALESCE(SUM(CASE WHEN status='DISCARDED' THEN quantity ELSE 0 END),0) "
                + "FROM food WHERE donor_id=?";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    for (int i = 0; i < values.length; i++) {
                        values[i].setText(String.format("%.2f", result.getDouble(i + 1)));
                    }
                }
            }
            bell.setText("NOTIFICATIONS (" + Notifications.unreadCount() + ")");
        } catch (Exception ex) {
            System.err.println("EcoBite donor dashboard load failed: " + ex.getMessage());
            values[0].setText("Unavailable");
        }
    }

    /** Updates the dashboard clock once each second. */
    private void updateClock() {
        clock.setText(java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy  HH:mm:ss")));
    }

    /** Adds one themed dashboard statistic card. */
    private void addCard(JPanel cards, String title, JLabel value) {
        JPanel card = new GradientPanel(new BorderLayout(0, 8),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(16, 8, 16, 8));
        JLabel heading = new JLabel(title, SwingConstants.CENTER);
        heading.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(heading);
        value.setFont(new Font("SansSerif", Font.BOLD, 21));
        value.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(value);
        card.add(heading, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        cards.add(card);
    }

    /** Creates a donor navigation button with a role check. */
    private JButton nav(String text, Runnable action) {
        JButton button = new RoundedButton(text);
        button.addActionListener(event -> {
            Access.requireDonor();
            action.run();
        });
        return button;
    }

    /** Logs out the donor and returns to sign in. */
    private void logout() {
        Access.requireDonor();
        try {
            ActivityLog.record("LOGOUT", "Signed out.");
        } catch (Exception ex) {
            System.err.println("EcoBite logout log failed: " + ex.getMessage());
        }
        Session.clear();
        Session.closeOpenFrames();
        new LoginFrame().setVisible(true);
    }
}
