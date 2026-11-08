/** Checks the current user's role before protected screens and actions run. */
final class Access {
    private Access() {
    }

    /** Requires any signed-in account. */
    static void requireLogin() {
        if (Session.userId() <= 0) {
            throw new SecurityException("Please sign in first.");
        }
    }

    /** Requires a signed-in account that has changed any temporary password. */
    static void requireReady() {
        requireLogin();
        if (Session.mustChangePassword()) {
            throw new SecurityException("Change your temporary password before continuing.");
        }
    }

    /** Requires an administrator account. */
    static void requireAdmin() {
        requireReady();
        if (!Session.hasRole("ADMIN")) {
            throw new SecurityException("Administrator access is required.");
        }
    }

    /** Requires an NGO account. */
    static void requireNgo() {
        requireReady();
        if (!Session.hasUserType("NGO")) {
            throw new SecurityException("NGO account access is required.");
        }
    }

    /** Requires a signed-in NGO or donor account. */
    static void requireUser() {
        requireReady();
        if (!Session.hasRole("USER")
                || !(Session.hasUserType("NGO") || Session.hasUserType("DONOR"))) {
            throw new SecurityException("User account access is required.");
        }
    }

    /** Requires a donor account. */
    static void requireDonor() {
        requireReady();
        if (!Session.hasUserType("DONOR")) {
            throw new SecurityException("Donor account access is required.");
        }
    }
}
