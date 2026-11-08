import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.DecimalFormat;

/** Shows EcoBite totals, animated category charts, and navigation tiles. */
public class DashboardFrame extends JFrame {

    private final AnimatedCounter[] values = new AnimatedCounter[5];
    private final ExpiringBadge expiringLabel = new ExpiringBadge();
    private final FoodBarChart chart = new FoodBarChart();
    private final MarketplaceEarningsChart marketplaceEarningsChart =
            new MarketplaceEarningsChart();
    private final JLabel[] marketplaceMetrics = {
            new JLabel(), new JLabel(), new JLabel(),
            new JLabel(), new JLabel(), new JLabel(),
            new JLabel(), new JLabel(), new JLabel()
    };
    private final JLabel marketplaceEarningsStatus = new JLabel("Demo payments");
    private final JLabel topDonors = new JLabel("Top donors: Loading...");
    private final JLabel topNgos = new JLabel("Top NGOs by spend: Loading...");
    private final Timer pulseTimer;
    private final Timer clockTimer;
    private final IdleLogoutManager idleLogout;
    private final JLabel clock = new JLabel();
    private int pulse;

    /** Creates the dashboard for the signed-in user. */
    public DashboardFrame(String username) {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setSize(1000, 760);
        setMinimumSize(new Dimension(850, 500));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(LegacyUiStyle.createHeader("Dashboard", username), BorderLayout.NORTH);
        JPanel clockRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 22, 6));
        clockRow.setOpaque(false);
        clock.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(clock);
        clockRow.add(clock);
        header.add(clockRow, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 15));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(15, 24, 8, 24));
        JPanel upper = new JPanel(new BorderLayout(0, 9));
        upper.setOpaque(false);
        upper.add(LegacyUiStyle.createIntro("Food rescue at a glance",
                "Manage donations and help food reach the right place."), BorderLayout.NORTH);
        JPanel cards = new JPanel(new GridLayout(1, 5, 10, 0));
        cards.setOpaque(false);
        String[] labels = {"Total KG", "Human KG", "Animal KG", "Pending", "Completed"};
        Color[] accents = {LegacyUiStyle.GREEN_LIGHT, LegacyUiStyle.BLUE, LegacyUiStyle.ORANGE,
                LegacyUiStyle.PURPLE, LegacyUiStyle.TEAL};
        for (int i = 0; i < labels.length; i++) {
            cards.add(createStatCard(labels[i], accents[i], i));
        }
        upper.add(cards, BorderLayout.CENTER);
        content.add(upper, BorderLayout.NORTH);

        JPanel chartArea = new GradientPanel(new BorderLayout(0, 8),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        chartArea.putClientProperty("ecobite.custom", Boolean.TRUE);
        chartArea.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel chartTitle = new JLabel("Rescue overview");
        chartTitle.setFont(LegacyUiStyle.BODY_BOLD);
        chartTitle.setForeground(LegacyUiStyle.TEXT);
        LegacyUiStyle.preserveLabelStyle(chartTitle);
        titleRow.add(chartTitle, BorderLayout.WEST);
        titleRow.add(expiringLabel, BorderLayout.EAST);
        chartArea.add(titleRow, BorderLayout.NORTH);
        chartArea.add(chart, BorderLayout.CENTER);
        content.add(chartArea, BorderLayout.CENTER);
        content.add(marketplaceEarningsCard(), BorderLayout.SOUTH);
        JPanel page = new JPanel(new BorderLayout());
        page.add(LegacyUiStyle.fadeIn(content), BorderLayout.CENTER);

        JPanel menu = new JPanel(new GridLayout(4, 3, 12, 10));
        menu.setOpaque(false);
        menu.setBorder(BorderFactory.createEmptyBorder(6, 24, 18, 24));
        RoundedButton addButton = navButton("ADD FOOD", "＋", LegacyUiStyle.GREEN_LIGHT, "primary");
        RoundedButton listButton = navButton("AVAILABLE FOOD", "▤", LegacyUiStyle.BLUE, null);
        RoundedButton animalButton = navButton("ANIMAL FOOD", "♡", LegacyUiStyle.ORANGE, null);
        RoundedButton requestsButton = navButton("REQUESTS", "↗", LegacyUiStyle.PURPLE, null);
        RoundedButton historyButton = navButton("HISTORY", "◷", LegacyUiStyle.TEAL, null);
        RoundedButton usersButton = navButton("MANAGE USERS", "♙", LegacyUiStyle.BLUE, null);
        RoundedButton reportsButton = navButton("REPORTS", "▥", LegacyUiStyle.PURPLE, null);
        RoundedButton activityButton = navButton("ACTIVITY LOG", "≡", LegacyUiStyle.ORANGE, null);
        RoundedButton marketplaceButton = navButton(
                "MARKETPLACE", "₹", LegacyUiStyle.GREEN_LIGHT, null);
        RoundedButton logoutButton = navButton("LOG OUT", "⇥", LegacyUiStyle.DANGER, "danger");
        for (JButton button : new JButton[]{addButton, listButton, animalButton,
                requestsButton, historyButton, usersButton, reportsButton, activityButton,
                marketplaceButton, logoutButton}) {
            menu.add(button);
        }
        page.add(menu, BorderLayout.SOUTH);
        add(LegacyUiStyle.scrollablePage(page), BorderLayout.CENTER);
        addButton.addActionListener(event -> {
            Access.requireAdmin();
            new AddFoodFrame().setVisible(true);
        });
        listButton.addActionListener(event -> {
            Access.requireAdmin();
            new FoodListFrame().setVisible(true);
        });
        animalButton.addActionListener(event -> {
            Access.requireAdmin();
            new AnimalFoodFrame().setVisible(true);
        });
        requestsButton.addActionListener(event -> {
            Access.requireAdmin();
            new RequestsFrame().setVisible(true);
        });
        historyButton.addActionListener(event -> {
            Access.requireAdmin();
            new HistoryFrame().setVisible(true);
        });
        usersButton.addActionListener(event -> {
            Access.requireAdmin();
            new UserManagementFrame().setVisible(true);
        });
        reportsButton.addActionListener(event -> {
            Access.requireAdmin();
            new ReportsFrame().setVisible(true);
        });
        activityButton.addActionListener(event -> {
            Access.requireAdmin();
            new ActivityLogFrame().setVisible(true);
        });
        marketplaceButton.addActionListener(event -> {
            Access.requireAdmin();
            new AdminMarketplaceFrame().setVisible(true);
        });
        logoutButton.addActionListener(event -> logout());

        pulseTimer = new Timer(45, event -> {
            pulse = (pulse + 1) % 120;
            expiringLabel.setPulse(pulse);
        });
        pulseTimer.start();
        clockTimer = new Timer(1000, event -> updateClock());
        clockTimer.start();
        idleLogout = new IdleLogoutManager(this);
        loadCounts();
        updateClock();
        addWindowFocusListener(new WindowAdapter() {
            /** Refreshes the numbers after returning from a child window. */
            @Override
            public void windowGainedFocus(WindowEvent event) {
                loadCounts();
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                pulseTimer.stop();
                clockTimer.stop();
                chart.stopAnimation();
                idleLogout.stop();
            }
        });
        LegacyUiStyle.styleFrame(this);
    }

    private RoundedButton navButton(String title, String symbol, Color color, String variant) {
        RoundedButton button = new RoundedButton(title);
        button.setIcon(new TileIcon(symbol, color));
        button.setVerticalTextPosition(SwingConstants.BOTTOM);
        button.setHorizontalTextPosition(SwingConstants.CENTER);
        button.setIconTextGap(5);
        button.setPreferredSize(new Dimension(150, 68));
        if (variant != null) {
            LegacyUiStyle.setButtonStyle(button, variant);
        } else {
            button.setForeground(LegacyUiStyle.TEXT);
        }

        return button;
    }

    /** Updates the administrator dashboard clock once each second. */
    private void updateClock() {
        clock.setText(java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy  HH:mm:ss")));
    }

    /** Builds one gradient dashboard card with an animated number and icon. */
    private JPanel createStatCard(String label, Color accent, int index) {
        HoverCard card = new HoverCard(accent);
        card.setBorder(BorderFactory.createEmptyBorder(8, 24, 8, 8));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel caption = new JLabel(label);
        caption.setFont(new Font("SansSerif", Font.BOLD, 12));
        caption.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(caption);
        top.add(caption, BorderLayout.WEST);
        top.add(new DashboardIcon(index, accent), BorderLayout.EAST);
        values[index] = new AnimatedCounter(accent);
        card.add(top, BorderLayout.NORTH);
        card.add(values[index], BorderLayout.CENTER);
        card.installHoverEvents();
        return card;
    }

    /** Loads current totals and updates the dashboard animations. */
    private void loadCounts() {
        Access.requireAdmin();
        try (Connection connection = DB.get()) {
            double[] stats = queryStats(connection);
            for (int i = 0; i < values.length; i++) {
                values[i].setValue(i < 3 ? stats[i] : (int) stats[i]);
            }
            expiringLabel.setCount((int) stats[5]);
            chart.setValues(stats[1], stats[2]);
        } catch (Exception ex) {
            System.err.println("EcoBite dashboard load failed: " + ex.getMessage());
            expiringLabel.setText("Dashboard data unavailable; check MySQL.");
            expiringLabel.setCount(0);
        }
        loadMarketplaceEarnings();
    }

    private JPanel marketplaceEarningsCard() {
        JPanel card = new GradientPanel(new BorderLayout(0, 10),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE, 18);
        card.putClientProperty("ecobite.card", Boolean.TRUE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LegacyUiStyle.BORDER),
                BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        JPanel heading = new JPanel(new BorderLayout(8, 0));
        heading.setOpaque(false);
        JLabel title = new JLabel("Marketplace Earnings");
        title.setFont(LegacyUiStyle.BODY_BOLD);
        title.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(title);
        marketplaceEarningsStatus.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(marketplaceEarningsStatus);
        heading.add(title, BorderLayout.WEST);
        heading.add(marketplaceEarningsStatus, BorderLayout.CENTER);
        RoundedButton open = navButton("OPEN EARNINGS REPORT", "₹",
                LegacyUiStyle.GREEN_LIGHT, "primary");
        open.addActionListener(event -> {
            Access.requireAdmin();
            new AdminMarketplaceFrame().setVisible(true);
        });
        heading.add(open, BorderLayout.EAST);

        JPanel metrics = new JPanel(new GridLayout(3, 3, 8, 6));
        metrics.setOpaque(false);
        for (JLabel metric : marketplaceMetrics) {
            metric.setForeground(LegacyUiStyle.TEXT);
            LegacyUiStyle.preserveLabelStyle(metric);
            metrics.add(metric);
        }
        marketplaceEarningsChart.setPreferredSize(new Dimension(850, 200));
        JPanel chartPanel = new JPanel(new BorderLayout());
        chartPanel.setOpaque(false);
        chartPanel.add(marketplaceEarningsChart, BorderLayout.CENTER);
        JPanel parties = new JPanel(new GridLayout(2, 1, 0, 3));
        parties.setOpaque(false);
        topDonors.setForeground(LegacyUiStyle.MUTED);
        topNgos.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(topDonors);
        LegacyUiStyle.preserveLabelStyle(topNgos);
        parties.add(topDonors);
        parties.add(topNgos);

        card.add(heading, BorderLayout.NORTH);
        card.add(metrics, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        bottom.add(chartPanel, BorderLayout.CENTER);
        bottom.add(parties, BorderLayout.SOUTH);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private void loadMarketplaceEarnings() {
        Access.requireAdmin();
        try {
            ReportService.MarketplaceSnapshot report =
                    ReportService.marketplaceEarnings(null, null);
            marketplaceMetrics[0].setText("Commission earned: "
                    + MarketplaceService.money(report.commission()));
            marketplaceMetrics[1].setText("Earned today: "
                    + MarketplaceService.money(report.earnedToday()));
            marketplaceMetrics[2].setText("Earned this month: "
                    + MarketplaceService.money(report.earnedThisMonth()));
            marketplaceMetrics[3].setText("Pending commission: "
                    + MarketplaceService.money(report.pendingCommission()));
            marketplaceMetrics[4].setText("Gross sales: "
                    + MarketplaceService.money(report.gross()));
            marketplaceMetrics[5].setText("Paid deals: " + report.paidDeals());
            marketplaceMetrics[6].setText("Average commission rate: "
                    + report.averageCommissionRate().toPlainString() + "%");
            marketplaceMetrics[7].setText("Current commission rate: "
                    + report.currentCommissionRate().toPlainString() + "%");
            marketplaceMetrics[8].setText("Donor proceeds: "
                    + MarketplaceService.money(report.donorProceeds()));
            marketplaceEarningsChart.setDays(report.last30Days());
            topDonors.setText(topPartyText("Top donors", report.topDonors()));
            topNgos.setText(topPartyText("Top NGOs by spend", report.topNgos()));
            marketplaceEarningsStatus.setText("Demo payments | Reconciliation "
                    + (report.unbalancedDeals() == 0
                    && report.reconciliationDifference().signum() == 0 ? "balanced" : "mismatch"));
            marketplaceEarningsStatus.setForeground(report.unbalancedDeals() == 0
                    && report.reconciliationDifference().signum() == 0
                    ? LegacyUiStyle.GREEN_LIGHT : LegacyUiStyle.DANGER);
        } catch (Exception ex) {
            System.err.println("EcoBite marketplace earnings card failed: " + ex.getMessage());
            marketplaceEarningsStatus.setText("Demo payments unavailable; open the report to retry.");
            marketplaceEarningsStatus.setForeground(LegacyUiStyle.DANGER);
        }
    }

    private static String topPartyText(String title, java.util.List<ReportService.PartyTotal> rows) {
        if (rows.isEmpty()) {
            return title + ": none";
        }
        return title + ": " + rows.stream().map(row -> row.name() + " ("
                + MarketplaceService.money(row.amount()) + ")")
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /** Reads dashboard totals and the near-expiry count in one query. */
    static double[] queryStats(Connection connection) throws SQLException {
        String active = "status IN ('AVAILABLE','REQUESTED','ANIMAL_REVIEW')";
        String sql = "SELECT "
                + "COALESCE(SUM(CASE WHEN " + active + " THEN quantity ELSE 0 END),0),"
                + "COALESCE(SUM(CASE WHEN " + active + " AND type='HUMAN' THEN quantity ELSE 0 END),0),"
                + "COALESCE(SUM(CASE WHEN " + active + " AND type='ANIMAL' THEN quantity ELSE 0 END),0),"
                + "(SELECT COUNT(*) FROM requests WHERE status='PENDING'),"
                + "(SELECT COUNT(*) FROM food WHERE status='COMPLETED'),"
                + "(SELECT COUNT(*) FROM food WHERE type='HUMAN' AND status='AVAILABLE' "
                + "AND expiry_time >= NOW() AND expiry_time <= DATE_ADD(NOW(), INTERVAL 1 HOUR)) "
                + "FROM food";
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            if (result.next()) {
                return new double[]{result.getDouble(1), result.getDouble(2), result.getDouble(3),
                        result.getInt(4), result.getInt(5), result.getInt(6)};
            }
        }
        throw new SQLException("Dashboard totals query returned no row.");
    }

    /** Confirms logout before returning to the sign-in window. */
    private void logout() {
        Access.requireAdmin();
        int answer = JOptionPane.showConfirmDialog(this, "Are you sure you want to log out?",
                "Confirm Logout", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            try {
                ActivityLog.record("LOGOUT", "Signed out.");
            } catch (Exception ex) {
                System.err.println("EcoBite logout log failed: " + ex.getMessage());
            }
            pulseTimer.stop();
            clockTimer.stop();
            chart.stopAnimation();
            idleLogout.stop();
            Session.clear();
            Session.closeOpenFrames();
            new LoginFrame().setVisible(true);
        }
    }

    private static final class HoverCard extends GradientPanel {
        private final Color accent;
        private float lift;
        private float target;
        private final Timer animation;

        HoverCard(Color accent) {
            super(new BorderLayout(0, 5), LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE, 18);
            this.accent = accent;
            putClientProperty("ecobite.card", Boolean.TRUE);
            putClientProperty("ecobite.custom", Boolean.TRUE);
            animation = new Timer(16, null);
            animation.addActionListener(event -> {
                lift += (target - lift) * 0.3f;
                if (Math.abs(target - lift) < 0.4f) {
                    lift = target;
                    animation.stop();
                }
                repaint();
            });
            addHierarchyListener(event -> {
                if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.DISPLAYABILITY_CHANGED) != 0
                        && !isDisplayable()) {
                    animation.stop();
                }
            });
        }

        void installHoverEvents() {
            addHoverListener(this);
            for (Component child : getComponents()) {
                addHoverRecursively(child);
            }
        }

        private void addHoverRecursively(Component component) {
            addHoverListener(component);
            if (component instanceof Container container) {
                for (Component child : container.getComponents()) {
                    addHoverRecursively(child);
                }
            }
        }

        private void addHoverListener(Component component) {
            component.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseEntered(java.awt.event.MouseEvent event) {
                    target = 5;
                    animation.start();
                }

                @Override
                public void mouseExited(java.awt.event.MouseEvent event) {
                    Point point = SwingUtilities.convertPoint(component, event.getPoint(), HoverCard.this);
                    if (!HoverCard.this.contains(point)) {
                        target = 0;
                        animation.start();
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int y = Math.round(lift);
            g.setColor(new Color(0, 0, 0, 42));
            g.fillRoundRect(2, 4, getWidth() - 4, getHeight() - 5, 18, 18);
            g.setPaint(new GradientPaint(0, y, LegacyUiStyle.SURFACE_RAISED,
                    getWidth(), getHeight(), LegacyUiStyle.SURFACE));
            g.fillRoundRect(1, y, getWidth() - 3, getHeight() - y - 2, 18, 18);
            g.setColor(accent);
            g.fillRoundRect(12, y + 8, 4, getHeight() - y - 16, 4, 4);
            g.dispose();
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.translate(0, -Math.round(lift));
            super.paintChildren(g);
            g.dispose();
        }
    }

    private static final class ExpiringBadge extends JLabel {
        private int count;

        ExpiringBadge() {
            super("Expiring within 1 hour: 0");
            setFont(LegacyUiStyle.BODY_BOLD);
            setForeground(LegacyUiStyle.GREEN_LIGHT);
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            LegacyUiStyle.preserveLabelStyle(this);
        }

        void setCount(int count) {
            this.count = count;
            setText("Expiring within 1 hour: " + count);
            repaint();
        }

        void setPulse(int phase) {
            if (count > 0) {
                float strength = (float) (0.5 + 0.5 * Math.sin(phase * Math.PI / 60));
                setForeground(new Color(255, 190 + Math.round(35 * strength),
                        125 + Math.round(25 * strength)));
            } else {
                setForeground(LegacyUiStyle.GREEN_LIGHT);
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(count > 0 ? new Color(105, 61, 25) : new Color(31, 70, 52));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class TileIcon implements Icon {
        private final String symbol;
        private final Color color;

        TileIcon(String symbol, Color color) {
            this.symbol = symbol;
            this.color = color;
        }

        @Override
        public int getIconWidth() {
            return 25;
        }

        @Override
        public int getIconHeight() {
            return 25;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            g.setFont(new Font("SansSerif", Font.BOLD, 21));
            g.drawString(symbol, x + 2, y + 21);
            g.dispose();
        }
    }

    private static final class DashboardIcon extends JComponent {
        private final int kind;
        private final Color color;

        DashboardIcon(int kind, Color color) {
            this.kind = kind;
            this.color = color;
            setPreferredSize(new Dimension(25, 25));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case 0 -> {
                    g.drawOval(4, 4, 17, 17);
                    g.drawLine(12, 8, 12, 14);
                    g.drawLine(12, 14, 17, 17);
                }
                case 1 -> {
                    g.drawOval(8, 3, 9, 9);
                    g.drawArc(4, 12, 17, 12, 0, 180);
                }
                case 2 -> {
                    g.drawOval(7, 7, 11, 12);
                    g.drawLine(7, 10, 4, 4);
                    g.drawLine(18, 10, 21, 4);
                    g.drawArc(5, 14, 15, 9, 180, 180);
                }
                case 3 -> {
                    g.drawOval(3, 3, 19, 19);
                    g.drawLine(12, 7, 12, 13);
                    g.drawLine(12, 13, 17, 13);
                }
                default -> {
                    g.drawRoundRect(3, 4, 19, 17, 5, 5);
                    g.drawLine(7, 12, 10, 15);
                    g.drawLine(10, 15, 18, 9);
                }
            }
            g.dispose();
        }
    }

    /** Draws animated category bars and a human-versus-animal donut chart. */
    private static final class FoodBarChart extends JPanel {
        private double shownHuman;
        private double shownAnimal;
        private double targetHuman;
        private double targetAnimal;
        private final Timer animation;
        private final DecimalFormat format = new DecimalFormat("#,##0.##");

        FoodBarChart() {
            setOpaque(false);
            setPreferredSize(new Dimension(400, 190));
            animation = new Timer(16, null);
            animation.addActionListener(event -> {
                shownHuman += (targetHuman - shownHuman) * 0.12;
                shownAnimal += (targetAnimal - shownAnimal) * 0.12;
                if (Math.abs(targetHuman - shownHuman) < 0.05
                        && Math.abs(targetAnimal - shownAnimal) < 0.05) {
                    shownHuman = targetHuman;
                    shownAnimal = targetAnimal;
                    animation.stop();
                }
                repaint(0, 0, getWidth(), getHeight());
            });
        }

        void setValues(double human, double animal) {
            targetHuman = human;
            targetAnimal = animal;
            animation.restart();
        }

        void stopAnimation() {
            animation.stop();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int labelWidth = 100;
            int donutWidth = Math.min(185, Math.max(170, getWidth() / 4));
            int width = Math.max(50, getWidth() - labelWidth - donutWidth - 80);
            int top = Math.max(20, getHeight() / 2 - 42);
            double max = Math.max(1, Math.max(shownHuman, shownAnimal));
            drawBar(g, "Human KG", shownHuman, max, top, width, labelWidth, LegacyUiStyle.BLUE);
            drawBar(g, "Animal KG", shownAnimal, max, top + 65, width, labelWidth,
                    LegacyUiStyle.ORANGE);
            paintDonut(g, getWidth() - donutWidth + 4, Math.max(3, (getHeight() - 120) / 2), 120);
            g.dispose();
        }

        private void drawBar(Graphics2D g, String label, double amount, double max,
                             int y, int width, int labelWidth, Color color) {
            g.setFont(LegacyUiStyle.BODY_BOLD);
            g.setColor(LegacyUiStyle.TEXT);
            g.drawString(label, 8, y + 23);
            g.setColor(LegacyUiStyle.BACKGROUND);
            g.fillRoundRect(labelWidth, y, width, 34, 14, 14);
            int barWidth = amount <= 0 ? 0 : Math.max(7, (int) (width * amount / max));
            g.setPaint(new GradientPaint(labelWidth, y, color.brighter(), labelWidth + width, y + 34, color));
            g.fillRoundRect(labelWidth, y, barWidth, 34, 14, 14);
            g.setColor(LegacyUiStyle.TEXT);
            g.setFont(LegacyUiStyle.BODY);
            g.drawString(format.format(amount), labelWidth + width + 8, y + 22);
        }

        private void paintDonut(Graphics2D g, int x, int y, int size) {
            double total = shownHuman + shownAnimal;
            int humanAngle = total == 0 ? 180 : (int) Math.round(360 * shownHuman / total);
            g.setColor(LegacyUiStyle.BACKGROUND);
            g.fillArc(x, y, size, size, 90, 360);
            g.setColor(LegacyUiStyle.BLUE);
            g.fillArc(x, y, size, size, 90, -humanAngle);
            g.setColor(LegacyUiStyle.ORANGE);
            g.fillArc(x, y, size, size, 90 - humanAngle, -(360 - humanAngle));
            g.setColor(LegacyUiStyle.SURFACE);
            int hole = size / 2;
            g.fillOval(x + (size - hole) / 2, y + (size - hole) / 2, hole, hole);
            g.setFont(new Font("SansSerif", Font.BOLD, 10));
            g.setColor(LegacyUiStyle.TEXT);
            g.drawString("HUMAN", x + size + 8, y + 47);
            g.setColor(LegacyUiStyle.ORANGE.brighter());
            g.drawString("ANIMAL", x + size + 8, y + 68);
        }
    }
}
