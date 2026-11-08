import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Lets admins monitor deals, review demo earnings, and manage commission settings. */
public class AdminMarketplaceFrame extends JFrame {
    private static final String ROLE = "ADMIN";
    private static final String[] HEADERS = {"Deal ID", "Food", "NGO", "Donor", "KG",
            "Price/KG", "Gross total", "Commission %", "Commission", "Donor proceeds",
            "Status", "Payment", "Created", "Paid date"};
    private static final String[] EARNINGS_HEADERS = {"Deal ID", "Food", "NGO", "Donor",
            "KG", "Price/KG", "Total", "Commission %", "Commission amount", "Status",
            "Paid date"};
    private final JTextField margin = new JTextField(8);
    private final JLabel preview = new JLabel(" ");
    private final JLabel grossTotal = new JLabel("Rs. 0.00");
    private final JLabel commissionTotal = new JLabel("Rs. 0.00");
    private final JLabel earnedToday = new JLabel("Rs. 0.00");
    private final JLabel earnedThisMonth = new JLabel("Rs. 0.00");
    private final JLabel pendingCommission = new JLabel("Rs. 0.00");
    private final JLabel donorProceeds = new JLabel("Rs. 0.00");
    private final JLabel paidDeals = new JLabel("0");
    private final JLabel averageRate = new JLabel("0.00%");
    private final JLabel currentRate = new JLabel("0%");
    private final JLabel earningsCurrentRate = new JLabel("0%");
    private final JLabel reconciliation = new JLabel("Demo payments | No paid records in this range.");
    private final DefaultTableModel ledgerModel = MarketplaceUi.model(HEADERS);
    private final JTable ledger = MarketplaceUi.table(ledgerModel,
            70, 155, 140, 140, 70, 95, 105, 95, 105, 115, 115, 100, 145, 145);
    private final DefaultTableModel earningsLedgerModel = MarketplaceUi.model(EARNINGS_HEADERS);
    private final JTable earningsLedger = MarketplaceUi.table(earningsLedgerModel,
            70, 155, 140, 140, 70, 95, 105, 95, 115, 115, 145);
    private final DefaultTableModel monitorModel = MarketplaceUi.model(
            "ID", "Food", "NGO", "Donor", "KG", "Price/KG", "Total", "Status", "Created");
    private final JTable monitor = MarketplaceUi.table(
            monitorModel, 60, 170, 140, 140, 70, 95, 105, 125, 145);
    private final TableRowSorter<DefaultTableModel> ledgerSorter =
            new TableRowSorter<>(ledgerModel);
    private final JComboBox<String> status = new JComboBox<>(new String[]{
            "ALL", "WAITING_DONOR", "WAITING_NGO", "ACCEPTED", "PAYMENT_PENDING",
            "PAID", "REJECTED", "CANCELLED", "EXPIRED"});
    private final JTextField from = new JTextField(10);
    private final JTextField to = new JTextField(10);
    private final JTextField people = new JTextField(12);
    private final JTextField earningsFrom = new JTextField(10);
    private final JTextField earningsTo = new JTextField(10);
    private final DefaultTableModel ngoEarningsModel =
            MarketplaceUi.model("NGO", "Paid gross", "Paid deals");
    private final DefaultTableModel donorEarningsModel =
            MarketplaceUi.model("Donor", "Donor proceeds", "Paid deals");
    private final JTable ngoEarnings = MarketplaceUi.table(ngoEarningsModel, 210, 135, 95);
    private final JTable donorEarnings =
            MarketplaceUi.table(donorEarningsModel, 210, 135, 95);
    private final MarketplaceEarningsChart earningsChart = new MarketplaceEarningsChart();
    private LocalDate fromDate;
    private LocalDate toDate;
    private LocalDate earningsFromDate;
    private LocalDate earningsToDate;
    private ReportService.MarketplaceSnapshot earningsReport;

