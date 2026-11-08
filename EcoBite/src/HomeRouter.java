/** Opens the home screen that belongs to the current account. */
final class HomeRouter {
    private HomeRouter() {
    }

    /** Opens the admin, NGO, or donor dashboard. */
    static void open() {
        Access.requireReady();
        if (Session.hasRole("ADMIN")) {
            new DashboardFrame(Session.username()).setVisible(true);
        } else if (Session.hasRole("USER")) {
            Access.requireUser();
            new UserDashboardFrame().setVisible(true);
        } else {
            Session.clear();
            throw new IllegalStateException("This account has no supported user type.");
        }
    }
}
