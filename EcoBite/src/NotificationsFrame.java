import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Lists the current user's messages and marks them read. */
public class NotificationsFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Message", "Received", "Read"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    /** Loads notifications that belong to the signed-in user. */
    public NotificationsFrame() {
        Access.requireReady();
        LegacyUiStyle.prepare();
        setSize(760, 520);
        setMinimumSize(new Dimension(620, 420));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Notifications"), BorderLayout.NORTH);
        JTable table = new JTable(model);
        add(LegacyUiStyle.fadeIn(new JScrollPane(table)), BorderLayout.CENTER);
        RoundedButton readAll = new RoundedButton("MARK ALL READ");
        LegacyUiStyle.setButtonStyle(readAll, "primary");
        JPanel bottom = new JPanel();
        bottom.add(readAll);
        add(bottom, BorderLayout.SOUTH);
        readAll.addActionListener(event -> markAllRead());
        loadRows();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads only the current user's notification rows. */
    private void loadRows() {
        Access.requireReady();
        model.setRowCount(0);
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT message, created_at, is_read FROM notifications "
                             + "WHERE user_id=? ORDER BY created_at DESC")) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    model.addRow(new Object[]{result.getString(1), result.getTimestamp(2),
                            result.getInt(3) == 1 ? "Read" : "Unread"});
                }
            }
        } catch (Exception ex) {
            System.err.println("EcoBite notifications load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load notifications.",
                    "Notifications Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Marks only this user's unread messages as read. */
    private void markAllRead() {
        Access.requireReady();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET is_read=1 WHERE user_id=? AND is_read=0")) {
            statement.setInt(1, Session.userId());
            statement.executeUpdate();
            loadRows();
            Toast.show(this, "Notifications marked as read.");
        } catch (Exception ex) {
            System.err.println("EcoBite notification update failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to update notifications.",
                    "Notifications Error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
