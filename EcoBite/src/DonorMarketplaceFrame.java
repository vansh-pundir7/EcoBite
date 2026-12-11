import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Lets a donor manage listings, answer offers, confirm payment, and export proceeds. */
public class DonorMarketplaceFrame extends JFrame {
    private static final String ROLE = "DONOR";
    private final DefaultTableModel listingModel = MarketplaceUi.model(
            "ID", "Food", "Type", "KG", "Asking Price/KG", "Status", "Open deals", "Expires");
    private final DefaultTableModel offersModel = dealModel();
    private final DefaultTableModel paymentModel = dealModel();
    private final DefaultTableModel salesModel = dealModel();
    private final JTable listings = MarketplaceUi.table(
            listingModel, 55, 180, 85, 85, 105, 110, 100, 145);
    private final JTable offers = MarketplaceUi.table(
            offersModel, 55, 170, 70, 105, 105, 95, 145, 145);
    private final JTable payments = MarketplaceUi.table(
            paymentModel, 55, 170, 70, 105, 105, 95, 145, 145);
    private final JTable sales = MarketplaceUi.table(
            salesModel, 55, 170, 70, 105, 105, 95, 145, 145);
    private final JLabel proceeds = new JLabel("Rs. 0.00");
    private final JLabel saleCount = new JLabel("0");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JCheckBox showClosed = new JCheckBox("Show closed");
    private final JButton acceptOffer = MarketplaceUi.button("ACCEPT", "primary");
    private final JButton counterOffer = MarketplaceUi.button("COUNTER", null);
    private final JButton declineOffer = MarketplaceUi.button("DECLINE", "danger");
    private final JButton withdrawOffer = MarketplaceUi.button("WITHDRAW DEAL", "danger");
    private final JButton confirmPayment = MarketplaceUi.button("CONFIRM OFFLINE PAYMENT", "primary");
    private final JButton withdrawPayment = MarketplaceUi.button("WITHDRAW DEAL", "danger");
    private final JButton withdrawListing = MarketplaceUi.button("WITHDRAW LISTING", "danger");
    private List<MarketplaceService.DonorListing> myListings = List.of();
    private List<MarketplaceService.Deal> deals = List.of();

    /** Creates the donor-only marketplace and its four role-owned tabs. */
    public DonorMarketplaceFrame() {
        this(0, 0);
    }

    /** Opens the requested tab and selects the referenced deal when available. */
    public DonorMarketplaceFrame(int initialTab, int initialDealId) {
        Access.requireDonor();
        LegacyUiStyle.prepare();
        setTitle("EcoBite - Donor Marketplace");
        setSize(1100, 700);
        setMinimumSize(new Dimension(820, 540));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Donor Marketplace", Session.fullName()), BorderLayout.NORTH);
        tabs.addTab("My Listings", listingsTab());
        tabs.addTab("Incoming Offers", offersTab());
        tabs.addTab("Payments to Confirm", paymentsTab());
        tabs.addTab("Sales & Proceeds", salesTab());
        add(tabs, BorderLayout.CENTER);
        MarketplaceUi.run(this, ROLE, this::refresh);
        openDeal(initialTab, initialDealId);
        LegacyUiStyle.styleFrame(this);
    }

