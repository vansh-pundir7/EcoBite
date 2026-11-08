import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows only completed requests belonging to the signed-in NGO. */
public class NgoHistoryFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Food", "Qty (KG)", "Received", "Date"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    /** Loads the current NGO's completed request history. */
    public NgoHistoryFrame() {
        Access.requireNgo();
        LegacyUiStyle.prepare();
        setSize(900, 560);
        setMinimumSize(new Dimension(720, 460));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("My Completed Requests"), BorderLayout.NORTH);
        add(LegacyUiStyle.fadeIn(new JScrollPane(new JTable(model))), BorderLayout.CENTER);
        loadRows();
        LegacyUiStyle.styleFrame(this);
    }

    /** Reads completed request rows for the current NGO only. */
    private void loadRows() {
        Access.requireNgo();
        String sql = "SELECT f.food_name, f.quantity, r.organization, r.created_at "
                + "FROM requests r JOIN food f ON f.id=r.food_id "
                + "WHERE r.user_id=? AND r.status='COMPLETED' ORDER BY r.created_at DESC";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    model.addRow(new Object[]{result.getString(1), result.getDouble(2),
                            result.getString(3), result.getTimestamp(4)});
                }
            }
        } catch (Exception ex) {
            System.err.println("EcoBite NGO history load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load your history.",
                    "History Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
