import javax.swing.*;
import java.awt.*;

/** Creates active NGO and donor accounts with validated details. */
public class SignupFrame extends JFrame {
    private final JTextField fullName = new JTextField(22);
    private final JTextField username = new JTextField(22);
    private final JTextField organization = new JTextField(22);
    private final JTextField phone = new JTextField(22);
    private final JTextField email = new JTextField(22);
    private final JComboBox<String> userType = new JComboBox<>(new String[]{"NGO", "DONOR"});
    private final JPasswordField password = new JPasswordField(22);
    private final JPasswordField confirm = new JPasswordField(22);
    private final JCheckBox showPassword = new JCheckBox("Show passwords");

    /** Creates the public sign-up form. */
    public SignupFrame() {
        LegacyUiStyle.prepare();
        setTitle(LegacyUiStyle.APP_NAME);
        setSize(650, 700);
        setMinimumSize(new Dimension(560, 620));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Create Account"), BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(8, 24, 8, 24));
        addRow(form, 0, "Full name", fullName);
        addRow(form, 1, "Username", username);
        addRow(form, 2, "Organization", organization);
        addRow(form, 3, "Phone (10 digits)", phone);
        addRow(form, 4, "Email", email);
        addRow(form, 5, "Account type", userType);
        addRow(form, 6, "Password", password);
        addRow(form, 7, "Confirm password", confirm);
        GridBagConstraints c = constraints(8);
        c.gridx = 1;
        form.add(showPassword, c);
        add(LegacyUiStyle.fadeIn(form), BorderLayout.CENTER);

        RoundedButton create = new RoundedButton("CREATE ACCOUNT");
        LegacyUiStyle.setButtonStyle(create, "primary");
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 12));
        JButton cancel = new RoundedButton("CANCEL");
        bottom.add(create);
        bottom.add(cancel);
        add(bottom, BorderLayout.SOUTH);
        char echo = password.getEchoChar();
        showPassword.addActionListener(event -> {
            char value = showPassword.isSelected() ? (char) 0 : echo;
            password.setEchoChar(value);
            confirm.setEchoChar(value);
        });
        create.addActionListener(event -> register());
        cancel.addActionListener(event -> dispose());
        LegacyUiStyle.styleFrame(this);
    }

    /** Saves the new user only after all account fields pass validation. */
    private void register() {
        String passwordText = new String(password.getPassword());
        if (!passwordText.equals(new String(confirm.getPassword()))) {
            JOptionPane.showMessageDialog(this, "Passwords do not match.",
                    "Check Details", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            AccountService.register(fullName.getText(), username.getText(), organization.getText(),
                    phone.getText(), email.getText(), (String) userType.getSelectedItem(),
                    passwordText);
            Toast.show(this, "Account created. You can now sign in.");
            dispose();
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Check Details",
                    JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            System.err.println("EcoBite account creation failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to create the account. " + ex.getMessage(),
                    "Sign Up Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Adds one labeled field row to the form. */
    private void addRow(JPanel panel, int row, String label, JComponent field) {
        GridBagConstraints c = constraints(row);
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_END;
        panel.add(new JLabel(label + ":"), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, c);
    }

    /** Builds shared form-row layout constraints. */
    private GridBagConstraints constraints(int row) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(6, 8, 6, 8);
        return c;
    }
}
