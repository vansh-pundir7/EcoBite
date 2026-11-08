import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Lets an NGO browse listings, bargain, check out, and review its purchases. */
public class NgoMarketplaceFrame extends JFrame {
    private static final String ROLE = "NGO";
    private final DefaultTableModel listingModel = MarketplaceUi.model(
            "ID", "Food", "Type", "Available KG", "Price/KG", "Donor", "Expires");
    private final DefaultTableModel bargainModel = dealModel();
    private final DefaultTableModel checkoutModel = dealModel();
    private final DefaultTableModel purchaseModel = dealModel();
    private final JTable listings = MarketplaceUi.table(listingModel, 55, 190, 85, 110, 105, 150, 145);
    private final JTable bargains = MarketplaceUi.table(bargainModel, 55, 170, 80, 90, 100, 145, 130);
    private final JTable checkout = MarketplaceUi.table(checkoutModel, 55, 170, 80, 90, 100, 145, 130);
    private final JTable purchases = MarketplaceUi.table(purchaseModel, 55, 170, 80, 90, 100, 145, 130);
    private final TableRowSorter<DefaultTableModel> listingSorter = new TableRowSorter<>(listingModel);
    private final JTextField search = new JTextField(14);
    private final JComboBox<String> typeFilter = new JComboBox<>(
            new String[]{"ALL", "HUMAN", "ANIMAL"});
    private final JLabel notice = new JLabel("Demo marketplace only - no real payments are processed.");
    private List<MarketplaceService.Listing> available = List.of();
    private List<MarketplaceService.Deal> deals = List.of();

    /** Creates the NGO-only marketplace and its four role-owned tabs. */
    public NgoMarketplaceFrame() {
        Access.requireNgo();
        LegacyUiStyle.prepare();
        setTitle("EcoBite - NGO Marketplace");
        setSize(1100, 700);
        setMinimumSize(new Dimension(820, 540));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("NGO Marketplace", Session.fullName()), BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Browse Listings", browseTab());
        tabs.addTab("My Bargains", bargainTab());
        tabs.addTab("Checkout", checkoutTab());
        tabs.addTab("My Purchases", purchasesTab());
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.setBorder(BorderFactory.createEmptyBorder(10, 14, 8, 14));
        center.add(tabs, BorderLayout.CENTER);
        notice.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(notice);
        center.add(notice, BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);
        MarketplaceUi.run(this, ROLE, this::refresh);
        LegacyUiStyle.styleFrame(this);
    }

