import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Creates and closes each role screen to catch constructor and SQL errors. */
public class UiSmokeTest {
    private static final String USER_PREFIX =
            "ui" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    /** Runs the frame checks on Swing's event thread. */
    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("SKIP: No display is available for Swing UI smoke tests.");
            return;
        }
        SchemaUpdater.update();
        PasswordHasher.ensureDefaultAdmin();
        int adminId = findUserId("admin");
        int ngoId = AccountService.register("UI Test NGO", USER_PREFIX + "n",
                "UI Test NGO Org", "9876543210", USER_PREFIX + "n@example.com",
                "NGO", "UiTestPass123");
        int donorId = AccountService.register("UI Test Donor", USER_PREFIX + "d",
                "UI Test Donor Org", "9876543211", USER_PREFIX + "d@example.com",
                "DONOR", "UiTestPass123");
        Throwable[] failure = new Throwable[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    LoginFrame switchableLogin = new LoginFrame("ADMIN");
                    AbstractButton userTab = findButton(switchableLogin, "♧  User Login");
                    check(userTab != null, "login page has a selectable user tab");
                    userTab.doClick();
                    check(hasVisibleText(switchableLogin, "User Sign In")
                                    && hasVisibleText(switchableLogin, "Create account"),
                            "selecting user tab updates the sign-in form");
                    AbstractButton adminTab = findButton(switchableLogin, "♙  Admin Login");
                    check(adminTab != null, "login page has a selectable admin tab");
                    adminTab.doClick();
                    check(hasVisibleText(switchableLogin, "Admin Sign In")
                                    && !hasVisibleText(switchableLogin, "Create account"),
                            "selecting admin tab hides user links");
                    showAndDispose(switchableLogin);

                    LoginFrame adminLogin = new LoginFrame("ADMIN");
                    check(hasVisibleText(adminLogin, "Admin Sign In")
                                    && !hasVisibleText(adminLogin, "Create account"),
                            "admin sign-in title and signup visibility");
                    showAndDispose(adminLogin);
                    LoginFrame userLogin = new LoginFrame("USER");
                    check(hasVisibleText(userLogin, "User Sign In")
                                    && hasVisibleText(userLogin, "Create account")
                                    && hasVisibleText(userLogin,
                                    "Forgot password? Contact the admin"),
                            "user sign-in displays account links");
                    showAndDispose(userLogin);
                    LoginFrame returnedLogin = new LoginFrame();
                    check(hasVisibleText(returnedLogin, "User Sign In"),
                            "login returns to the last selected tab");
                    check("USER".equals(LoginFrame.lastUsedTab()),
                            "selected user tab is retained for logout");
                    showAndDispose(returnedLogin);
                    showAndDispose(new SignupFrame());
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    checkDenied(() -> new UserDashboardFrame(), "admin cannot open user dashboard");
                    DashboardFrame adminDashboard = new DashboardFrame("admin");
                    check(!hasAnyText(adminDashboard, "Switch to User", "View as User",
                                    "User Dashboard"),
                            "admin dashboard has no user-switch action");
                    for (String item : new String[]{"Add Food", "Available Food", "Animal Food",
                            "Requests", "History", "Manage Users", "Reports", "Activity Log",
                            "Log Out"}) {
                        check(hasAnyText(adminDashboard, item), "admin menu includes " + item);
                    }
                    List<JFrame> adminFrames = List.of(
                            adminDashboard, new AddFoodFrame(), new FoodListFrame(),
                            new AnimalFoodFrame(), new RequestsFrame(), new HistoryFrame(),
                            new UserManagementFrame(), new ReportsFrame(), new ActivityLogFrame(),
                            new NotificationsFrame(), new ProfileFrame(),
                            new ChangePasswordFrame(false), new HelpFrame());
                    showAndDispose(adminFrames);

                    Session.start(ngoId, USER_PREFIX + "n", "USER", "NGO", "UI Test NGO");
                    checkDenied(() -> new DashboardFrame("admin"),
                            "NGO cannot open admin dashboard");
                    UserDashboardFrame ngoDashboard = new UserDashboardFrame();
                    checkUserDashboard(ngoDashboard, true);
                    List<JFrame> ngoFrames = List.of(
                            ngoDashboard, new NgoDashboardFrame(), new NgoAvailableFoodFrame(),
                            new NgoRequestsFrame(), new NgoHistoryFrame(),
                            new NotificationsFrame(), new ProfileFrame(),
                            new ChangePasswordFrame(false), new HelpFrame());
                    showAndDispose(ngoFrames);

                    Session.start(donorId, USER_PREFIX + "d", "USER", "DONOR", "UI Test Donor");
                    UserDashboardFrame donorDashboard = new UserDashboardFrame();
                    checkUserDashboard(donorDashboard, false);
                    List<JFrame> donorFrames = List.of(
                            donorDashboard, new DonorDashboardFrame(), new AddFoodFrame(),
                            new MyDonationsFrame(false), new MyDonationsFrame(true),
                            new NotificationsFrame(), new ProfileFrame(),
                            new ChangePasswordFrame(false), new HelpFrame());
                    showAndDispose(donorFrames);

                    Session.start(donorId, USER_PREFIX + "d", "USER", "DONOR",
                            "UI Test Donor", true);
                    showAndDispose(new ChangePasswordFrame(true));
                } catch (Throwable ex) {
                    failure[0] = ex;
                } finally {
                    Session.closeOpenFrames();
                    Session.clear();
                }
            });
            if (failure[0] != null) {
                throw new IllegalStateException("A UI frame failed during construction.", failure[0]);
            }
            System.out.println("PASS: Login tabs, admin and user dashboards, role menus, and all role frames");
        } finally {
            cleanTestAccounts();
        }
    }

    /** Shows and closes each frame to run its normal startup lifecycle. */
    private static void showAndDispose(List<JFrame> frames) {
        for (JFrame frame : frames) {
            showAndDispose(frame);
        }
    }

    /** Shows and closes one frame on the event thread. */
    private static void showAndDispose(JFrame frame) {
        frame.setVisible(true);
        frame.dispose();
    }

    /** Checks that the user dashboard contains no admin-only menu labels. */
    private static void checkUserDashboard(UserDashboardFrame frame, boolean ngo) {
        for (String forbidden : new String[]{
                "Animal Food", "Manage Users", "Reports", "Activity Log", "Requests"}) {
            check(!hasExactText(frame, forbidden),
                    "user dashboard hides " + forbidden);
        }
        for (String item : new String[]{"History", "Notifications",
                "Profile", "Change Password", "Help", "Logout"}) {
            check(hasExactText(frame, item), "user menu includes " + item);
        }
        if (ngo) {
            check(hasExactText(frame, "Available Food") && hasExactText(frame, "My Requests"),
                    "NGO menu includes food and request actions");
        } else {
            check(hasExactText(frame, "Add Food") && hasExactText(frame, "My Donations"),
                    "donor menu includes donation actions");
        }
    }

    /** Checks one exact visible label anywhere in a frame. */
    private static boolean hasVisibleText(Container container, String expected) {
        for (Component component : container.getComponents()) {
            if (component instanceof AbstractButton button && button.isVisible()
                    && expected.equals(button.getText())) {
                return true;
            }
            if (component instanceof JLabel label && label.isVisible()
                    && expected.equals(label.getText())) {
                return true;
            }
            if (component instanceof Container child && hasVisibleText(child, expected)) {
                return true;
            }
        }
        return false;
    }

    /** Finds the first button with the requested text. */
    private static AbstractButton findButton(Container container, String expected) {
        for (Component component : container.getComponents()) {
            if (component instanceof AbstractButton button
                    && expected.equals(button.getText())) {
                return button;
            }
            if (component instanceof Container child) {
                AbstractButton nested = findButton(child, expected);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    /** Checks one exact label in a frame. */
    private static boolean hasExactText(Container container, String expected) {
        for (Component component : container.getComponents()) {
            if (component instanceof AbstractButton button
                    && expected.equalsIgnoreCase(button.getText())) {
                return true;
            }
            if (component instanceof JLabel label && expected.equalsIgnoreCase(label.getText())) {
                return true;
            }
            if (component instanceof Container child && hasExactText(child, expected)) {
                return true;
            }
        }
        return false;
    }

    /** Checks that no label matches any of the supplied actions. */
    private static boolean hasAnyText(Container container, String... expected) {
        for (String text : expected) {
            if (hasExactText(container, text)) {
                return true;
            }
        }
        return false;
    }

    /** Fails if a protected frame can be constructed for the wrong role. */
    private static void checkDenied(Runnable constructor, String description) {
        try {
            constructor.run();
        } catch (SecurityException ex) {
            return;
        }
        throw new IllegalStateException("FAIL: " + description);
    }

    /** Fails the UI test when one role or menu assertion is false. */
    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new IllegalStateException("FAIL: " + description);
        }
    }

    /** Finds the id for one account. */
    private static int findUserId(String username) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id FROM users WHERE username=?")) {
            statement.setString(1, username);
            try (java.sql.ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Account was not found.");
                }
                return result.getInt(1);
            }
        }
    }

    /** Removes only users created for this UI smoke test. */
    private static void cleanTestAccounts() throws Exception {
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                for (String table : new String[]{"notifications", "activity_log"}) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM " + table + " WHERE user_id IN "
                                    + "(SELECT id FROM users WHERE username LIKE ?)")) {
                        statement.setString(1, USER_PREFIX + "%");
                        statement.executeUpdate();
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM users WHERE username LIKE ?")) {
                    statement.setString(1, USER_PREFIX + "%");
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