    /** Builds controls for this donor's food listings. */
    private JPanel listingsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(listings, "You have no marketplace listings."),
                BorderLayout.CENTER);
        JButton setPrice = MarketplaceUi.button("SET / CHANGE PRICE", "primary");
        JButton free = MarketplaceUi.button("SET FREE", null);
        JButton withdraw = withdrawListing;
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(setPrice, free, withdraw, refreshButton),
                BorderLayout.SOUTH);
        setPrice.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::changePrice));
        free.addActionListener(event -> MarketplaceUi.run(this, ROLE, () -> setPrice("0")));
        withdraw.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::withdraw));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        listings.getSelectionModel().addListSelectionListener(event -> updateListingActions());
        updateListingActions();
        return panel;
    }

    /** Builds incoming offer response and message-thread actions. */
    private JPanel offersTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(offers, "No incoming offers are waiting."),
                BorderLayout.CENTER);
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        top.add(showClosed);
        panel.add(top, BorderLayout.NORTH);
        JButton accept = acceptOffer;
        JButton counter = counterOffer;
        JButton decline = declineOffer;
        JButton withdraw = withdrawOffer;
        JButton thread = MarketplaceUi.button("MESSAGE THREAD", null);
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(
                accept, counter, decline, withdraw, thread, refreshButton),
                BorderLayout.SOUTH);
        accept.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> respond("ACCEPT")));
        counter.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> respond("COUNTER")));
        decline.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> respond("REJECT")));
        withdraw.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> withdrawDeal(offers)));
        thread.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showThread));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        showClosed.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refreshOffers));
        offers.getSelectionModel().addListSelectionListener(event -> updateOfferActions());
        updateOfferActions();
        return panel;
    }

    /** Builds the offline payment confirmation screen. */
    private JPanel paymentsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(MarketplaceUi.tablePanel(payments, "No offline payments need confirmation."),
                BorderLayout.CENTER);
        JButton confirm = confirmPayment;
        JButton withdraw = withdrawPayment;
        JButton thread = MarketplaceUi.button("MESSAGE THREAD", null);
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(confirm, withdraw, thread, refreshButton),
                BorderLayout.SOUTH);
        confirm.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::confirmPayment));
        withdraw.addActionListener(event -> MarketplaceUi.run(this, ROLE,
                () -> withdrawDeal(payments)));
        thread.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showPaymentThread));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        payments.getSelectionModel().addListSelectionListener(event -> updatePaymentActions());
        updatePaymentActions();
        return panel;
    }

    /** Builds paid-sales summaries, receipts, and a proceeds CSV export. */
    private JPanel salesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel summaries = new JPanel(new GridLayout(1, 2, 12, 0));
        summaries.add(summaryCard("Demo donor proceeds", proceeds));
        summaries.add(summaryCard("Paid sales", saleCount));
        panel.add(summaries, BorderLayout.NORTH);
        panel.add(MarketplaceUi.tablePanel(sales, "No paid marketplace sales yet."),
                BorderLayout.CENTER);
        JButton receipt = MarketplaceUi.button("VIEW RECEIPT", null);
        JButton export = MarketplaceUi.button("EXPORT PROCEEDS CSV", "primary");
        JButton refreshButton = MarketplaceUi.button("REFRESH", null);
        panel.add(MarketplaceUi.actionStrip(receipt, export, refreshButton), BorderLayout.SOUTH);
        receipt.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::showReceipt));
        export.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::exportProceeds));
        refreshButton.addActionListener(event -> MarketplaceUi.run(this, ROLE, this::refresh));
        return panel;
    }

    /** Creates a small summary card for donor sales. */
    private JPanel summaryCard(String title, JLabel value) {
        JPanel card = new GradientPanel(new BorderLayout(0, 6),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE);
        card.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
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

    /** Changes the selected listing's asking price after service validation. */
    private void changePrice() throws Exception {
        Access.requireDonor();
        MarketplaceService.DonorListing listing = selectedListing();
        String price = JOptionPane.showInputDialog(this, "Price per KG (Rs.; use 0 for free):",
                listing.pricePerKg().toPlainString());
        if (price != null) {
            setPrice(price);
        }
    }

    /** Sets the selected donor listing's price, including zero for free food. */
    private void setPrice(String price) throws Exception {
        Access.requireDonor();
        MarketplaceService.setListingPrice(selectedListing().id(), price);
        refresh();
    }

    /** Withdraws the selected listing after confirmation. */
    private void withdraw() throws Exception {
        Access.requireDonor();
        MarketplaceService.DonorListing listing = selectedListing();
        if (JOptionPane.showConfirmDialog(this, "Withdraw " + listing.name()
                        + " from the marketplace?",
                "Withdraw Listing", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            MarketplaceService.withdrawListing(listing.id());
            refresh();
        }
    }

    /** Accepts, counters, or declines the selected incoming NGO offer. */
    private void respond(String action) throws Exception {
        Access.requireDonor();
        MarketplaceService.Deal deal = selectedDeal(offers);
        if ("COUNTER".equals(action)) {
            String price = JOptionPane.showInputDialog(this, "Counteroffer per KG (Rs.):",
                    deal.pricePerKg().toPlainString());
            if (price == null) {
                return;
            }
            MarketplaceService.respond(deal.id(), action, price);
        } else {
            MarketplaceService.respond(deal.id(), action, "");
        }
        refresh();
    }

    /** Withdraws the selected unpaid bargain with a required thread reason. */
    private void withdrawDeal(JTable source) throws Exception {
        Access.requireDonor();
        MarketplaceService.Deal deal = selectedDeal(source);
        if (JOptionPane.showConfirmDialog(this, "Withdraw this unpaid bargain?",
                "Withdraw Bargain", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        String reason = JOptionPane.showInputDialog(this,
                "Reason for withdrawing this bargain:", "Withdraw Bargain",
                JOptionPane.PLAIN_MESSAGE);
        if (reason == null) {
            return;
        }
        MarketplaceService.withdrawDeal(deal.id(), reason);
        refresh();
    }

    /** Confirms offline payment for the selected bargain. */
    private void confirmPayment() throws Exception {
        Access.requireDonor();
        MarketplaceService.Deal deal = selectedDeal(payments);
        if (JOptionPane.showConfirmDialog(this,
                "Record the offline payment for " + MarketplaceService.money(deal.total())
                        + "? This is a demo record only.",
                "Confirm Demo Payment", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            MarketplaceService.confirmOfflinePayment(deal.id());
            refresh();
        }
    }

    /** Shows the incoming offer's message thread. */
    private void showThread() throws Exception {
        Access.requireDonor();
        MarketplaceUi.showThread(this, ROLE, selectedDeal(offers).id());
    }

    /** Shows the selected payment's message thread. */
    private void showPaymentThread() throws Exception {
        Access.requireDonor();
        MarketplaceUi.showThread(this, ROLE, selectedDeal(payments).id());
    }

    /** Displays a plain-text receipt for a selected donor sale. */
    private void showReceipt() throws Exception {
        Access.requireDonor();
        MarketplaceService.Deal deal = selectedDeal(sales);
        JTextArea receipt = new JTextArea(MarketplaceUi.receipt(deal), 16, 52);
        receipt.setEditable(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(receipt),
                "Demo Sales Receipt", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Exports this donor's paid sale proceeds to CSV. */
    private void exportProceeds() throws Exception {
        Access.requireDonor();
        List<String[]> rows = new ArrayList<>();
        for (MarketplaceService.Deal deal : deals) {
            if ("PAID".equals(deal.status())) {
                rows.add(dealCsv(deal));
            }
        }
        MarketplaceUi.exportCsv(this, "Donor Proceeds", dealHeaders(), rows);
    }

    /** Reloads the signed-in donor's listings and bargain data. */
    private void refresh() throws Exception {
        Access.requireDonor();
        myListings = MarketplaceService.donorListings();
        deals = MarketplaceService.myDeals();
        listingModel.setRowCount(0);
        for (MarketplaceService.DonorListing listing : myListings) {
            listingModel.addRow(new Object[]{listing.id(), listing.name(), listing.type(),
                    listing.quantity(), listing.pricePerKg(), listing.status(), listing.openDeals(),
                    MarketplaceUi.expiry(listing.expiry())});
        }
        refreshOffers();
        fillDeals(paymentModel, "PAYMENT_PENDING");
        fillDeals(salesModel, "PAID");
        List<MarketplaceService.Deal> paid = deals.stream()
                .filter(deal -> "PAID".equals(deal.status())).toList();
        proceeds.setText(MarketplaceService.money(MarketplaceService.totalDonorEarnings(paid)));
        saleCount.setText(Integer.toString(paid.size()));
        updatePaymentActions();
        updateListingActions();
    }

    private void refreshOffers() {
        fillDeals(offersModel, deal -> !"PAID".equals(deal.status())
                && !"PAYMENT_PENDING".equals(deal.status())
                && (showClosed.isSelected() || !isClosed(deal.status())));
        updateOfferActions();
    }

    /** Replaces a bargain table with this donor's rows matching a status. */
    private void fillDeals(DefaultTableModel model, String status) {
        model.setRowCount(0);
        for (MarketplaceService.Deal deal : deals) {
            if (status.equals(deal.status())) {
                model.addRow(dealRow(deal));
            }
        }
    }

    private void fillDeals(DefaultTableModel model,
                           java.util.function.Predicate<MarketplaceService.Deal> filter) {
        model.setRowCount(0);
        for (MarketplaceService.Deal deal : deals) {
            if (filter.test(deal)) {
                model.addRow(dealRow(deal));
            }
        }
    }

    private void updateOfferActions() {
        MarketplaceService.Deal deal = selectedDealOrNull(offers);
        String status = deal == null ? "" : deal.status();
        boolean donorTurn = "WAITING_DONOR".equals(status);
        acceptOffer.setEnabled(donorTurn);
        counterOffer.setEnabled(donorTurn);
        declineOffer.setEnabled(donorTurn);
        withdrawOffer.setEnabled(isActive(status));
    }

    private void updateListingActions() {
        if (listings.getSelectedRow() < 0) {
            withdrawListing.setEnabled(false);
            return;
        }
        int id = ((Number) listings.getValueAt(listings.getSelectedRow(), 0)).intValue();
        MarketplaceService.DonorListing listing = myListings.stream()
                .filter(item -> item.id() == id).findFirst().orElse(null);
        withdrawListing.setEnabled(listing != null && "AVAILABLE".equals(listing.status())
                && listing.openDeals() == 0);
    }

    private void updatePaymentActions() {
        MarketplaceService.Deal deal = selectedDealOrNull(payments);
        String status = deal == null ? "" : deal.status();
        confirmPayment.setEnabled("PAYMENT_PENDING".equals(status));
        withdrawPayment.setEnabled("PAYMENT_PENDING".equals(status));
    }

    private MarketplaceService.Deal selectedDealOrNull(JTable table) {
        if (table.getSelectedRow() < 0) {
            return null;
        }
        int id = ((Number) table.getValueAt(table.getSelectedRow(), 0)).intValue();
        return deals.stream().filter(deal -> deal.id() == id).findFirst().orElse(null);
    }

    private void openDeal(int tab, int dealId) {
        if (dealId <= 0) {
            return;
        }
        int selectedTab = Math.max(1, Math.min(tab, 3));
        tabs.setSelectedIndex(selectedTab);
        JTable table = selectedTab == 2 ? payments : selectedTab == 3 ? sales : offers;
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        if (selectDealRow(table, model, dealId)) {
            return;
        }
        showClosed.setSelected(true);
        refreshOffers();
        if (table == offers) {
            selectDealRow(table, model, dealId);
        }
    }

    private static boolean selectDealRow(JTable table, DefaultTableModel model, int dealId) {
        for (int row = 0; row < model.getRowCount(); row++) {
            if (((Number) model.getValueAt(row, 0)).intValue() == dealId) {
                table.setRowSelectionInterval(row, row);
                table.scrollRectToVisible(table.getCellRect(row, 0, true));
                return true;
            }
        }
        return false;
    }

    private static boolean isClosed(String status) {
        return "REJECTED".equals(status) || "CANCELLED".equals(status)
                || "EXPIRED".equals(status);
    }

    private static boolean isActive(String status) {
        return "WAITING_DONOR".equals(status) || "WAITING_NGO".equals(status)
                || "ACCEPTED".equals(status) || "PAYMENT_PENDING".equals(status);
    }

    /** Finds the selected listing and enforces row selection. */
    private MarketplaceService.DonorListing selectedListing() {
        int id = selectedId(listings);
        return myListings.stream().filter(listing -> listing.id() == id).findFirst().orElseThrow();
    }

    /** Finds the selected deal from the current donor's own bargains. */
    private MarketplaceService.Deal selectedDeal(JTable table) {
        int id = selectedId(table);
        return deals.stream().filter(deal -> deal.id() == id).findFirst().orElseThrow();
    }

    /** Requires a selected table row and returns its deal or listing id. */
    private static int selectedId(JTable table) {
        if (table.getSelectedRow() < 0) {
            throw new IllegalArgumentException("Select a listing or bargain first.");
        }
        return ((Number) table.getValueAt(table.getSelectedRow(), 0)).intValue();
    }

    /** Creates a compact row for a deal table. */
    private static Object[] dealRow(MarketplaceService.Deal deal) {
        return new Object[]{deal.id(), deal.foodName(), deal.quantity(), deal.askingPrice(),
                deal.pricePerKg(), deal.total(), deal.ngoName(),
                MarketplaceUi.statusText(deal.status(), ROLE)};
    }

    /** Returns the columns included in donor CSV exports. */
    private static String[] dealHeaders() {
        return new String[]{"Deal ID", "Food", "NGO", "Donor", "Quantity KG",
                "Price per KG", "Gross total", "Commission percent", "Commission",
                "Donor proceeds", "Status", "Payment method"};
    }

    /** Converts one bargain into a CSV row. */
    private static String[] dealCsv(MarketplaceService.Deal deal) {
        return new String[]{Integer.toString(deal.id()), deal.foodName(), deal.ngoName(),
                deal.donorName(), deal.quantity().toPlainString(), deal.pricePerKg().toPlainString(),
                deal.total().toPlainString(), deal.commissionPercent().toPlainString(),
                deal.adminEarnings().toPlainString(), deal.donorEarnings().toPlainString(),
                deal.status(), deal.paymentMethod() == null ? "" : deal.paymentMethod()};
    }

    /** Creates a read-only model for a donor deal tab. */
    private static DefaultTableModel dealModel() {
        return MarketplaceUi.model("ID", "Food", "KG", "Asking/KG", "Offer/KG",
                "Total", "Other party", "Status");
    }
}