    /** Builds the listing browser with type, text, and sortable-column filters. */
    private JPanel browseTab() {
        listings.setRowSorter(listingSorter);
        listings.getColumnModel().getColumn(6).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focused, row, column);
                setText(MarketplaceUi.expiry((java.sql.Timestamp) value));
                return this;
            }
        });
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        filters.add(new JLabel("Type"));
        filters.add(typeFilter);
        filters.add(new JLabel("Search"));
        filters.add(search);
        filters.add(new JLabel("Sort by clicking Price/KG or Expires."));
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(filters, BorderLayout.NORTH);
        panel.add(MarketplaceUi.tablePanel(listings, "No donor listings match this filter."),
                BorderLayout.CENTER);
        JButton makeOffer = MarketplaceUi.button("MAKE OFFER", "primary");
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(makeOffer, refreshButton), BorderLayout.SOUTH);
        makeOffer.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::makeOffer));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        typeFilter.addActionListener(event -> filterListings());
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                Access.requireNgo();
                filterListings();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                Access.requireNgo();
                filterListings();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                Access.requireNgo();
                filterListings();
            }
        });
        return panel;
    }

    /** Builds the NGO's offer and conversation controls. */
    private JPanel bargainTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(bargains, "No bargains yet."), BorderLayout.CENTER);
        JButton accept = MarketplaceUi.button("ACCEPT COUNTER", "primary");
        JButton counter = MarketplaceUi.button("COUNTER", null);
        JButton reject = MarketplaceUi.button("REJECT", "danger");
        JButton cancel = MarketplaceUi.button("CANCEL DEAL", "danger");
        JButton thread = MarketplaceUi.button("MESSAGE THREAD", null);
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(accept, counter, reject, cancel, thread, refreshButton),
                BorderLayout.SOUTH);
        accept.addActionListener(event -> MarketplaceUi.run(this, ROLE, () -> respond("ACCEPT")));
        counter.addActionListener(event -> MarketplaceUi.run(this, ROLE, () -> respond("COUNTER")));
        reject.addActionListener(event -> MarketplaceUi.run(this, ROLE, () -> respond("REJECT")));
        cancel.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> cancel(bargains)));
        thread.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showThread));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Builds the checkout actions for mutually accepted bargains. */
    private JPanel checkoutTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(checkout, "No accepted bargains are ready for checkout."),
                BorderLayout.CENTER);
        JButton online = MarketplaceUi.button("PAY NOW - DEMO", "primary");
        JButton offline = MarketplaceUi.button("PAY OFFLINE", null);
        JButton cancel = MarketplaceUi.button("CANCEL DEAL", "danger");
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(online, offline, cancel, refreshButton),
                BorderLayout.SOUTH);
        online.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> pay("DEMO_ONLINE")));
        offline.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> pay("OFFLINE")));
        cancel.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> cancel(checkout)));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Builds purchase receipts and a CSV export for this NGO only. */
    private JPanel purchasesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(purchases, "No completed purchases yet."),
                BorderLayout.CENTER);
        JButton receipt = MarketplaceUi.button("VIEW RECEIPT", null);
        JButton export = MarketplaceUi.button("EXPORT PURCHASES CSV", "primary");
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(receipt, export, refreshButton), BorderLayout.SOUTH);
        receipt.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showReceipt));
        export.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::exportPurchases));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Starts a bargain for the selected listing. */
    private void makeOffer() throws Exception {
        Access.requireNgo();
        int id = selectedId(listings);
        MarketplaceService.Listing listing = available.stream()
                .filter(item -> item.id() == id).findFirst().orElseThrow();
        JTextField quantity = new JTextField(listing.quantity().toPlainString(), 12);
        JTextField price = new JTextField(listing.pricePerKg().signum() == 0
                ? "10.00" : listing.pricePerKg().toPlainString(), 12);
        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.add(new JLabel("Food"));
        fields.add(new JLabel(listing.name()));
        fields.add(new JLabel("Quantity (KG)"));
        fields.add(quantity);
        fields.add(new JLabel("Offer per KG (Rs.)"));
        fields.add(price);
        if (JOptionPane.showConfirmDialog(this, fields, "Make Offer",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            MarketplaceService.startOffer(id, quantity.getText(), price.getText());
            refresh();
        }
    }

    /** Accepts, counters, or rejects the selected incoming counteroffer. */
    private void respond(String action) throws Exception {
        Access.requireNgo();
        MarketplaceService.Deal deal = selectedDeal(bargains);
        if ("COUNTER".equals(action)) {
            String value = JOptionPane.showInputDialog(this, "Counteroffer per KG (Rs.):",
                    deal.pricePerKg().toPlainString());
            if (value == null) {
                return;
            }
            MarketplaceService.respond(deal.id(), action, value);
        } else {
            MarketplaceService.respond(deal.id(), action, "");
        }
        refresh();
    }

    /** Cancels an NGO-owned offer or accepted bargain with a logged reason. */
    private void cancel(JTable source) throws Exception {
        Access.requireNgo();
        MarketplaceService.Deal deal = selectedDeal(source);
        if (JOptionPane.showConfirmDialog(this, "Cancel this bargain?",
                "Cancel Bargain", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        String reason = JOptionPane.showInputDialog(this,
                "Reason for cancelling this bargain:", "Cancel Bargain",
                JOptionPane.PLAIN_MESSAGE);
        if (reason == null) {
            return;
        }
        if ("WAITING_DONOR".equals(deal.status()) || "WAITING_NGO".equals(deal.status())) {
            MarketplaceService.cancelOffer(deal.id(), reason);
        } else {
            MarketplaceService.cancelDeal(deal.id(), reason);
        }
        refresh();
    }

    /** Pays the selected accepted bargain using the chosen demo method. */
    private void pay(String method) throws Exception {
        Access.requireNgo();
        MarketplaceService.Deal deal = selectedDeal(checkout);
        String label = "DEMO_ONLINE".equals(method) ? "simulated demo payment" : "offline payment";
        if (JOptionPane.showConfirmDialog(this, "Record " + label + " for "
                        + MarketplaceService.money(deal.total()) + "? No real money moves.",
                "Demo Checkout", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            MarketplaceService.checkout(deal.id(), method);
            refresh();
        }
    }

    /** Shows a text conversation for the selected NGO bargain. */
    private void showThread() throws Exception {
        Access.requireNgo();
        MarketplaceUi.showThread(this, ROLE, selectedDeal(bargains).id());
    }

    /** Displays a plain-text receipt for a selected purchase. */
    private void showReceipt() throws Exception {
        Access.requireNgo();
        MarketplaceService.Deal deal = selectedDeal(purchases);
        JTextArea receipt = new JTextArea(MarketplaceUi.receipt(deal), 16, 52);
        receipt.setEditable(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(receipt),
                "Demo Purchase Receipt", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Exports this NGO's paid bargains to CSV. */
    private void exportPurchases() throws Exception {
        Access.requireNgo();
        List<String[]> rows = new ArrayList<>();
        for (MarketplaceService.Deal deal : deals) {
            if ("PAID".equals(deal.status())) {
                rows.add(dealCsv(deal));
            }
        }
        MarketplaceUi.exportCsv(this, "NGO Purchases", dealHeaders(), rows);
    }

    /** Reloads the NGO's listings and own bargain records. */
    private void refresh() throws Exception {
        Access.requireNgo();
        available = MarketplaceService.availableListings();
        deals = MarketplaceService.myDeals();
        listingModel.setRowCount(0);
        for (MarketplaceService.Listing listing : available) {
            listingModel.addRow(new Object[]{listing.id(), listing.name(), listing.type(),
                    listing.quantity(), listing.pricePerKg(), listing.donorName(),
                    listing.expiry()});
        }
        fillDeals(bargainModel, deal -> !"PAID".equals(deal.status()));
        fillDeals(checkoutModel, deal -> "ACCEPTED".equals(deal.status()));
        fillDeals(purchaseModel, deal -> "PAID".equals(deal.status()));
        filterListings();
    }

    /** Applies type and search filters without another database query. */
    private void filterListings() {
        Access.requireNgo();
        String type = (String) typeFilter.getSelectedItem();
        String query = search.getText().trim();
        List<RowFilter<Object, Object>> filters = new ArrayList<>();
        if (type != null && !"ALL".equals(type)) {
            filters.add(RowFilter.regexFilter("^" + type + "$", 2));
        }
        if (!query.isEmpty()) {
            filters.add(RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(query), 1, 5));
        }
        listingSorter.setRowFilter(filters.isEmpty() ? null : RowFilter.andFilter(filters));
    }

    /** Replaces a bargain table with the selected subset of the NGO's own deals. */
    private void fillDeals(DefaultTableModel model, java.util.function.Predicate<MarketplaceService.Deal> filter) {
        model.setRowCount(0);
        for (MarketplaceService.Deal deal : deals) {
            if (filter.test(deal)) {
                model.addRow(dealRow(deal));
            }
        }
    }

    /** Finds the deal selected in one of the role's tables. */
    private MarketplaceService.Deal selectedDeal(JTable table) {
        int id = selectedId(table);
        return deals.stream().filter(deal -> deal.id() == id).findFirst().orElseThrow();
    }

    /** Requires and returns the selected row's deal id. */
    private static int selectedId(JTable table) {
        if (table.getSelectedRow() < 0) {
            throw new IllegalArgumentException("Select a bargain or listing first.");
        }
        return ((Number) table.getValueAt(table.getSelectedRow(), 0)).intValue();
    }

    /** Creates one compact deal table row. */
    private static Object[] dealRow(MarketplaceService.Deal deal) {
        return new Object[]{deal.id(), deal.foodName(), deal.quantity(),
                deal.pricePerKg(), deal.total(), deal.donorName(), deal.status()};
    }

    /** Returns the columns included in marketplace CSV exports. */
    private static String[] dealHeaders() {
        return new String[]{"Deal ID", "Food", "NGO", "Donor", "Quantity KG",
                "Price per KG", "Gross total", "Commission percent", "Commission", "Donor proceeds",
                "Status", "Payment method"};
    }

    /** Converts one deal to an export row. */
    private static String[] dealCsv(MarketplaceService.Deal deal) {
        return new String[]{Integer.toString(deal.id()), deal.foodName(), deal.ngoName(),
                deal.donorName(), deal.quantity().toPlainString(), deal.pricePerKg().toPlainString(),
                deal.total().toPlainString(), deal.commissionPercent().toPlainString(),
                deal.adminEarnings().toPlainString(), deal.donorEarnings().toPlainString(),
                deal.status(), deal.paymentMethod() == null ? "" : deal.paymentMethod()};
    }

    /** Creates an empty deal model with the shared table headings. */
    private static DefaultTableModel dealModel() {
        return MarketplaceUi.model("ID", "Food", "KG", "Price/KG", "Total", "Donor", "Status");
    }
}
