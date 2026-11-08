import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.regex.Pattern;

/** Shows the signed-in donor's donations or completed and discarded history. */
public class MyDonationsFrame extends JFrame {
    private final boolean history;
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Food", "Qty (KG)", "Type", "Price/KG", "Status",
                    "Received By", "Updated"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField(18);

    /** Creates a view of only this donor's donations. */
    public MyDonationsFrame(boolean history) {
        Access.requireDonor();
        this.history = history;
        LegacyUiStyle.prepare();
        setSize(1100, 640);
        setMinimumSize(new Dimension(850, 520));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader(history ? "My Donation History" : "My Donations"),
                BorderLayout.NORTH);
        JPanel north = new JPanel(new BorderLayout(8, 0));
        north.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        north.add(new JLabel("Search"), BorderLayout.WEST);
        north.add(search, BorderLayout.CENTER);
        table.setRowSorter(sorter);
        JPanel center = new JPanel(new BorderLayout());
        center.add(north, BorderLayout.NORTH);
        center.add(new JScrollPane(table), BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);
        RoundedButton refresh = new RoundedButton("REFRESH");
        JPanel bottom = new JPanel();
        bottom.add(refresh);
        add(bottom, BorderLayout.SOUTH);
        refresh.addActionListener(event -> loadRows());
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
        loadRows();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads donations filtered by the current donor id. */
    private void loadRows() {
        Access.requireDonor();
        model.setRowCount(0);
        String sql = "SELECT f.food_name, f.quantity, f.type, f.price_per_kg, f.status, "
                + "CASE WHEN r.receiver_name='SHELTER' THEN r.organization "
                + "WHEN r.receiver_name IS NOT NULL THEN CONCAT(r.receiver_name, ' - ', r.organization) "
                + "ELSE '-' END, COALESCE(r.created_at, f.prepared_time) "
                + "FROM food f LEFT JOIN requests r ON r.food_id=f.id AND r.status='COMPLETED' "
                + "WHERE f.donor_id=? ";
        if (history) {
            sql += "AND f.status IN ('COMPLETED','DISCARDED') ";
        }
        sql += "ORDER BY f.prepared_time DESC";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    java.math.BigDecimal price = result.getBigDecimal(4);
                    model.addRow(new Object[]{result.getString(1), result.getDouble(2),
                            result.getString(3), price == null ? "-" : MarketplaceService.money(price),
                            result.getString(5), result.getString(6), result.getTimestamp(7)});
                }
            }
            filter();
        } catch (Exception ex) {
            System.err.println("EcoBite donor donations load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load your donations.",
                    "Donations Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Filters visible donations by food or recipient text. */
    private void filter() {
        String value = search.getText().trim();
        sorter.setRowFilter(value.isEmpty() ? null
                : RowFilter.regexFilter("(?i)" + Pattern.quote(value), 0, 5));
    }
}
