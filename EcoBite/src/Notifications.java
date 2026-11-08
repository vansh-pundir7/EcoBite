import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Stores simple in-app messages for user accounts. */
final class Notifications {
    private Notifications() {
    }

    /** Adds a notification inside the caller's transaction. */
    static void send(Connection connection, int userId, String message) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO notifications (user_id, message) VALUES (?, ?)")) {
            statement.setInt(1, userId);
            statement.setString(2, message);
            statement.executeUpdate();
        }
    }

    /** Returns the current user's unread notification count. */
    static int unreadCount() throws Exception {
        Access.requireLogin();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM notifications WHERE user_id=? AND is_read=0")) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }
}
