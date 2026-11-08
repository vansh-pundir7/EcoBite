import java.awt.Window;

/** Stores the signed-in account for the current Swing session. */
final class Session {
    private static int userId;
    private static String username;
    private static String role;
    private static String userType;
    private static String fullName;
    private static boolean mustChangePassword;

    private Session() {
    }

    /** Saves the account that just signed in. */
    static void start(int id, String name, String accountRole, String type, String displayName) {
        start(id, name, accountRole, type, displayName, false);
    }

    /** Saves the account and its forced password-change state. */
    static void start(int id, String name, String accountRole, String type, String displayName,
                      boolean mustChange) {
        userId = id;
        username = name;
        role = accountRole == null ? "USER" : accountRole.toUpperCase();
        userType = type == null ? null : type.toUpperCase();
        fullName = displayName == null || displayName.isBlank() ? name : displayName;
        mustChangePassword = mustChange;
    }

    /** Clears the signed-in account. */
    static void clear() {
        userId = 0;
        username = null;
        role = null;
        userType = null;
        fullName = null;
        mustChangePassword = false;
    }

    /** Returns the current account id. */
    static int userId() {
        return userId;
    }

    /** Returns the current username. */
    static String username() {
        return username;
    }

    /** Returns the current account role. */
    static String role() {
        return role;
    }

    /** Returns the current account type. */
    static String userType() {
        return userType;
    }

    /** Returns the current display name. */
    static String fullName() {
        return fullName;
    }

    /** Returns whether the user must change a temporary password. */
    static boolean mustChangePassword() {
        return mustChangePassword;
    }

    /** Clears the forced password-change state. */
    static void passwordChanged() {
        mustChangePassword = false;
    }

    /** Checks whether the signed-in account has the requested role. */
    static boolean hasRole(String expected) {
        return role != null && role.equalsIgnoreCase(expected);
    }

    /** Checks whether the signed-in account is an NGO or donor. */
    static boolean hasUserType(String expected) {
        return hasRole("USER") && userType != null && userType.equalsIgnoreCase(expected);
    }

    /** Closes windows that were opened during the signed-in session. */
    static void closeOpenFrames() {
        for (Window window : Window.getWindows()) {
            if (window.isDisplayable() && !(window instanceof LoginFrame)) {
                window.dispose();
            }
        }
    }
}
