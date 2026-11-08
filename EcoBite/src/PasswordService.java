import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Changes the signed-in user's password and clears temporary password status. */
final class PasswordService {
    private PasswordService() {
    }

    /** Validates the replacement and saves it after checking the old password. */
    static void change(int userId, String oldPassword, String newPassword, String confirmation)
            throws Exception {
        Access.requireLogin();
        if (userId != Session.userId()) {
            throw new SecurityException("You can only change your own password.");
        }
        String error = Validator.password(newPassword);
        if (error == null && !newPassword.equals(confirmation)) {
            error = "Passwords do not match.";
        }
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT password FROM users WHERE id=?")) {
                    query.setInt(1, userId);
                    try (ResultSet result = query.executeQuery()) {
                        if (!result.next() || !PasswordHasher.verify(oldPassword, result.getString(1))) {
                            throw new IllegalArgumentException("Current password is incorrect.");
                        }
                    }
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE users SET password=?, must_change_password=0 WHERE id=?")) {
                    update.setString(1, PasswordHasher.hash(newPassword));
                    update.setInt(2, userId);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalStateException("The account could not be updated.");
                    }
                }
                ActivityLog.record(connection, userId, "PASSWORD_CHANGE", "Changed account password.");
                connection.commit();
                Session.passwordChanged();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
