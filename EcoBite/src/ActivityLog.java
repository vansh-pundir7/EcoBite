import java.sql.Connection;
import java.sql.PreparedStatement;

/** Writes password-free account and food events to the activity log. */
final class ActivityLog {
    private ActivityLog() {
    }

    /** Saves an event using a new database connection. */
    static void record(String action, String details) throws Exception {
        record(Session.userId() > 0 ? Session.userId() : null, action, details);
    }

    /** Saves an event for the given user, or null for anonymous actions. */
    static void record(Integer userId, String action, String details) throws Exception {
        try (Connection connection = DB.get()) {
            record(connection, userId, action, details);
        }
    }

    /** Saves an event on the caller's current transaction. */
    static void record(Connection connection, Integer userId, String action, String details)
            throws Exception {
        String sql = "INSERT INTO activity_log (user_id, action, details) VALUES (?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (userId == null || userId <= 0) {
                statement.setNull(1, java.sql.Types.INTEGER);
            } else {
                statement.setInt(1, userId);
            }
            statement.setString(2, action);
            statement.setString(3, details == null ? "" : details);
            statement.executeUpdate();
        }
    }
}
