import javax.swing.*;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Lets a user replace the current or temporary password. */
public class ChangePasswordFrame extends JFrame {
    private final JPasswordField oldPassword = new JPasswordField(20);
    private final JPasswordField newPassword = new JPasswordField(20);
    private final JPasswordField confirmPassword = new JPasswordField(20);
    private final boolean forced;
    private final IdleLogoutManager idleLogout;

    /** Creates a password form and can prevent closing during a required change. */
    public ChangePasswordFrame(boolean forced) {
        Access.requireLogin();
        this.forced = forced;
        LegacyUiStyle.prepare();
        setSize(600, 450);
        setMinimumSize(new Dimension(520, 400));
        setDefaultCloseOperation(forced ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Change Password"), BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        if (forced) {
            form.add(new JLabel("A temporary password was set. Change it to continue."));
        }
        addRow(form, forced ? 1 : 0, "Current password", oldPassword);
        addRow(form, forced ? 2 : 1, "New password", newPassword);
        addRow(form, forced ? 3 : 2, "Confirm password", confirmPassword);
        add(LegacyUiStyle.fadeIn(form), BorderLayout.CENTER);
        RoundedButton save = new RoundedButton("SAVE PASSWORD");
        LegacyUiStyle.setButtonStyle(save, "primary");
        JPanel bottom = new JPanel();
        bottom.add(save);
        add(bottom, BorderLayout.SOUTH);
        save.addActionListener(event -> changePassword());
        idleLogout = forced ? new IdleLogoutManager(this) : null;
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                if (idleLogout != null) {
                    idleLogout.stop();
                }
            }
        });
        LegacyUiStyle.styleFrame(this);
    }

    /** Verifies the old password and saves a validated replacement. */
    private void changePassword() {
        Access.requireLogin();
        String oldValue = new String(oldPassword.getPassword());
        String next = new String(newPassword.getPassword());
        try {
            PasswordService.change(Session.userId(), oldValue, next,
                    new String(confirmPassword.getPassword()));
            Session.passwordChanged();
            Toast.show(this, "Password changed successfully.");
            if (forced) {
                HomeRouter.open();
            }
            dispose();
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Password Not Changed",
                    JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            System.err.println("EcoBite password change failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to change the password.",
                    "Password Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Adds one labeled password row. */
    private void addRow(JPanel panel, int row, String label, JComponent field) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(10, 12, 10, 12);
        c.gridx = 0;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, c);
    }
}
