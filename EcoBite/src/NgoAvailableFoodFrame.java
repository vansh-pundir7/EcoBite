import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Searches available human and animal food and submits eligible NGO requests. */
public class NgoAvailableFoodFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Type", "ID", "Food", "Qty (KG)", "Time Left"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField(18);
    private final JComboBox<String> typeFilter = new JComboBox<>(
            new String[]{"ALL", "HUMAN", "ANIMAL"});
    private final RoundedButton request = new RoundedButton("REQUEST SELECTED FOOD");
    private final RoundedButton buy = new RoundedButton("BUY SELECTED FOOD");
    private final List<Timestamp> expiries = new ArrayList<>();
    private final Map<Integer, MarketplaceService.Listing> purchasable = new HashMap<>();
    private final Timer countdown;

    /** Creates the NGO food list and its countdown. */
    public NgoAvailableFoodFrame() {
        Access.requireNgo();
        LegacyUiStyle.prepare();
        setSize(1000, 630);
        setMinimumSize(new Dimension(820, 520));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Available Food"), BorderLayout.NORTH);
        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        searchBar.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        searchBar.add(new JLabel("Type"));
        searchBar.add(typeFilter);
        searchBar.add(new JLabel("Search"));
        searchBar.add(search);
        JPanel center = new JPanel(new BorderLayout());
        center.add(searchBar, BorderLayout.NORTH);
        table.setRowSorter(sorter);
        center.add(new JScrollPane(table), BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);
        LegacyUiStyle.setButtonStyle(request, "primary");
        request.setEnabled(false);
        request.setToolTipText("Human food only. Animal food is assigned by an administrator.");
        buy.setEnabled(false);
        buy.setToolTipText("Buy listed human or animal food at its asking price.");
        RoundedButton marketplace = new RoundedButton("BARGAIN IN MARKETPLACE");
        marketplace.setToolTipText("Browse priced and free donor listings and make an offer.");
        RoundedButton refresh = new RoundedButton("REFRESH");
        JPanel bottom = new JPanel();
        bottom.add(request);
        bottom.add(buy);
        bottom.add(marketplace);
        bottom.add(refresh);
        add(bottom, BorderLayout.SOUTH);
        request.addActionListener(event -> requestSelected());
        buy.addActionListener(event -> MarketplaceUi.run(this, "NGO", this::buySelected));
        table.getSelectionModel().addListSelectionListener(event -> updateSelectionActions());
        typeFilter.addActionListener(event -> filter());
        marketplace.addActionListener(event -> {
            Access.requireNgo();
            new NgoMarketplaceFrame().setVisible(true);
        });
        refresh.addActionListener(event -> loadFood());
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                filter();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                filter();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                filter();
            }
        });
        countdown = new Timer(1000, event -> updateCountdowns());
        countdown.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                countdown.stop();
            }
        });
        loadFood();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads food that is currently available to every NGO. */
    private void loadFood() {
        Access.requireNgo();
        model.setRowCount(0);
        expiries.clear();
        try {
            List<FoodService.AvailableListing> listings = new ArrayList<>(
                    FoodService.availableHumanFoodForRequest());
            listings.addAll(FoodService.availableAnimalFood());
            purchasable.clear();
            for (MarketplaceService.Listing listing : MarketplaceService.availableListings()) {
                purchasable.put(listing.id(), listing);
            }
            for (FoodService.AvailableListing listing : listings) {
                Timestamp expiry = listing.expiry();
                expiries.add(expiry);
                model.addRow(new Object[]{listing.type(), listing.id(), listing.name(),
                        listing.quantity(), FoodListFrame.formatTimeLeft(
                        expiry, System.currentTimeMillis())});
            }
            filter();
        } catch (Exception ex) {
            System.err.println("EcoBite NGO food load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load available food.",
                    "Food List Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Filters the visible food by its name. */
    private void filter() {
        String value = search.getText().trim();
        List<RowFilter<Object, Object>> filters = new ArrayList<>();
        String type = (String) typeFilter.getSelectedItem();
        if (type != null && !"ALL".equals(type)) {
            filters.add(RowFilter.regexFilter("^" + type + "$", 0));
        }
        if (!value.isEmpty()) {
            filters.add(RowFilter.regexFilter("(?i)" + Pattern.quote(value), 2));
        }
        sorter.setRowFilter(filters.isEmpty() ? null : RowFilter.andFilter(filters));
        updateSelectionActions();
    }

    private void updateSelectionActions() {
        int selected = table.getSelectedRow();
        if (selected < 0) {
            request.setEnabled(false);
            buy.setEnabled(false);
            buy.setToolTipText("Buy listed human or animal food at its asking price.");
            return;
        }
        int row = table.convertRowIndexToModel(selected);
        request.setEnabled("HUMAN".equals(model.getValueAt(row, 0)));
        int foodId = ((Number) model.getValueAt(row, 1)).intValue();
        buy.setEnabled(purchasable.containsKey(foodId));
        buy.setToolTipText(buy.isEnabled()
                ? "Buy this " + model.getValueAt(row, 0) + " listing at its asking price."
                : "This food is not currently listed for marketplace purchase.");
    }

    private void buySelected() throws Exception {
        Access.requireNgo();
        int selected = table.getSelectedRow();
        if (selected < 0) {
            throw new IllegalArgumentException("Select food first.");
        }
        int row = table.convertRowIndexToModel(selected);
        int foodId = ((Number) model.getValueAt(row, 1)).intValue();
        MarketplaceService.Listing listing = purchasable.get(foodId);
        if (listing == null) {
            throw new IllegalStateException("This food is not currently listed for marketplace purchase.");
        }
        Integer dealId = MarketplaceUi.buyNow(this, listing);
        if (dealId != null) {
            loadFood();
            new NgoMarketplaceFrame(2, dealId).setVisible(true);
        }
    }

    /** Updates food countdowns without another database query. */
    private void updateCountdowns() {
        if (!Session.hasUserType("NGO")) {
            countdown.stop();
            return;
        }
        Access.requireNgo();
        long now = System.currentTimeMillis();
        for (int row = 0; row < expiries.size(); row++) {
            model.setValueAt(FoodListFrame.formatTimeLeft(expiries.get(row), now), row, 4);
        }
    }

    /** Opens the request form using the user's saved profile as a starting point. */
    private void requestSelected() {
        Access.requireNgo();
        int selected = table.getSelectedRow();
        if (selected < 0) {
            JOptionPane.showMessageDialog(this, "Select a food item first.",
                    "No Food Selected", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int modelRow = table.convertRowIndexToModel(selected);
        if (!"HUMAN".equals(model.getValueAt(modelRow, 0))) {
            JOptionPane.showMessageDialog(this, "Animal food is assigned by an administrator.",
                    "Request Not Available", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int foodId = ((Number) model.getValueAt(modelRow, 1)).intValue();
        JTextField name = new JTextField(18);
        JTextField organization = new JTextField(18);
        JTextField phone = new JTextField(18);
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT full_name, organization, phone FROM users WHERE id=?")) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    name.setText(result.getString(1));
                    organization.setText(result.getString(2));
                    phone.setText(result.getString(3));
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Could not load your profile for the request.", ex);
        }
        JPanel fields = new JPanel(new GridLayout(3, 2, 8, 8));
        fields.add(new JLabel("Receiver name"));
        fields.add(name);
        fields.add(new JLabel("Organization"));
        fields.add(organization);
        fields.add(new JLabel("Phone (10 digits)"));
        fields.add(phone);
        if (JOptionPane.showConfirmDialog(this, fields, "Request Food",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        String error = Validator.required(name.getText(), "Name");
        if (error == null) {
            error = Validator.required(organization.getText(), "Organization");
        }
        if (error == null) {
            error = Validator.phone(phone.getText().trim());
        }
        if (error != null) {
            JOptionPane.showMessageDialog(this, error, "Check Details", JOptionPane.WARNING_MESSAGE);
            return;
        }
        saveRequest(foodId, name.getText().trim(), organization.getText().trim(),
                phone.getText().trim());
    }

    /** Adds the request and changes food status in one transaction. */
    private void saveRequest(int foodId, String name, String organization, String phone) {
        Access.requireNgo();
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO requests (food_id, user_id, receiver_name, organization, phone, status) "
                            + "VALUES (?, ?, ?, ?, ?, 'PENDING')");
                 PreparedStatement update = connection.prepareStatement(
                         "UPDATE food SET status='REQUESTED' "
                                 + "WHERE id=? AND type='HUMAN' AND status='AVAILABLE' "
                                 + "AND NOT EXISTS (SELECT 1 FROM marketplace_deals "
                                 + "WHERE food_id=? AND status IN "
                                 + "('WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING'))")) {
                update.setInt(1, foodId);
                update.setInt(2, foodId);
                if (update.executeUpdate() != 1) {
                    throw new IllegalStateException("This food is no longer available.");
                }
                insert.setInt(1, foodId);
                insert.setInt(2, Session.userId());
                insert.setString(3, name);
                insert.setString(4, organization);
                insert.setString(5, phone);
                insert.executeUpdate();
                ActivityLog.record(connection, Session.userId(), "REQUEST",
                        "Requested food item " + foodId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
            loadFood();
            Toast.show(this, "Food request sent.");
        } catch (Exception ex) {
            System.err.println("EcoBite NGO request failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to save the request. " + ex.getMessage(),
                    "Request Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
