import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Lists the current user's messages and marks them read. */
public class NotificationsFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"ID", "Message", "Received", "Read", "Type", "Reference"}, 0) {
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
        table.removeColumn(table.getColumnModel().getColumn(5));
        table.removeColumn(table.getColumnModel().getColumn(4));
        table.removeColumn(table.getColumnModel().getColumn(0));
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                Component component = super.getTableCellRendererComponent(
                        source, value, selected, focused, row, column);
                int modelRow = source.convertRowIndexToModel(row);
                boolean unread = "Unread".equals(model.getValueAt(modelRow, 3));
                component.setFont(source.getFont().deriveFont(
                        unread ? Font.BOLD : Font.PLAIN));
                return component;
            }
        });
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    openSelected(table);
                }
            }
        });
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
                     "SELECT id, message, created_at, is_read, type, ref_id FROM notifications "
                             + "WHERE user_id=? ORDER BY created_at DESC")) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    model.addRow(new Object[]{result.getLong(1), result.getString(2),
                            result.getTimestamp(3), result.getInt(4) == 1 ? "Read" : "Unread",
                            result.getString(5), result.getObject(6)});
                }
            }
        } catch (Exception ex) {
            System.err.println("EcoBite notifications load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load notifications.",
                    "Notifications Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void openSelected(JTable table) {
        Access.requireReady();
        int row = table.convertRowIndexToModel(table.getSelectedRow());
        long id = ((Number) model.getValueAt(row, 0)).longValue();
        String type = (String) model.getValueAt(row, 4);
        Object reference = model.getValueAt(row, 5);
        try {
            Notifications.markRead(id);
            loadRows();
            if (reference == null) {
                return;
            }
            int refId = ((Number) reference).intValue();
            if ("DEAL".equals(type)) {
                MarketplaceService.Deal deal = MarketplaceService.dealForCurrentUser(refId);
                if (Session.hasUserType("NGO")) {
                    int tab = "ACCEPTED".equals(deal.status()) ? 2
                            : "PAID".equals(deal.status()) ? 3 : 1;
                    new NgoMarketplaceFrame(tab, refId).setVisible(true);
                } else if (Session.hasUserType("DONOR")) {
                    int tab = "PAYMENT_PENDING".equals(deal.status()) ? 2
                            : "PAID".equals(deal.status()) ? 3 : 1;
                    new DonorMarketplaceFrame(tab, refId).setVisible(true);
                }
            } else if ("REQUEST".equals(type)) {
                if (Session.hasUserType("NGO")) {
                    new NgoRequestsFrame().setVisible(true);
                } else if (Session.hasUserType("DONOR")) {
                    new MyDonationsFrame(false).setVisible(true);
                }
            }
        } catch (Exception ex) {
            System.err.println("EcoBite notification routing failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to open this notification.",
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
