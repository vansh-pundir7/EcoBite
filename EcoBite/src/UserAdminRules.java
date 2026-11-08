import java.security.SecureRandom;

/** Checks administrator protections before a user role or status change. */
final class UserAdminRules {
    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final String LETTERS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private UserAdminRules() {
    }

    /** Blocks self-deactivation and removal of the final active administrator. */
    static void requireCanDeactivate(int currentId, int targetId, String targetRole,
                                     boolean targetActive, int activeAdmins) {
        if (targetActive && currentId == targetId) {
            throw new IllegalStateException("You cannot deactivate your own account.");
        }
        if (targetActive && "ADMIN".equalsIgnoreCase(targetRole) && activeAdmins <= 1) {
            throw new IllegalStateException("The last active administrator cannot be deactivated.");
        }
    }

    /** Blocks self-demotion and demotion of the final active administrator. */
    static void requireCanChangeRole(int currentId, int targetId, String targetRole,
                                     boolean targetActive, int activeAdmins) {
        if (!"ADMIN".equalsIgnoreCase(targetRole)) {
            return;
        }
        if (currentId == targetId) {
            throw new IllegalStateException("You cannot demote your own account.");
        }
        if (targetActive && activeAdmins <= 1) {
            throw new IllegalStateException("The last active administrator cannot be demoted.");
        }
    }

    /** Creates a random ten-character temporary password. */
    static String temporaryPassword() {
        char[] value = new char[10];
        value[0] = LETTERS.charAt(RANDOM.nextInt(LETTERS.length()));
        value[1] = DIGITS.charAt(RANDOM.nextInt(DIGITS.length()));
        for (int i = 2; i < value.length; i++) {
            value[i] = PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length()));
        }
        for (int i = value.length - 1; i > 0; i--) {
            int other = RANDOM.nextInt(i + 1);
            char current = value[i];
            value[i] = value[other];
            value[other] = current;
        }
        return new String(value);
    }
}
