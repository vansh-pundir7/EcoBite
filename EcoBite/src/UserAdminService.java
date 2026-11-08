import java.sql.Connection;
import java.sql.PreparedStatement;

/** Performs safe administrator actions on user accounts. */
final class UserAdminService {
    private UserAdminService() {
    }

    /** Resets one user's password and returns its one-time temporary value. */
    static String resetPassword(int userId, String username) throws Exception {
        Access.requireAdmin();
        String temporary = UserAdminRules.temporaryPassword();
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE users SET password=?, must_change_password=1 WHERE id=?")) {
                    update.setString(1, PasswordHasher.hash(temporary));
                    update.setInt(2, userId);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalStateException("The selected user no longer exists.");
                    }
                }
                ActivityLog.record(connection, Session.userId(), "PASSWORD_RESET",
                        "Reset password for user " + username + ".");
                connection.commit();
                return temporary;
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
