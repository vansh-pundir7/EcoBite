import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows pending food requests and lets the user approve or reject them. */
public class RequestsFrame extends JFrame {

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Req ID", "Food", "Qty (KG)", "Name", "Organization", "Phone",
                    "Status", "Admin note"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final JPanel center = new JPanel(new CardLayout());

    /** Creates the requests table and its action buttons. */
    public RequestsFrame() {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setSize(1040, 620);
        setMinimumSize(new Dimension(860, 520));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Pending Requests"), BorderLayout.NORTH);
        center.add(new JScrollPane(table), "table");
        JLabel empty = new JLabel("No pending requests", SwingConstants.CENTER);
        empty.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(empty);
        center.add(empty, "empty");
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);

        JButton approve = new RoundedButton("APPROVE");
        LegacyUiStyle.setButtonStyle(approve, "primary");
        JButton reject = new RoundedButton("REJECT");
        LegacyUiStyle.setButtonStyle(reject, "danger");
        JButton refresh = new RoundedButton("REFRESH");
        JPanel bottom = new JPanel();
        bottom.add(approve);
        bottom.add(reject);
        bottom.add(refresh);
        add(bottom, BorderLayout.SOUTH);
        approve.addActionListener(event -> updateStatus("COMPLETED", "COMPLETED"));
        reject.addActionListener(event -> confirmReject());
        refresh.addActionListener(event -> loadRequests());
        loadRequests();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads pending requests and displays a friendly empty message if none exist. */
    private void loadRequests() {
        Access.requireAdmin();
        model.setRowCount(0);
        String sql = "SELECT r.id, f.food_name, f.quantity, "
                + "COALESCE(u.full_name,r.receiver_name), r.organization, r.phone, r.status, r.admin_note "
                + "FROM requests r JOIN food f ON r.food_id=f.id "
                + "LEFT JOIN users u ON u.id=r.user_id "
                + "WHERE r.status='PENDING' ORDER BY r.id";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                model.addRow(new Object[]{results.getInt(1), results.getString(2),
                        results.getDouble(3), results.getString(4), results.getString(5),
                        results.getString(6), results.getString(7), results.getString(8)});
            }
            ((CardLayout) center.getLayout()).show(center,
                    model.getRowCount() == 0 ? "empty" : "table");
        } catch (Exception ex) {
            System.err.println("EcoBite request list load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this,
                    "Unable to load requests. Check MySQL and the database setup.",
                    "Database Connection Problem", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Confirms that the user intends to reject the selected request. */
    private void confirmReject() {
        Access.requireAdmin();
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a request first.",
                    "No Request Selected", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JTextArea reason = new JTextArea(4, 28);
        reason.setLineWrap(true);
        reason.setWrapStyleWord(true);
        JPanel form = new JPanel(new BorderLayout(6, 6));
        form.add(new JLabel("Optional reason for rejection:"), BorderLayout.NORTH);
        form.add(new JScrollPane(reason), BorderLayout.CENTER);
        int answer = JOptionPane.showConfirmDialog(this, form, "Confirm Rejection",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            updateStatus("REJECTED", "AVAILABLE", reason.getText().trim());
        }
    }

    /** Updates the request and its food row together, rolling back either on failure. */
    private void updateStatus(String requestStatus, String foodStatus) {
        Access.requireAdmin();
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a request first.",
                    "No Request Selected", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int requestId = (int) model.getValueAt(table.convertRowIndexToModel(row), 0);
        String note = requestStatus.equals("REJECTED") ? "" : null;
        updateStatus(requestStatus, foodStatus, note);
    }

    /** Updates a request, its food, notifications, and log in one transaction. */
    private void updateStatus(String requestStatus, String foodStatus, String note) {
        Access.requireAdmin();
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a request first.",
                    "No Request Selected", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int requestId = (int) model.getValueAt(table.convertRowIndexToModel(row), 0);
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                int foodId;
                Integer ngoId;
                Integer donorId;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT r.food_id, r.user_id, f.donor_id FROM requests r "
                                + "JOIN food f ON f.id=r.food_id WHERE r.id=? AND r.status='PENDING'")) {
                    select.setInt(1, requestId);
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            throw new IllegalStateException("This request is no longer pending.");
                        }
                        foodId = result.getInt(1);
                        int ngo = result.getInt(2);
                        ngoId = result.wasNull() ? null : ngo;
                        int donor = result.getInt(3);
                        donorId = result.wasNull() ? null : donor;
                    }
                }
                try (PreparedStatement updateRequest = connection.prepareStatement(
                        "UPDATE requests SET status=?, admin_note=? WHERE id=? AND status='PENDING'");
                     PreparedStatement updateFood = connection.prepareStatement(
                             "UPDATE food SET status=? WHERE id=?")) {
                    updateRequest.setString(1, requestStatus);
                    if (note == null || note.isBlank()) {
                        updateRequest.setNull(2, java.sql.Types.VARCHAR);
                    } else {
                        updateRequest.setString(2, note.substring(0, Math.min(255, note.length())));
                    }
                    updateRequest.setInt(3, requestId);
                    if (updateRequest.executeUpdate() != 1) {
                        throw new IllegalStateException("This request is no longer pending.");
                    }
                    updateFood.setString(1, foodStatus);
                    updateFood.setInt(2, foodId);
                    if (updateFood.executeUpdate() != 1) {
                        throw new IllegalStateException("The related food item no longer exists.");
                    }
                }
                if (ngoId != null) {
                    String rejectedMessage = "Your food request was rejected."
                            + (note == null || note.isBlank() ? ""
                            : " Reason: " + note.substring(0, Math.min(170, note.length())));
                    Notifications.send(connection, ngoId, requestStatus.equals("COMPLETED")
                            ? "Your food request was approved."
                            : rejectedMessage);
                }
                if (requestStatus.equals("COMPLETED") && donorId != null) {
                    Notifications.send(connection, donorId, "Your food donation was taken by an NGO.");
                }
                ActivityLog.record(connection, Session.userId(),
                        requestStatus.equals("COMPLETED") ? "APPROVE" : "REJECT",
                        "Changed request " + requestId + " to " + requestStatus + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
            loadRequests();
            Toast.show(this, requestStatus.equals("COMPLETED")
                    ? "Request approved." : "Request rejected.");
        } catch (Exception ex) {
            System.err.println("EcoBite request update failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to update the request. " + ex.getMessage(),
                    "Request Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
