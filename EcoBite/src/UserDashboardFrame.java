import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Shows the signed-in NGO or donor their own dashboard and menu. */
public class UserDashboardFrame extends JFrame {
    private final JLabel[] values;
    private final JLabel clock = new JLabel();
    private final RoundedButton notifications =
            new RoundedButton("\uD83D\uDD14  Notifications (0)");
    private final Timer refreshTimer;
    private final Timer clockTimer;
    private final IdleLogoutManager idleLogout;

    /** Creates the private dashboard for the signed-in user. */
    public UserDashboardFrame() {
        Access.requireUser();
        LegacyUiStyle.prepare();
        boolean ngo = Session.hasUserType("NGO");
        setSize(980, 680);
        setMinimumSize(new Dimension(820, 600));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(LegacyUiStyle.createHeader("User Dashboard", Session.fullName()),
                BorderLayout.NORTH);
        JPanel headerDetails = new JPanel(new BorderLayout(12, 0));
        headerDetails.setBorder(BorderFactory.createEmptyBorder(8, 22, 8, 22));
        JLabel roleBadge = new JLabel(ngo ? "  NGO  " : "  DONOR  ", SwingConstants.CENTER);
        roleBadge.setOpaque(true);
        roleBadge.setBackground(ngo ? LegacyUiStyle.TEAL : LegacyUiStyle.ORANGE);
        roleBadge.setForeground(LegacyUiStyle.BACKGROUND);
        roleBadge.setFont(LegacyUiStyle.BODY_BOLD);
        LegacyUiStyle.preserveLabelStyle(roleBadge);
        headerDetails.add(roleBadge, BorderLayout.WEST);
        clock.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(clock);
        headerDetails.add(clock, BorderLayout.CENTER);
        LegacyUiStyle.setButtonStyle(notifications, "primary");
        headerDetails.add(notifications, BorderLayout.EAST);
        header.add(headerDetails, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        String[] titles = ngo
                ? new String[]{"Available food KG", "My pending", "My completed", "My rejected"}
                : new String[]{"My donations KG", "Available", "Requested", "Completed", "Discarded"};
        values = new JLabel[titles.length];
        JPanel cards = new JPanel(new GridLayout(1, titles.length, 12, 0));
        cards.setOpaque(false);
        cards.setBorder(BorderFactory.createEmptyBorder(24, 22, 24, 22));
        for (int i = 0; i < titles.length; i++) {
            values[i] = new JLabel("0", SwingConstants.CENTER);
            addCard(cards, titles[i], values[i]);
        }
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(LegacyUiStyle.createIntro(
                ngo ? "Food for your community" : "Your food donations",
                ngo ? "Find human food and follow your own requests."
                        : "Track your own donations from listing to delivery."),
                BorderLayout.NORTH);
        content.add(cards, BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(content), BorderLayout.CENTER);

        JPanel menu = new JPanel(new GridLayout(2, 4, 9, 9));
        menu.setBorder(BorderFactory.createEmptyBorder(10, 20, 18, 20));
        if (ngo) {
            menu.add(nav("Available Food", () -> new NgoAvailableFoodFrame().setVisible(true)));
            menu.add(nav("My Requests", () -> new NgoRequestsFrame().setVisible(true)));
            menu.add(nav("History", () -> new NgoHistoryFrame().setVisible(true)));
        } else {
            menu.add(nav("Add Food", () -> new AddFoodFrame().setVisible(true)));
            menu.add(nav("My Donations", () -> new MyDonationsFrame(false).setVisible(true)));
            menu.add(nav("History", () -> new MyDonationsFrame(true).setVisible(true)));
        }
        menu.add(nav("Notifications", () -> new NotificationsFrame().setVisible(true)));
        menu.add(nav("Profile", () -> new ProfileFrame().setVisible(true)));
        menu.add(nav("Change Password", () -> new ChangePasswordFrame(false).setVisible(true)));
        menu.add(nav("Help", () -> new HelpFrame().setVisible(true)));
        menu.add(nav("Logout", this::logout));
        add(menu, BorderLayout.SOUTH);
        notifications.addActionListener(event -> {
            Access.requireUser();
            new NotificationsFrame().setVisible(true);
        });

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

    /** Loads only the shared food listing or this user's own account totals. */
    private void loadSummary() {
        Access.requireUser();
        String sql;
        if (Session.hasUserType("NGO")) {
            sql = "SELECT "
                    + "(SELECT COALESCE(SUM(quantity),0) FROM food "
                    + "WHERE type='HUMAN' AND status='AVAILABLE'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='PENDING'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='COMPLETED'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='REJECTED')";
        } else {
            sql = "SELECT COALESCE(SUM(quantity),0),"
                    + "COALESCE(SUM(CASE WHEN status='AVAILABLE' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='REQUESTED' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='COMPLETED' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='DISCARDED' THEN quantity ELSE 0 END),0) "
                    + "FROM food WHERE donor_id=?";
        }
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (Session.hasUserType("NGO")) {
                for (int i = 1; i <= 3; i++) {
                    statement.setInt(i, Session.userId());
                }
            } else {
                statement.setInt(1, Session.userId());
            }
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    for (int i = 0; i < values.length; i++) {
                        double value = result.getDouble(i + 1);
                        values[i].setText(i == 0 || !Session.hasUserType("NGO")
                                ? String.format("%.2f", value) : Integer.toString((int) value));
                    }
                }
            }
            notifications.setText("\uD83D\uDD14  Notifications ("
                    + Notifications.unreadCount() + ")");
        } catch (Exception ex) {
            System.err.println("EcoBite user dashboard load failed: " + ex.getMessage());
            values[0].setText("Unavailable");
        }
    }

    /** Adds one themed statistic card. */
    private void addCard(JPanel cards, String title, JLabel value) {
        JPanel card = new GradientPanel(new BorderLayout(0, 8),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(18, 8, 18, 8));
        JLabel heading = new JLabel(title, SwingConstants.CENTER);
        heading.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(heading);
        value.setFont(new Font("SansSerif", Font.BOLD, 22));
        value.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(value);
        card.add(heading, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        cards.add(card);
    }

    /** Creates a menu button that checks the user role again when clicked. */
    private JButton nav(String title, Runnable action) {
        RoundedButton button = new RoundedButton(title);
        button.addActionListener(event -> {
            Access.requireUser();
            action.run();
        });
        return button;
    }

    /** Updates the dashboard clock once each second. */
    private void updateClock() {
        clock.setText(LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy  HH:mm:ss")));
    }

    /** Confirms logout and returns to the last selected login tab. */
    private void logout() {
        Access.requireUser();
        int answer = JOptionPane.showConfirmDialog(this, "Are you sure you want to log out?",
                "Confirm Logout", JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            ActivityLog.record("LOGOUT", "Signed out.");
        } catch (Exception ex) {
            System.err.println("EcoBite logout log failed: " + ex.getMessage());
        }
        refreshTimer.stop();
        clockTimer.stop();
        idleLogout.stop();
        Session.clear();
        Session.closeOpenFrames();
        new LoginFrame().setVisible(true);
    }
}
