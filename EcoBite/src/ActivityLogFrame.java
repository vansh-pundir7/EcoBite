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

/** Shows the latest two hundred account and food events to administrators. */
public class ActivityLogFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Date", "User ID", "Action", "Details"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField(18);

    /** Creates the read-only administrator activity log. */
    public ActivityLogFrame() {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setSize(1050, 640);
        setMinimumSize(new Dimension(820, 520));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Activity Log"), BorderLayout.NORTH);
        JPanel searchBar = new JPanel(new BorderLayout(8, 0));
        searchBar.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        searchBar.add(new JLabel("Search"), BorderLayout.WEST);
        searchBar.add(search, BorderLayout.CENTER);
        JPanel center = new JPanel(new BorderLayout());
        center.add(searchBar, BorderLayout.NORTH);
        table.setRowSorter(sorter);
        center.add(new JScrollPane(table), BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);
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

    /** Loads the latest two hundred log rows without editing them. */
    private void loadRows() {
        Access.requireAdmin();
        model.setRowCount(0);
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT created_at, user_id, action, details FROM activity_log "
                             + "ORDER BY created_at DESC, id DESC LIMIT 200");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                model.addRow(new Object[]{result.getTimestamp(1), result.getObject(2),
                        result.getString(3), result.getString(4)});
            }
        } catch (Exception ex) {
            System.err.println("EcoBite activity log load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load the activity log.",
                    "Activity Log Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Filters the loaded rows without changing the database. */
    private void filter() {
        String text = search.getText().trim();
        sorter.setRowFilter(text.isEmpty() ? null
                : RowFilter.regexFilter("(?i)" + Pattern.quote(text)));
    }
}
