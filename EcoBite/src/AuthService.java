import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Checks account credentials and records sign-in activity. */
final class AuthService {
    private AuthService() {
    }

    /** Checks one username and updates its last-login time on success. */
    static Result authenticate(String username, String password) throws Exception {
        return authenticate(username, password, "UNSPECIFIED");
    }

    /** Checks credentials for one login tab and records which tab was used. */
    static Result authenticate(String username, String password, String loginTab) throws Exception {
        String name = username == null ? "" : username.trim();
        String tab = normalizeTab(loginTab);
        long remaining = LoginLockout.remaining(name, System.currentTimeMillis());
        if (remaining > 0) {
            return Result.locked(remaining);
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try (PreparedStatement query = connection.prepareStatement(
                     "SELECT id, password, role, user_type, full_name, is_active, "
                             + "must_change_password FROM users WHERE LOWER(username)=LOWER(?)")) {
                query.setString(1, name);
                try (ResultSet results = query.executeQuery()) {
                    if (!results.next()) {
                        ActivityLog.record(connection, null, "LOGIN_FAILURE",
                                "Incorrect sign-in credentials for " + safeName(name)
                                        + " using the " + tab + " tab.");
                        long locked = LoginLockout.failed(name, System.currentTimeMillis());
                        connection.commit();
                        return locked > 0 ? Result.locked(locked) : Result.invalid();
                    }
                    int userId = results.getInt("id");
                    String stored = results.getString("password");
                    if (!PasswordHasher.verify(password, stored)) {
                        ActivityLog.record(connection, userId, "LOGIN_FAILURE",
                                "Incorrect sign-in credentials using the " + tab + " tab.");
                        long locked = LoginLockout.failed(name, System.currentTimeMillis());
                        connection.commit();
                        return locked > 0 ? Result.locked(locked) : Result.invalid();
                    }
                    if (results.getInt("is_active") != 1) {
                        ActivityLog.record(connection, userId, "LOGIN_FAILURE",
                                "Inactive account sign-in blocked using the " + tab + " tab.");
                        connection.commit();
                        return Result.inactive();
                    }
                    String role = results.getString("role");
                    String userType = results.getString("user_type");
                    boolean correctTab = switch (tab) {
                        case "ADMIN" -> "ADMIN".equalsIgnoreCase(role);
                        case "NGO" -> "USER".equalsIgnoreCase(role)
                                && "NGO".equalsIgnoreCase(userType);
                        case "DONOR" -> "USER".equalsIgnoreCase(role)
                                && "DONOR".equalsIgnoreCase(userType);
                        case "USER" -> "USER".equalsIgnoreCase(role);
                        default -> true;
                    };
                    if (!correctTab) {
                        ActivityLog.record(connection, userId, "LOGIN_TAB_MISMATCH",
                                "Valid credentials used on the " + tab + " tab.");
                        connection.commit();
                        return Result.wrongTab(role, userType);
                    }
                    String fullName = results.getString("full_name");
                    boolean mustChange = results.getInt("must_change_password") == 1;
                    if (!stored.startsWith("sha256:")) {
                        PasswordHasher.updatePassword(connection, userId, PasswordHasher.hash(password));
                    }
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE users SET last_login=NOW() WHERE id=?")) {
                        update.setInt(1, userId);
                        update.executeUpdate();
                    }
                    ActivityLog.record(connection, userId, "LOGIN_SUCCESS",
                            "Signed in using the " + tab + " tab.");
                    connection.commit();
                    LoginLockout.succeeded(name);
                    return Result.success(userId, name, role, userType, fullName, mustChange);
                }
            }
        }
    }

    private static String normalizeTab(String loginTab) {
        if (loginTab == null) {
            return "UNSPECIFIED";
        }
        String tab = loginTab.trim().toUpperCase();
        return switch (tab) {
            case "ADMIN", "NGO", "DONOR", "USER" -> tab;
            default -> "UNSPECIFIED";
        };
    }

    /** Keeps account names short and safe in the activity log. */
    private static String safeName(String name) {
        return name.length() > 20 ? name.substring(0, 20) : name;
    }

    /** Stores the result of one sign-in attempt. */
    static final class Result {
        final boolean success;
        final String state;
        final long lockMilliseconds;
        final int userId;
        final String username;
        final String role;
        final String userType;
        final String fullName;
        final boolean mustChangePassword;

        private Result(boolean success, String state, long lockMilliseconds, int userId,
                       String username, String role, String userType, String fullName,
                       boolean mustChangePassword) {
            this.success = success;
            this.state = state;
            this.lockMilliseconds = lockMilliseconds;
            this.userId = userId;
            this.username = username;
            this.role = role;
            this.userType = userType;
            this.fullName = fullName;
            this.mustChangePassword = mustChangePassword;
        }

        static Result invalid() {
            return new Result(false, "INVALID", 0, 0, null, null, null, null, false);
        }

        static Result inactive() {
            return new Result(false, "INACTIVE", 0, 0, null, null, null, null, false);
        }

        static Result wrongTab(String role, String userType) {
            return new Result(false, "WRONG_TAB", 0, 0, null, role, userType, null, false);
        }

        static Result locked(long milliseconds) {
            return new Result(false, "LOCKED", milliseconds, 0, null, null, null, null, false);
        }

        static Result success(int id, String username, String role, String userType,
                              String fullName, boolean mustChange) {
            return new Result(true, "SUCCESS", 0, id, username, role, userType, fullName,
                    mustChange);
        }
    }
}
