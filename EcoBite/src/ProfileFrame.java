import javax.swing.*;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Shows and updates the signed-in user's contact details. */
public class ProfileFrame extends JFrame {
    private final JTextField name = new JTextField(22);
    private final JTextField organization = new JTextField(22);
    private final JTextField phone = new JTextField(22);
    private final JTextField email = new JTextField(22);

    /** Loads the current user's own profile. */
    public ProfileFrame() {
        Access.requireReady();
        LegacyUiStyle.prepare();
        setSize(640, 500);
        setMinimumSize(new Dimension(560, 440));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("My Profile"), BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        addRow(form, 0, "Full name", name);
        addRow(form, 1, "Organization", organization);
        addRow(form, 2, "Phone", phone);
        addRow(form, 3, "Email", email);
        add(LegacyUiStyle.fadeIn(form), BorderLayout.CENTER);
        RoundedButton save = new RoundedButton("SAVE PROFILE");
        LegacyUiStyle.setButtonStyle(save, "primary");
        JPanel bottom = new JPanel();
        bottom.add(save);
        add(bottom, BorderLayout.SOUTH);
        save.addActionListener(event -> saveProfile());
        loadProfile();
        LegacyUiStyle.styleFrame(this);
    }

    /** Reads only the signed-in user's profile row. */
    private void loadProfile() {
        Access.requireReady();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT full_name, organization, phone, email FROM users WHERE id=?")) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Your account could not be found.");
                }
                name.setText(result.getString("full_name"));
                organization.setText(result.getString("organization"));
                phone.setText(result.getString("phone"));
                email.setText(result.getString("email"));
            }
        } catch (Exception ex) {
            System.err.println("EcoBite profile load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load your profile.",
                    "Profile Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Validates and updates only the signed-in user's profile. */
    private void saveProfile() {
        Access.requireReady();
        String error = Validator.fullName(name.getText());
        if (error == null) {
            error = Validator.required(organization.getText(), "Organization");
        }
        if (error == null && organization.getText().trim().length() > 100) {
            error = "Organization must be 100 characters or fewer.";
        }
        if (error == null) {
            error = Validator.phone(phone.getText().trim());
        }
        if (error == null) {
            error = email.getText().trim().length() > 254
                    ? "Email must be 254 characters or fewer." : Validator.email(email.getText());
        }
        if (error != null) {
            JOptionPane.showMessageDialog(this, error, "Check Details", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE users SET full_name=?, organization=?, phone=?, email=? WHERE id=?")) {
            statement.setString(1, name.getText().trim());
            statement.setString(2, organization.getText().trim());
            statement.setString(3, phone.getText().trim());
            statement.setString(4, email.getText().trim());
            statement.setInt(5, Session.userId());
            if (statement.executeUpdate() != 1) {
                throw new IllegalStateException("Your account could not be updated.");
            }
            Session.start(Session.userId(), Session.username(), Session.role(), Session.userType(),
                    name.getText().trim());
            Toast.show(this, "Profile updated.");
        } catch (Exception ex) {
            System.err.println("EcoBite profile update failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to update your profile.",
                    "Profile Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Adds one labeled profile row. */
    private void addRow(JPanel panel, int row, String label, JComponent field) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(10, 12, 10, 12);
        c.gridx = 0;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        panel.add(field, c);
    }
}
