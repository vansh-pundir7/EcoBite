import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;

/** Stores simple in-app messages for user accounts. */
final class Notifications {
    private Notifications() {
    }

    /** Adds a notification inside the caller's transaction. */
    static void send(Connection connection, int userId, String message) throws Exception {
        send(connection, userId, message, null, null);
    }

    /** Adds a notification with an optional deep-link target. */
    static void send(Connection connection, int userId, String message, String type, Integer refId)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO notifications (user_id, message, type, ref_id) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, userId);
            statement.setString(2, message);
            if (type == null) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(3, type);
            }
            if (refId == null) {
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(4, refId);
            }
            statement.executeUpdate();
        }
    }

    /** Marks one notification read only when it belongs to the signed-in user. */
    static void markRead(long id) throws Exception {
        Access.requireReady();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET is_read=1 WHERE id=? AND user_id=? AND is_read=0")) {
            statement.setLong(1, id);
            statement.setInt(2, Session.userId());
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
