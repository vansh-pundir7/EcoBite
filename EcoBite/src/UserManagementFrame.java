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

/** Lets administrators search, activate, promote, and reset user accounts. */
public class UserManagementFrame extends JFrame {
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"ID", "Username", "Name", "Organization", "Type", "Role",
                    "Active", "Last login", "Created"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField(20);

    /** Creates the admin-only user management screen. */
    public UserManagementFrame() {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setSize(1200, 680);
        setMinimumSize(new Dimension(900, 560));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("User Management"), BorderLayout.NORTH);
        JPanel north = new JPanel(new BorderLayout(8, 0));
        north.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        north.add(new JLabel("Search"), BorderLayout.WEST);
        north.add(search, BorderLayout.CENTER);
        JPanel center = new JPanel(new BorderLayout());
        center.add(north, BorderLayout.NORTH);
        table.setRowSorter(sorter);
        center.add(new JScrollPane(table), BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 10));
        RoundedButton active = new RoundedButton("ACTIVATE / DEACTIVATE");
        RoundedButton reset = new RoundedButton("RESET PASSWORD");
        RoundedButton role = new RoundedButton("MAKE ADMIN / USER");
        RoundedButton refresh = new RoundedButton("REFRESH");
        LegacyUiStyle.setButtonStyle(active, "primary");
        actions.add(active);
        actions.add(reset);
        actions.add(role);
        actions.add(refresh);
        add(actions, BorderLayout.SOUTH);
        active.addActionListener(event -> toggleActive());
        reset.addActionListener(event -> resetPassword());
        role.addActionListener(event -> toggleRole());
        refresh.addActionListener(event -> loadUsers());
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
        loadUsers();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads all accounts without reading their password hashes. */
    private void loadUsers() {
        Access.requireAdmin();
        model.setRowCount(0);
        String sql = "SELECT id, username, full_name, organization, user_type, role, is_active, "
                + "last_login, created_at FROM users ORDER BY id";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                model.addRow(new Object[]{result.getInt(1), result.getString(2),
                        result.getString(3), result.getString(4), result.getString(5),
                        result.getString(6), result.getInt(7) == 1 ? "Active" : "Inactive",
                        result.getTimestamp(8), result.getTimestamp(9)});
            }
            filter();
        } catch (Exception ex) {
            System.err.println("EcoBite user list load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load users.",
                    "User Management Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Filters visible accounts by username, name, organization, or type. */
    private void filter() {
        String value = search.getText().trim();
        sorter.setRowFilter(value.isEmpty() ? null
                : RowFilter.regexFilter("(?i)" + Pattern.quote(value), 1, 2, 3, 4));
    }

    /** Activates or deactivates the selected account after confirmation. */
    private void toggleActive() {
        Access.requireAdmin();
        int row = selectedModelRow();
        if (row < 0) {
            return;
        }
        int id = (int) model.getValueAt(row, 0);
        String username = model.getValueAt(row, 1).toString();
        boolean active = "Active".equals(model.getValueAt(row, 6));
        boolean admin = "ADMIN".equals(model.getValueAt(row, 5));
        try {
            UserAdminRules.requireCanDeactivate(Session.userId(), id,
                    admin ? "ADMIN" : "USER", active, activeAdminCount());
        } catch (IllegalStateException ex) {
            showBlocked(ex.getMessage());
            return;
        }
        String action = active ? "deactivate" : "activate";
        if (!confirm("Are you sure you want to " + action + " " + username + "?")) {
            return;
        }
        runUserUpdate(id, "UPDATE users SET is_active=? WHERE id=?",
                active ? 0 : 1, admin ? "ADMIN" : "USER", active,
                "USER_STATUS",
                action + "d account " + username + ".");
    }

    /** Resets the selected user's password and displays its temporary value once. */
    private void resetPassword() {
        Access.requireAdmin();
        int row = selectedModelRow();
        if (row < 0) {
            return;
        }
        int id = (int) model.getValueAt(row, 0);
        String username = model.getValueAt(row, 1).toString();
        if (!confirm("Reset the password for " + username + "?")) {
            return;
        }
        try {
            String temporary = UserAdminService.resetPassword(id, username);
            JOptionPane.showMessageDialog(this,
                    "Temporary password for " + username + ":\n\n" + temporary
                            + "\n\nIt will be shown only once.",
                    "Temporary Password", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            System.err.println("EcoBite password reset failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to reset the password.",
                    "Password Reset Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Promotes the selected user or demotes an administrator after confirmation. */
    private void toggleRole() {
        Access.requireAdmin();
        int row = selectedModelRow();
        if (row < 0) {
            return;
        }
        int id = (int) model.getValueAt(row, 0);
        String username = model.getValueAt(row, 1).toString();
        boolean admin = "ADMIN".equals(model.getValueAt(row, 5));
        boolean active = "Active".equals(model.getValueAt(row, 6));
        try {
            UserAdminRules.requireCanChangeRole(Session.userId(), id,
                    admin ? "ADMIN" : "USER", active, activeAdminCount());
        } catch (IllegalStateException ex) {
            showBlocked(ex.getMessage());
            return;
        }
        String nextRole = admin ? "USER" : "ADMIN";
        if (!confirm("Change " + username + " to " + nextRole + "?")) {
            return;
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                UserAdminRules.requireCanChangeRole(Session.userId(), id,
                        admin ? "ADMIN" : "USER", active, lockedActiveAdminCount(connection));
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE users SET role=?, user_type=CASE WHEN ?='ADMIN' THEN NULL "
                                + "WHEN user_type IS NULL THEN 'NGO' ELSE user_type END "
                                + "WHERE id=?")) {
                    update.setString(1, nextRole);
                    update.setString(2, nextRole);
                    update.setInt(3, id);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalStateException("The selected user no longer exists.");
                    }
                }
                ActivityLog.record(connection, Session.userId(), "ROLE_CHANGE",
                        "Changed " + username + " role to " + nextRole + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
            loadUsers();
        } catch (Exception ex) {
            System.err.println("EcoBite role update failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to change the user's role.",
                    "User Management Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Updates one account status and records the change in the same transaction. */
    private void runUserUpdate(int id, String sql, int active, String targetRole,
                               boolean wasActive, String action, String details) {
        Access.requireAdmin();
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                if (active == 0) {
                    UserAdminRules.requireCanDeactivate(Session.userId(), id, targetRole,
                            wasActive, lockedActiveAdminCount(connection));
                }
                try (PreparedStatement update = connection.prepareStatement(sql)) {
                    update.setInt(1, active);
                    update.setInt(2, id);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalStateException("The selected user no longer exists.");
                    }
                }
                ActivityLog.record(connection, Session.userId(), action, details);
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
            loadUsers();
        } catch (Exception ex) {
            System.err.println("EcoBite user status update failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to update the user.",
                    "User Management Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Counts active administrators before a role or status change. */
    private int activeAdminCount() {
        Access.requireAdmin();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM users WHERE role='ADMIN' AND is_active=1");
             ResultSet result = statement.executeQuery()) {
            return result.next() ? result.getInt(1) : 0;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not check active administrators.", ex);
        }
    }

    /** Locks active administrator rows and counts them inside a transaction. */
    private int lockedActiveAdminCount(Connection connection) throws Exception {
        int count = 0;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM users WHERE role='ADMIN' AND is_active=1 FOR UPDATE");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                count++;
            }
        }
        return count;
    }

    /** Returns the selected row in the model or reports no selection. */
    private int selectedModelRow() {
        int selected = table.getSelectedRow();
        if (selected < 0) {
            JOptionPane.showMessageDialog(this, "Select a user first.",
                    "No User Selected", JOptionPane.WARNING_MESSAGE);
            return -1;
        }
        return table.convertRowIndexToModel(selected);
    }

    /** Asks the administrator to confirm one account change. */
    private boolean confirm(String message) {
        Access.requireAdmin();
        return JOptionPane.showConfirmDialog(this, message, "Confirm User Change",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    /** Shows a protected account change that cannot be made. */
    private void showBlocked(String message) {
        JOptionPane.showMessageDialog(this, message, "Action Not Allowed",
                JOptionPane.WARNING_MESSAGE);
    }

}
