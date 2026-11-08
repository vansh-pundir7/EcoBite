import javax.swing.*;

// ============================================
// ECOBITE - main file (yahin se program start hoga)
// ============================================
public class EcoBite {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                SchemaUpdater.update();
            } catch (Exception ex) {
                System.err.println("EcoBite schema update failed: " + ex.getMessage());
                JOptionPane.showMessageDialog(null,
                        "Unable to update the EcoBite database. Check MySQL and your database setup.",
                        "Database Setup Problem", JOptionPane.ERROR_MESSAGE);
                return;
            }
            ExpiryService.start();
            try {
                PasswordHasher.ensureDefaultAdmin();
            } catch (Exception ex) {
                System.err.println("EcoBite startup database check failed: " + ex.getMessage());
            }
            new LoginFrame().setVisible(true);
        });
    }
}
