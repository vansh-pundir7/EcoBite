import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows the signed-in NGO's requests and lets it cancel pending ones. */
public class NgoRequestsFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"ID", "Food", "Qty (KG)", "Status", "Date", "Admin note"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);

    /** Loads only requests made by the current NGO. */
    public NgoRequestsFrame() {
        Access.requireNgo();
        LegacyUiStyle.prepare();
        setSize(1000, 620);
        setMinimumSize(new Dimension(820, 520));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("My Requests"), BorderLayout.NORTH);
        add(LegacyUiStyle.fadeIn(new JScrollPane(table)), BorderLayout.CENTER);
        RoundedButton cancel = new RoundedButton("CANCEL PENDING");
        LegacyUiStyle.setButtonStyle(cancel, "danger");
        RoundedButton refresh = new RoundedButton("REFRESH");
        JPanel bottom = new JPanel();
        bottom.add(cancel);
        bottom.add(refresh);
        add(bottom, BorderLayout.SOUTH);
        cancel.addActionListener(event -> cancelSelected());
        refresh.addActionListener(event -> loadRequests());
        loadRequests();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads the current NGO's requests and admin notes. */
    private void loadRequests() {
        Access.requireNgo();
        model.setRowCount(0);
        String sql = "SELECT r.id, f.food_name, f.quantity, r.status, r.created_at, r.admin_note "
                + "FROM requests r JOIN food f ON f.id=r.food_id "
                + "WHERE r.user_id=? ORDER BY r.created_at DESC";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    model.addRow(new Object[]{result.getInt(1), result.getString(2),
                            result.getDouble(3), result.getString(4), result.getTimestamp(5),
                            result.getString(6)});
                }
            }
        } catch (Exception ex) {
            System.err.println("EcoBite NGO requests load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load your requests.",
                    "Requests Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Cancels the selected pending request and makes its food available again. */
    private void cancelSelected() {
        Access.requireNgo();
        int selected = table.getSelectedRow();
        if (selected < 0) {
            JOptionPane.showMessageDialog(this, "Select a request first.",
                    "No Request Selected", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int viewRow = table.convertRowIndexToModel(selected);
        int requestId = (int) model.getValueAt(viewRow, 0);
        if (!"PENDING".equals(model.getValueAt(viewRow, 3))) {
            Toast.show(this, "Only pending requests can be cancelled.");
            return;
        }
        if (JOptionPane.showConfirmDialog(this, "Cancel this pending request?",
                "Confirm Cancellation", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                int foodId;
                try (PreparedStatement find = connection.prepareStatement(
                        "SELECT food_id FROM requests WHERE id=? AND user_id=? AND status='PENDING'")) {
                    find.setInt(1, requestId);
                    find.setInt(2, Session.userId());
                    try (ResultSet result = find.executeQuery()) {
                        if (!result.next()) {
                            throw new IllegalStateException("This request is no longer pending.");
                        }
                        foodId = result.getInt(1);
                    }
                }
                try (PreparedStatement request = connection.prepareStatement(
                        "UPDATE requests SET status='CANCELLED' WHERE id=? AND user_id=? "
                                + "AND status='PENDING'");
                     PreparedStatement food = connection.prepareStatement(
                             "UPDATE food SET status='AVAILABLE' WHERE id=? AND status='REQUESTED'")) {
                    request.setInt(1, requestId);
                    request.setInt(2, Session.userId());
                    if (request.executeUpdate() != 1) {
                        throw new IllegalStateException("This request is no longer pending.");
                    }
                    food.setInt(1, foodId);
                    if (food.executeUpdate() != 1) {
                        throw new IllegalStateException("The related food is no longer requested.");
                    }
                }
                ActivityLog.record(connection, Session.userId(), "CANCEL",
                        "Cancelled request " + requestId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
            loadRequests();
            Toast.show(this, "Request cancelled.");
        } catch (Exception ex) {
            System.err.println("EcoBite NGO request cancellation failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to cancel the request. " + ex.getMessage(),
                    "Cancellation Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