    /** Creates the admin-only earnings, commission, ledger, and deal-monitor tabs. */
    public AdminMarketplaceFrame() {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setTitle("EcoBite - Admin Marketplace");
        setSize(1250, 760);
        setMinimumSize(new Dimension(900, 600));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Admin Marketplace - Demo Payments"),
                BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Earnings", earningsTab());
        tabs.addTab("Commission", commissionTab());
        tabs.addTab("Deals Ledger", ledgerTab());
        tabs.addTab("Deal Monitor", monitorTab());
        add(tabs, BorderLayout.CENTER);
        margin.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                updatePreview();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                updatePreview();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                updatePreview();
            }
        });
        MarketplaceUi.run(this, ROLE, this::refresh);
        LegacyUiStyle.styleFrame(this);
    }

    /** Builds the date-filtered earnings summary, chart, rankings, and reconciliation. */
    private JPanel earningsTab() {
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 5));
        filters.add(new JLabel("Paid from yyyy-MM-dd"));
        filters.add(earningsFrom);
        filters.add(new JLabel("Through"));
        filters.add(earningsTo);
        JButton apply = MarketplaceUi.button("APPLY", "primary");
        JButton export = MarketplaceUi.button("EXPORT EARNINGS CSV", null);
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        filters.add(apply);
        filters.add(export);
        filters.add(refreshButton);

        JPanel cards = new JPanel(new GridLayout(0, 3, 12, 12));
        cards.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        cards.add(summaryCard("Commission earned (PAID)", commissionTotal));
        cards.add(summaryCard("Earned today", earnedToday));
        cards.add(summaryCard("Earned this month", earnedThisMonth));
        cards.add(summaryCard("Pending commission", pendingCommission));
        cards.add(summaryCard("Gross sales", grossTotal));
        cards.add(summaryCard("Paid deals", paidDeals));
        cards.add(summaryCard("Average commission rate", averageRate));
        cards.add(summaryCard("Current commission rate", earningsCurrentRate));
        cards.add(summaryCard("Donor proceeds", donorProceeds));

        JPanel chartSection = new JPanel(new BorderLayout(0, 6));
        chartSection.setBorder(BorderFactory.createEmptyBorder(0, 24, 10, 24));
        chartSection.add(new JLabel("30-day admin earnings"), BorderLayout.NORTH);
        JScrollPane chartScroll = new JScrollPane(earningsChart,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        chartScroll.setBorder(BorderFactory.createLineBorder(LegacyUiStyle.BORDER));
        chartSection.add(chartScroll, BorderLayout.CENTER);

        JPanel parties = new JPanel(new GridLayout(1, 2, 12, 0));
        parties.setBorder(BorderFactory.createEmptyBorder(0, 24, 12, 24));
        parties.add(partyPanel("Top NGOs by spend", ngoEarnings,
                "No paid NGO activity in this range."));
        parties.add(partyPanel("Top donors by earnings", donorEarnings,
                "No donor proceeds in this range."));

        JPanel reconciliationPanel = new JPanel(new BorderLayout());
        reconciliationPanel.setBorder(BorderFactory.createEmptyBorder(8, 24, 20, 24));
        reconciliationPanel.add(reconciliation, BorderLayout.CENTER);

        JPanel details = new JPanel(new BorderLayout(0, 6));
        details.setBorder(BorderFactory.createEmptyBorder(0, 24, 20, 24));
        details.add(new JLabel("Marketplace deals | Demo payments"), BorderLayout.NORTH);
        earningsLedger.setPreferredScrollableViewportSize(new Dimension(950, 230));
        details.add(MarketplaceUi.tablePanel(earningsLedger,
                "No marketplace deals match this date range."), BorderLayout.CENTER);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.add(cards);
        content.add(chartSection);
        content.add(parties);
        content.add(reconciliationPanel);
        content.add(details);

        JPanel top = new JPanel(new BorderLayout());
        top.add(LegacyUiStyle.createIntro("Marketplace earnings",
                "Demo payments only. Date filters use the payment-recorded date for paid deals."),
                BorderLayout.NORTH);
        top.add(filters, BorderLayout.SOUTH);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(content), BorderLayout.CENTER);
        apply.addActionListener(event ->
                MarketplaceUi.run(this, ROLE, this::applyEarningsDates));
        export.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::exportEarnings));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    private JPanel partyPanel(String title, JTable table, String emptyMessage) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.add(new JLabel(title), BorderLayout.NORTH);
        panel.add(MarketplaceUi.tablePanel(table, emptyMessage), BorderLayout.CENTER);
        return panel;
    }

    /** Builds commission controls and a live example preview. */
    private JPanel commissionTab() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 8, 8, 8);
        c.anchor = GridBagConstraints.LINE_START;
        c.gridx = 0;
        c.gridy = 0;
        form.add(new JLabel("Commission percent (0-50)"), c);
        c.gridx = 1;
        form.add(margin, c);
        JButton save = MarketplaceUi.button("SAVE COMMISSION", "primary");
        c.gridx = 2;
        form.add(save, c);
        c.gridx = 0;
        c.gridy = 1;
        c.gridwidth = 3;
        form.add(new JLabel("Preview for a demo 10 KG deal at Rs. 40 per KG:"), c);
        c.gridy = 2;
        form.add(preview, c);
        c.gridy = 3;
        c.gridwidth = 1;
        c.gridx = 0;
        form.add(new JLabel("Current saved rate:"), c);
        c.gridx = 1;
        form.add(currentRate, c);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(form, BorderLayout.NORTH);
        JLabel note = new JLabel("Newly accepted bargains use the saved rate; existing bargains keep theirs.");
        note.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(note);
        panel.add(note, BorderLayout.CENTER);
        save.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::saveMargin));
        return panel;
    }

    /** Builds status, date, and party filters for the read-only deal ledger. */
    private JPanel ledgerTab() {
        ledger.setRowSorter(ledgerSorter);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 5));
        filters.add(new JLabel("Status"));
        filters.add(status);
        filters.add(new JLabel("From yyyy-MM-dd"));
        filters.add(from);
        filters.add(new JLabel("To yyyy-MM-dd"));
        filters.add(to);
        filters.add(new JLabel("NGO / donor"));
        filters.add(people);
        JButton apply = MarketplaceUi.button("APPLY", "primary");
        JButton export = MarketplaceUi.button("EXPORT CSV", null);
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        filters.add(apply);
        filters.add(export);
        filters.add(refreshButton);
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(filters, BorderLayout.NORTH);
        panel.add(MarketplaceUi.tablePanel(ledger, "No marketplace deals match these filters."),
                BorderLayout.CENTER);
        status.addActionListener(event -> applyTableFilter());
        people.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                Access.requireAdmin();
                applyTableFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                Access.requireAdmin();
                applyTableFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                Access.requireAdmin();
                applyTableFilter();
            }
        });
        apply.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::applyDates));
        export.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::exportLedger));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Builds the admin-only message monitor and forced-expiry action. */
    private JPanel monitorTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(monitor, "No marketplace deals to monitor."),
                BorderLayout.CENTER);
        JButton thread = MarketplaceUi.button("VIEW MESSAGE THREAD", null);
        JButton expire = MarketplaceUi.button("FORCE EXPIRE", "danger");
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(thread, expire, refreshButton), BorderLayout.SOUTH);
        thread.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showThread));
        expire.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::forceExpire));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Creates a colored earnings summary card. */
    private JPanel summaryCard(String title, JLabel value) {
        JPanel card = new GradientPanel(new BorderLayout(0, 6),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(16, 14, 16, 14));
        JLabel heading = new JLabel(title);
        heading.setForeground(LegacyUiStyle.MUTED);
        value.setFont(LegacyUiStyle.HEADING);
        value.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(heading);
        LegacyUiStyle.preserveLabelStyle(value);
        card.add(heading, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    /** Updates the sample commission split while the percentage is typed. */
    private void updatePreview() {
        Access.requireAdmin();
        try {
            BigDecimal rate = new BigDecimal(margin.getText().trim());
            if (rate.signum() < 0 || rate.compareTo(new BigDecimal("50")) > 0) {
                throw new NumberFormatException();
            }
            BigDecimal total = new BigDecimal("400.00");
            BigDecimal fee = total.multiply(rate).movePointLeft(2)
                    .setScale(2, java.math.RoundingMode.HALF_UP);
            preview.setText("Gross Rs. 400.00  |  Admin Rs. " + fee.toPlainString()
                    + "  |  Donor Rs. " + total.subtract(fee).toPlainString());
            preview.setForeground(LegacyUiStyle.GREEN_LIGHT);
        } catch (NumberFormatException ex) {
            preview.setText("Enter a commission from 0% to 50%.");
            preview.setForeground(LegacyUiStyle.DANGER);
        }
        LegacyUiStyle.preserveLabelStyle(preview);
    }

    /** Saves the commission and refreshes admin totals. */
    private void saveMargin() throws Exception {
        Access.requireAdmin();
        BigDecimal updated = MarketplaceService.updateAdminMargin(margin.getText());
        margin.setText(updated.toPlainString());
        refresh();
    }

    /** Validates and applies an optional date range to the deal ledger. */
    private void applyDates() {
        Access.requireAdmin();
        fromDate = parseDate(from.getText());
        toDate = parseDate(to.getText());
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("The start date must not be after the end date.");
        }
        applyTableFilter();
    }

    /** Validates and applies the earnings payment-date range. */
    private void applyEarningsDates() throws Exception {
        Access.requireAdmin();
        LocalDate start = parseDate(earningsFrom.getText());
        LocalDate end = parseDate(earningsTo.getText());
        if (start != null && end != null && start.isAfter(end)) {
            throw new IllegalArgumentException("The start date must not be after the end date.");
        }
        earningsFromDate = start;
        earningsToDate = end;
        refreshEarnings();
    }

    /** Parses a blank or strict yyyy-MM-dd date field. */
    private static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim(),
                    java.time.format.DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (java.time.format.DateTimeParseException ex) {
            throw new IllegalArgumentException("Enter dates in yyyy-MM-dd format.", ex);
        }
    }

    /** Filters visible ledger rows without fetching admin data again. */
    private void applyTableFilter() {
        Access.requireAdmin();
        List<RowFilter<Object, Object>> filters = new ArrayList<>();
        String selectedStatus = (String) status.getSelectedItem();
        if (selectedStatus != null && !"ALL".equals(selectedStatus)) {
            filters.add(RowFilter.regexFilter("^" + selectedStatus + "$", 10));
        }
        String party = people.getText().trim();
        if (!party.isEmpty()) {
            filters.add(RowFilter.regexFilter("(?i)"
                    + java.util.regex.Pattern.quote(party), 2, 3));
        }
        if (fromDate != null || toDate != null) {
            filters.add(new RowFilter<>() {
                @Override
                public boolean include(Entry<?, ?> entry) {
                    Object value = entry.getValue(12);
                    if (!(value instanceof java.sql.Timestamp timestamp)) {
                        return false;
                    }
                    LocalDate date = timestamp.toLocalDateTime().toLocalDate();
                    return (fromDate == null || !date.isBefore(fromDate))
                            && (toDate == null || !date.isAfter(toDate));
                }
            });
        }
        ledgerSorter.setRowFilter(filters.isEmpty() ? null : RowFilter.andFilter(filters));
    }

    /** Exports the currently visible ledger rows to an escaped CSV file. */
    private void exportLedger() throws Exception {
        Access.requireAdmin();
        List<String[]> rows = new ArrayList<>();
        for (int view = 0; view < ledger.getRowCount(); view++) {
            int row = ledger.convertRowIndexToModel(view);
            String[] values = new String[ledgerModel.getColumnCount()];
            for (int column = 0; column < values.length; column++) {
                values[column] = String.valueOf(ledgerModel.getValueAt(row, column));
            }
            rows.add(values);
        }
        MarketplaceUi.exportCsv(this, "Marketplace Deals Ledger", HEADERS, rows);
    }

    private void exportEarnings() throws Exception {
        Access.requireAdmin();
        if (earningsReport == null) {
            throw new IllegalStateException("Refresh the earnings report before exporting.");
        }
        List<String[]> rows = new ArrayList<>();
        for (MarketplaceService.Sale sale : earningsReport.deals()) {
            rows.add(earningsRow(sale));
        }
        MarketplaceUi.exportCsv(this, "Marketplace Earnings Report", EARNINGS_HEADERS, rows);
    }

    private static String[] earningsRow(MarketplaceService.Sale sale) {
        return new String[]{Integer.toString(sale.id()), sale.foodName(), sale.ngoName(),
                sale.donorName(), sale.quantity().toPlainString(),
                MarketplaceService.money(sale.pricePerKg()), MarketplaceService.money(sale.total()),
                sale.commissionPercent().toPlainString(),
                MarketplaceService.money(sale.adminEarnings()), sale.status(),
                sale.paidAt() == null ? "-" : sale.paidAt().toString()};
    }

    /** Opens the selected deal's conversation for monitoring. */
    private void showThread() throws Exception {
        Access.requireAdmin();
        int id = selectedId(monitor);
        MarketplaceUi.showThread(this, ROLE, id);
    }

    /** Expires a selected open deal after confirmation and a mandatory reason. */
    private void forceExpire() throws Exception {
        Access.requireAdmin();
        int id = selectedId(monitor);
        JTextArea reason = new JTextArea(4, 34);
        JPanel form = new JPanel(new BorderLayout(6, 6));
        form.add(new JLabel("Reason (required, up to 200 characters):"), BorderLayout.NORTH);
        form.add(new JScrollPane(reason), BorderLayout.CENTER);
        if (JOptionPane.showConfirmDialog(this, form, "Force Expire Deal",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION) {
            MarketplaceService.forceExpireDeal(id, reason.getText());
            refresh();
        }
    }

    /** Reloads admin-wide deal data and paid-commission totals. */
    private void refresh() throws Exception {
        Access.requireAdmin();
        List<MarketplaceService.Sale> deals = MarketplaceService.allDeals();
        ledgerModel.setRowCount(0);
        monitorModel.setRowCount(0);
        for (MarketplaceService.Sale deal : deals) {
            BigDecimal total = deal.total();
            BigDecimal commission = deal.adminEarnings();
            Object[] row = new Object[]{deal.id(), deal.foodName(), deal.ngoName(),
                    deal.donorName(), deal.quantity(), deal.pricePerKg(), total,
                    deal.commissionPercent(), commission, deal.donorEarnings(), deal.status(),
                    deal.paymentMethod() == null ? "-" : deal.paymentMethod(), deal.createdAt(),
                    deal.paidAt() == null ? "-" : deal.paidAt()};
            ledgerModel.addRow(row);
            monitorModel.addRow(new Object[]{deal.id(), deal.foodName(), deal.ngoName(),
                    deal.donorName(), deal.quantity(), deal.pricePerKg(), total,
                    deal.status(), deal.createdAt()});
        }
        BigDecimal rate = MarketplaceService.adminMargin();
        currentRate.setText(rate.toPlainString() + "%");
        margin.setText(rate.toPlainString());
        updatePreview();
        applyTableFilter();
        refreshEarnings();
    }

    private void refreshEarnings() throws Exception {
        Access.requireAdmin();
        earningsReport = ReportService.marketplaceEarnings(earningsFromDate, earningsToDate);
        grossTotal.setText(MarketplaceService.money(earningsReport.gross()));
        commissionTotal.setText(MarketplaceService.money(earningsReport.commission()));
        earnedToday.setText(MarketplaceService.money(earningsReport.earnedToday()));
        earnedThisMonth.setText(MarketplaceService.money(earningsReport.earnedThisMonth()));
        pendingCommission.setText(MarketplaceService.money(earningsReport.pendingCommission()));
        donorProceeds.setText(MarketplaceService.money(earningsReport.donorProceeds()));
        paidDeals.setText(Integer.toString(earningsReport.paidDeals()));
        averageRate.setText(earningsReport.averageCommissionRate().toPlainString() + "%");
        earningsCurrentRate.setText(earningsReport.currentCommissionRate().toPlainString() + "%");
        earningsChart.setDays(earningsReport.last30Days());
        earningsLedgerModel.setRowCount(0);
        for (MarketplaceService.Sale sale : earningsReport.deals()) {
            earningsLedgerModel.addRow(earningsRow(sale));
        }
        fillPartyTable(ngoEarningsModel, earningsReport.topNgos());
        fillPartyTable(donorEarningsModel, earningsReport.topDonors());
        boolean balanced = earningsReport.unbalancedDeals() == 0
                && earningsReport.reconciliationDifference().signum() == 0;
        reconciliation.setText("Demo payments | Reconciliation: "
                + (balanced ? "BALANCED" : "MISMATCH")
                + " | " + earningsReport.paidDeals() + " paid deals"
                + " | difference " + MarketplaceService.money(
                earningsReport.reconciliationDifference()));
        reconciliation.setForeground(balanced ? LegacyUiStyle.GREEN_LIGHT : LegacyUiStyle.DANGER);
        LegacyUiStyle.preserveLabelStyle(reconciliation);
    }

    private static void fillPartyTable(DefaultTableModel model,
                                      List<ReportService.PartyTotal> parties) {
        model.setRowCount(0);
        for (ReportService.PartyTotal party : parties) {
            model.addRow(new Object[]{party.name(), MarketplaceService.money(party.amount()),
                    party.paidDeals()});
        }
    }

    /** Requires a selected deal row and returns its id. */
    private static int selectedId(JTable table) {
        if (table.getSelectedRow() < 0) {
            throw new IllegalArgumentException("Select a deal first.");
        }
        return ((Number) table.getValueAt(table.getSelectedRow(), 0)).intValue();
    }
}
