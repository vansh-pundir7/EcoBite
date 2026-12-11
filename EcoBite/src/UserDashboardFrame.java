import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Shows the signed-in NGO or donor their own dashboard and shared food listings. */
public class UserDashboardFrame extends JFrame {
    private final JLabel[] values;
    private final JLabel clock = new JLabel();
    private final RoundedButton notifications =
            new RoundedButton("\uD83D\uDD14  Notifications (0)");
    private final JLabel marketplaceCounts = new JLabel("Offers: 0 | Actions: 0 | Unread: 0");
    private final AvailableFoodPanel availableFood;
    private final Timer refreshTimer;
    private final Timer clockTimer;
    private final IdleLogoutManager idleLogout;
    private int previousUnreadCount = -1;

    /** Creates the private dashboard for the signed-in user. */
    public UserDashboardFrame() {
        Access.requireUser();
        LegacyUiStyle.prepare();
        availableFood = new AvailableFoodPanel();
        boolean ngo = Session.hasUserType("NGO");
        setSize(980, 760);
        setMinimumSize(new Dimension(820, 500));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(LegacyUiStyle.createHeader(ngo ? "NGO Dashboard" : "Donor Dashboard",
                Session.fullName()),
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
                : new String[]{"My donations KG", "Available", "Requested", "Completed",
                        "Discarded", "Earnings INR"};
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
        JPanel summary = new JPanel(new BorderLayout());
        summary.setOpaque(false);
        summary.add(LegacyUiStyle.createIntro(
                ngo ? "Food for your community" : "Your food donations",
                ngo ? "Browse human and animal listings; requests are for human food."
                        : "Donate human or animal food and track your own listings."),
                BorderLayout.NORTH);
        summary.add(cards, BorderLayout.CENTER);
        content.add(summary, BorderLayout.NORTH);
        content.add(availableFood, BorderLayout.CENTER);
        JPanel page = new JPanel(new BorderLayout());
        page.add(LegacyUiStyle.fadeIn(content), BorderLayout.CENTER);

        JPanel menu = new JPanel(new FlowLayout(FlowLayout.CENTER, 9, 8));
        menu.setOpaque(false);
        menu.setBorder(BorderFactory.createEmptyBorder(4, 20, 14, 20));
        if (ngo) {
            menu.add(nav("Available Food", () -> new NgoAvailableFoodFrame().setVisible(true)));
            menu.add(nav("My Requests", () -> new NgoRequestsFrame().setVisible(true)));
            menu.add(nav("History", () -> new NgoHistoryFrame().setVisible(true)));
            menu.add(marketplaceCard(true));
        } else {
            menu.add(nav("Add Food", () -> new AddFoodFrame().setVisible(true)));
            menu.add(nav("My Donations", () -> new MyDonationsFrame(false).setVisible(true)));
            menu.add(nav("History", () -> new MyDonationsFrame(true).setVisible(true)));
            menu.add(marketplaceCard(false));
        }
        menu.add(nav("Profile", () -> new ProfileFrame().setVisible(true)));
        menu.add(nav("Change Password", () -> new ChangePasswordFrame(false).setVisible(true)));
        menu.add(nav("Help", () -> new HelpFrame().setVisible(true)));
        menu.add(nav("Logout", this::logout));
        page.add(menu, BorderLayout.SOUTH);
        add(LegacyUiStyle.scrollablePage(page), BorderLayout.CENTER);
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
                availableFood.stop();
            }
        });
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads only the shared food listing or this user's own account totals. */
    private void loadSummary() {
        if (!Session.hasRole("USER")) {
            refreshTimer.stop();
            clockTimer.stop();
            idleLogout.stop();
            availableFood.stop();
            return;
        }
        Access.requireUser();
        String sql;
        if (Session.hasUserType("NGO")) {
            sql = "SELECT "
                    + "(SELECT COALESCE(SUM(f.quantity-COALESCE((SELECT SUM(d.quantity) "
                    + "FROM marketplace_deals d WHERE d.food_id=f.id AND d.status IN "
                    + "('WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING')),0)),0) "
                    + "FROM food f WHERE f.type='HUMAN' AND f.status='AVAILABLE'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='PENDING'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='COMPLETED'),"
                    + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='REJECTED')";
        } else {
            sql = "SELECT COALESCE(SUM(quantity),0),"
                    + "COALESCE(SUM(CASE WHEN status='AVAILABLE' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='REQUESTED' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='COMPLETED' THEN quantity ELSE 0 END),0),"
                    + "COALESCE(SUM(CASE WHEN status='DISCARDED' THEN quantity ELSE 0 END),0) "
                    + ", (SELECT COALESCE(SUM(ROUND(quantity*price_per_kg"
                    + "*(1-admin_commission_percent/100),2)),0) FROM marketplace_deals "
                    + "WHERE donor_id=? AND status='PAID') FROM food WHERE donor_id=?";
        }
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (Session.hasUserType("NGO")) {
                for (int i = 1; i <= 3; i++) {
                    statement.setInt(i, Session.userId());
                }
            } else {
                statement.setInt(1, Session.userId());
                statement.setInt(2, Session.userId());
            }
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    for (int i = 0; i < values.length; i++) {
                        double value = result.getDouble(i + 1);
                        if (!Session.hasUserType("NGO") && i == values.length - 1) {
                            values[i].setText(MarketplaceService.money(
                                    java.math.BigDecimal.valueOf(value)));
                        } else {
                            values[i].setText(i == 0 || !Session.hasUserType("NGO")
                                    ? String.format("%.2f", value) : Integer.toString((int) value));
                        }
                    }
                }
            }
            notifications.setText("\uD83D\uDD14  Notifications ("
                    + Notifications.unreadCount() + ")");
        } catch (Exception ex) {
            System.err.println("EcoBite user dashboard load failed: " + ex.getMessage());
            values[0].setText("Unavailable");
        }
        loadMarketplaceCounts();
    }

    /** Builds a role-owned marketplace shortcut with live offer and unread counts. */
    private JPanel marketplaceCard(boolean ngo) {
        JPanel card = new GradientPanel(new BorderLayout(0, 3),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(5, 9, 5, 9));
        RoundedButton open = new RoundedButton(ngo ? "Marketplace" : "Marketplace & Sales");
        marketplaceCounts.setFont(new Font("SansSerif", Font.PLAIN, 11));
        marketplaceCounts.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(marketplaceCounts);
        card.add(open, BorderLayout.CENTER);
        card.add(marketplaceCounts, BorderLayout.SOUTH);
        Runnable openMarketplace = () -> {
            Access.requireUser();
            if (ngo) {
                new NgoMarketplaceFrame().setVisible(true);
            } else {
                new DonorMarketplaceFrame().setVisible(true);
            }
        };
        open.addActionListener(event -> openMarketplace.run());
        marketplaceCounts.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        marketplaceCounts.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                openMarketplace.run();
            }
        });
        return card;
    }

    /** Refreshes the signed-in user's waiting, next-action, and unread counts. */
    private void loadMarketplaceCounts() {
        Access.requireUser();
        try {
            MarketplaceService.ActionCounts counts = MarketplaceService.actionCounts();
            if (previousUnreadCount >= 0 && counts.unreadNotifications() > previousUnreadCount) {
                Toast.show(this, "New notification");
            }
            previousUnreadCount = counts.unreadNotifications();
            marketplaceCounts.setText("Offers: " + counts.waitingOffers()
                    + (Session.hasUserType("NGO") ? " | Checkout: " : " | Payment: ")
                    + counts.nextActions()
                    + " | Unread: " + counts.unreadNotifications());
        } catch (Exception ex) {
            System.err.println("EcoBite marketplace counters load failed: " + ex.getMessage());
            marketplaceCounts.setText("Marketplace counts unavailable");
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
