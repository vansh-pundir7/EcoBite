import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows the NGO's food and request activity. */
public class NgoDashboardFrame extends JFrame {
    private final JLabel clock = new JLabel();
    private final JLabel available = new JLabel("0 KG");
    private final JLabel pending = new JLabel("0");
    private final JLabel completed = new JLabel("0");
    private final JLabel rejected = new JLabel("0");
    private final JLabel recent = new JLabel("No recent updates.");
    private final JButton bell = new RoundedButton("NOTIFICATIONS");
    private final JLabel marketplaceCounts = new JLabel("Offers: 0 | Checkout: 0 | Unread: 0");
    private final AvailableFoodPanel availableFood;
    private final Timer refreshTimer;
    private final Timer clockTimer;
    private final IdleLogoutManager idleLogout;
    private int previousUnreadCount = -1;

    /** Creates the home screen for NGO users. */
    public NgoDashboardFrame() {
        Access.requireNgo();
        LegacyUiStyle.prepare();
        availableFood = new AvailableFoodPanel();
        setSize(980, 760);
        setMinimumSize(new Dimension(820, 500));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("NGO Dashboard", Session.fullName()), BorderLayout.NORTH);
        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(BorderFactory.createEmptyBorder(12, 22, 8, 22));
        top.add(LegacyUiStyle.createIntro("Welcome, " + Session.fullName(),
                "Browse human and animal listings; requests are for human food."),
                BorderLayout.WEST);
        clock.setForeground(LegacyUiStyle.GREEN_LIGHT);
        top.add(clock, BorderLayout.EAST);
        JPanel content = new JPanel(new BorderLayout(0, 15));
        content.setOpaque(false);
        JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
        cards.setOpaque(false);
        addCard(cards, "Available food", available);
        addCard(cards, "My pending", pending);
        addCard(cards, "My completed", completed);
        addCard(cards, "My rejected", rejected);
        JPanel summary = new JPanel(new BorderLayout(0, 12));
        summary.setOpaque(false);
        summary.add(top, BorderLayout.NORTH);
        summary.add(cards, BorderLayout.CENTER);
        JPanel recentPanel = new GradientPanel(new BorderLayout(),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        recentPanel.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JLabel recentTitle = new JLabel("Recent updates");
        recentTitle.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(recentTitle);
        recent.setForeground(LegacyUiStyle.TEXT);
        LegacyUiStyle.preserveLabelStyle(recent);
        recentPanel.add(recentTitle, BorderLayout.NORTH);
        recentPanel.add(recent, BorderLayout.CENTER);
        summary.add(recentPanel, BorderLayout.SOUTH);
        content.add(summary, BorderLayout.NORTH);
        content.add(availableFood, BorderLayout.CENTER);
        JPanel page = new JPanel(new BorderLayout());
        page.add(LegacyUiStyle.fadeIn(content), BorderLayout.CENTER);

        JPanel menu = new JPanel(new GridLayout(3, 3, 8, 8));
        menu.setBorder(BorderFactory.createEmptyBorder(12, 18, 18, 18));
        menu.add(nav("BROWSE & REQUEST HUMAN FOOD",
                () -> new NgoAvailableFoodFrame().setVisible(true)));
        menu.add(nav("MY REQUESTS", () -> new NgoRequestsFrame().setVisible(true)));
        menu.add(nav("MY HISTORY", () -> new NgoHistoryFrame().setVisible(true)));
        menu.add(marketplaceCard());
        menu.add(bell);
        menu.add(nav("PROFILE", () -> new ProfileFrame().setVisible(true)));
        menu.add(nav("CHANGE PASSWORD", () -> new ChangePasswordFrame(false).setVisible(true)));
        menu.add(nav("HELP / ABOUT", () -> new HelpFrame().setVisible(true)));
        menu.add(nav("LOG OUT", this::logout));
        page.add(menu, BorderLayout.SOUTH);
        add(LegacyUiStyle.scrollablePage(page), BorderLayout.CENTER);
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
                availableFood.stop();
            }
        });
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads the dashboard totals for the signed-in NGO only. */
    private void loadSummary() {
        if (!Session.hasUserType("NGO")) {
            refreshTimer.stop();
            clockTimer.stop();
            idleLogout.stop();
            availableFood.stop();
            return;
        }
        Access.requireNgo();
        String sql = "SELECT "
                + "(SELECT COALESCE(SUM(f.quantity-COALESCE((SELECT SUM(d.quantity) "
                + "FROM marketplace_deals d WHERE d.food_id=f.id AND d.status IN "
                + "('WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING')),0)),0) "
                + "FROM food f WHERE f.type IN ('HUMAN','ANIMAL') AND f.status='AVAILABLE'),"
                + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='PENDING'),"
                + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='COMPLETED'),"
                + "(SELECT COUNT(*) FROM requests WHERE user_id=? AND status='REJECTED')";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 3; i++) {
                statement.setInt(i, Session.userId());
            }
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    available.setText(String.format("%.2f KG", result.getDouble(1)));
                    pending.setText(Integer.toString(result.getInt(2)));
                    completed.setText(Integer.toString(result.getInt(3)));
                    rejected.setText(Integer.toString(result.getInt(4)));
                }
            }
            bell.setText("NOTIFICATIONS (" + Notifications.unreadCount() + ")");
            loadRecent();
        } catch (Exception ex) {
            System.err.println("EcoBite NGO dashboard load failed: " + ex.getMessage());
            available.setText("Unavailable");
        }
        loadMarketplaceCounts();
    }

    /** Builds the NGO marketplace shortcut with live offer and unread counts. */
    private JPanel marketplaceCard() {
        JPanel card = new GradientPanel(new BorderLayout(0, 3),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(5, 9, 5, 9));
        RoundedButton open = new RoundedButton("MARKETPLACE");
        marketplaceCounts.setFont(new Font("SansSerif", Font.PLAIN, 11));
        marketplaceCounts.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(marketplaceCounts);
        card.add(open, BorderLayout.CENTER);
        card.add(marketplaceCounts, BorderLayout.SOUTH);
        Runnable openMarketplace = () -> {
            Access.requireNgo();
            new NgoMarketplaceFrame().setVisible(true);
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

    /** Refreshes the NGO's waiting offers, checkout, and unread counts. */
    private void loadMarketplaceCounts() {
        Access.requireNgo();
        try {
            MarketplaceService.ActionCounts counts = MarketplaceService.actionCounts();
            if (previousUnreadCount >= 0 && counts.unreadNotifications() > previousUnreadCount) {
                Toast.show(this, "New notification");
            }
            previousUnreadCount = counts.unreadNotifications();
            marketplaceCounts.setText("Offers: " + counts.waitingOffers()
                    + " | Checkout: " + counts.nextActions()
                    + " | Unread: " + counts.unreadNotifications());
        } catch (Exception ex) {
            System.err.println("EcoBite NGO marketplace counters failed: " + ex.getMessage());
            marketplaceCounts.setText("Marketplace counts unavailable");
        }
    }

    /** Shows the latest request changes for this NGO. */
    private void loadRecent() {
            Access.requireNgo();
            String sql = "SELECT f.food_name, r.status, r.created_at FROM requests r "
                    + "JOIN food f ON f.id=r.food_id WHERE r.user_id=? "
                    + "ORDER BY r.created_at DESC LIMIT 3";
            StringBuilder text = new StringBuilder("<html>");
            try (Connection connection = DB.get();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, Session.userId());
                try (ResultSet result = statement.executeQuery()) {
                    boolean found = false;
                    while (result.next()) {
                        if (found) {
                            text.append("<br>");
                        }
                        text.append(escape(result.getString(1))).append(" — ")
                                .append(escape(result.getString(2))).append(" (")
                                .append(result.getTimestamp(3)).append(")");
                        found = true;
                    }
                    recent.setText(found ? text.append("</html>").toString() : "No recent updates.");
                }
            } catch (Exception ex) {
                System.err.println("EcoBite NGO recent updates failed: " + ex.getMessage());
                recent.setText("Recent updates are unavailable.");
            }
    }

    /** Escapes user text before showing it in an HTML label. */
    private String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /** Updates the dashboard clock once each second. */
    private void updateClock() {
        clock.setText(java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy  HH:mm:ss")));
    }

    /** Adds one themed statistic card. */
    private void addCard(JPanel cards, String title, JLabel value) {
        JPanel card = new GradientPanel(new BorderLayout(0, 8),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(16, 10, 16, 10));
        JLabel heading = new JLabel(title, SwingConstants.CENTER);
        heading.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(heading);
        value.setHorizontalAlignment(SwingConstants.CENTER);
        value.setFont(new Font("SansSerif", Font.BOLD, 22));
        value.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(value);
        card.add(heading, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        cards.add(card);
    }

    /** Creates one dashboard navigation button. */
    private JButton nav(String text, Runnable action) {
        JButton button = new RoundedButton(text);
        button.addActionListener(event -> {
            Access.requireNgo();
            action.run();
        });
        return button;
    }

    /** Logs out the NGO user and returns to sign in. */
    private void logout() {
        Access.requireNgo();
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
