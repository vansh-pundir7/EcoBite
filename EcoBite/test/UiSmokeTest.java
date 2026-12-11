import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.PreparedStatement;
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
                    AbstractButton ngoTab = findButton(switchableLogin, "♧  NGO Login");
                    check(ngoTab != null, "login page has a selectable NGO tab");
                    ngoTab.doClick();
                    check(hasVisibleText(switchableLogin, "NGO Sign In")
                                    && hasVisibleText(switchableLogin, "Create account"),
                            "selecting NGO tab updates the sign-in form");
                    AbstractButton donorTab = findButton(switchableLogin, "♧  Donor Login");
                    check(donorTab != null, "login page has a selectable donor tab");
                    donorTab.doClick();
                    check(hasVisibleText(switchableLogin, "Donor Sign In"),
                            "selecting donor tab updates the sign-in form");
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
                    LoginFrame ngoLogin = new LoginFrame("NGO");
                    check(hasVisibleText(ngoLogin, "NGO Sign In")
                                    && hasVisibleText(ngoLogin, "Create account")
                                    && hasVisibleText(ngoLogin,
                                    "Forgot password? Contact the admin"),
                            "NGO sign-in displays account links");
                    showAndDispose(ngoLogin);
                    LoginFrame donorLogin = new LoginFrame("DONOR");
                    check(hasVisibleText(donorLogin, "Donor Sign In")
                                    && hasVisibleText(donorLogin, "Create account"),
                            "donor sign-in displays account links");
                    showAndDispose(donorLogin);
                    LoginFrame returnedLogin = new LoginFrame();
                    check(hasVisibleText(returnedLogin, "Donor Sign In"),
                            "login returns to the last selected tab");
                    check("DONOR".equals(LoginFrame.lastUsedTab()),
                            "selected donor tab is retained for logout");
                    showAndDispose(returnedLogin);
                    showAndDispose(new SignupFrame());
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    checkDenied(() -> new UserDashboardFrame(), "admin cannot open user dashboard");
                    DashboardFrame adminDashboard = new DashboardFrame("admin");
                    check(hasScrollablePage(adminDashboard),
                            "admin dashboard content and navigation can scroll");
                    check(hasExactText(adminDashboard, "Marketplace Earnings")
                                    && hasVisibleTextContaining(adminDashboard, "Demo payments")
                                    && hasVisibleTextContaining(adminDashboard, "Pending commission"),
                            "admin dashboard displays a demo marketplace earnings card");
                    check(!hasAnyText(adminDashboard, "Switch to User", "View as User",
                                    "User Dashboard"),
                            "admin dashboard has no user-switch action");
                    for (String item : new String[]{"Add Food", "Available Food", "Animal Food",
                            "Requests", "History", "Manage Users", "Reports", "Activity Log",
                            "Marketplace",
                            "Log Out"}) {
                        check(hasAnyText(adminDashboard, item), "admin menu includes " + item);
                    }
                    JFrame adminMarketplace = marketplaceFrame("AdminMarketplaceFrame");
                    checkTabs(adminMarketplace, "Earnings", "Commission",
                            "Deals Ledger", "Deal Monitor");
                    check(hasExactText(adminMarketplace, "EXPORT CSV")
                                    && hasExactText(adminMarketplace, "FORCE EXPIRE"),
                            "admin marketplace provides ledger export and deal monitoring");
                    check(hasExactText(adminMarketplace, "EXPORT EARNINGS CSV")
                                    && hasExactText(adminMarketplace, "30-day admin earnings")
                                    && hasExactText(adminMarketplace, "Top NGOs by spend")
                                    && hasExactText(adminMarketplace, "Top donors by earnings")
                                    && hasExactText(adminMarketplace, "Average commission rate")
                                    && hasExactText(adminMarketplace, "Current commission rate"),
                            "admin marketplace displays the earnings summary and chart");
                    check(hasTableColumn(adminMarketplace, "Paid date")
                                    && hasVisibleTextContaining(adminMarketplace, "Reconciliation"),
                            "admin marketplace displays a paid-date ledger and reconciliation");
                    checkNoText(adminMarketplace, "MAKE OFFER", "ACCEPT OFFER", "COUNTER",
                            "PAY NOW", "CONFIRM OFFLINE PAYMENT");
                    checkMarketplaceGuard("NgoMarketplaceFrame");
                    checkMarketplaceGuard("DonorMarketplaceFrame");
                    List<JFrame> adminFrames = List.of(
                            adminDashboard, new AddFoodFrame(), new FoodListFrame(),
                            new AnimalFoodFrame(), new RequestsFrame(), new HistoryFrame(),
                            new UserManagementFrame(), new ReportsFrame(), new ActivityLogFrame(),
                            adminMarketplace, new NotificationsFrame(), new ProfileFrame(),
                            new ChangePasswordFrame(false), new HelpFrame());
                    showAndDispose(adminFrames);

                    Session.start(ngoId, USER_PREFIX + "n", "USER", "NGO", "UI Test NGO");
                    checkDenied(() -> new DashboardFrame("admin"),
                            "NGO cannot open admin dashboard");
                    UserDashboardFrame ngoDashboard = new UserDashboardFrame();
                    check(hasScrollablePage(ngoDashboard),
                            "NGO dashboard content and navigation can scroll");
                    checkUserDashboard(ngoDashboard, true);
                    check(hasVisibleText(ngoDashboard, "Available Food Inventory"),
                            "NGO dashboard displays shared available food");
                    check(hasVisibleTextContaining(ngoDashboard, "Offers:")
                                    && hasVisibleTextContaining(ngoDashboard, "Unread:"),
                            "NGO marketplace card shows live offer and unread counts");
                    check(hasExactText(ngoDashboard, "ALL")
                                    && hasExactText(ngoDashboard, "HUMAN")
                                    && hasExactText(ngoDashboard, "ANIMAL"),
                            "shared NGO inventory can filter all, human, and animal food");
                    check(hasExactText(ngoDashboard, "Marketplace"),
                            "NGO dashboard links to marketplace");
                    NgoAvailableFoodFrame ngoFood = new NgoAvailableFoodFrame();
                    check(hasExactText(ngoFood, "BARGAIN IN MARKETPLACE"),
                            "NGO food screen provides a direct path to bargaining");
                    check(hasTableColumn(ngoFood, "Type")
                                    && hasExactText(ngoFood, "Type")
                                    && hasExactText(ngoFood, "BUY SELECTED FOOD"),
                            "NGO available-food screen shows animal-food listings");
                    JFrame ngoMarketplace = marketplaceFrame("NgoMarketplaceFrame");
                    checkTabs(ngoMarketplace, "Browse Listings", "My Bargains",
                            "Checkout", "My Purchases");
                    check(hasExactText(ngoMarketplace, "MAKE OFFER")
                                    && hasExactText(ngoMarketplace, "BUY NOW")
                                    && hasExactText(ngoMarketplace, "CANCEL DEAL")
                                    && hasExactText(ngoMarketplace, "PAY OFFLINE")
                                    && hasExactText(ngoMarketplace, "EXPORT PURCHASES CSV")
                                    && hasExactText(ngoMarketplace, "Show closed")
                                    && hasTableColumn(ngoMarketplace, "Asking/KG")
                                    && hasTableColumn(ngoMarketplace, "Offer/KG"),
                            "NGO marketplace exposes offer, cancellation, checkout, and purchase actions");
                    checkNoText(ngoMarketplace, "CONFIRM OFFLINE PAYMENT",
                            "EXPORT PROCEEDS CSV", "Admin Earnings");
                    checkMarketplaceGuard("AdminMarketplaceFrame");
                    checkMarketplaceGuard("DonorMarketplaceFrame");
                    List<JFrame> ngoFrames = List.of(
                            ngoDashboard, new NgoDashboardFrame(), ngoFood, ngoMarketplace,
                            new NgoRequestsFrame(), new NgoHistoryFrame(),
                            new NotificationsFrame(), new ProfileFrame(),
                            new ChangePasswordFrame(false), new HelpFrame());
                    showAndDispose(ngoFrames);

                    Session.start(donorId, USER_PREFIX + "d", "USER", "DONOR", "UI Test Donor");
                    UserDashboardFrame donorDashboard = new UserDashboardFrame();
                    check(hasScrollablePage(donorDashboard),
                            "donor dashboard content and navigation can scroll");
                    checkUserDashboard(donorDashboard, false);
                    check(hasVisibleText(donorDashboard, "Available Food Inventory"),
                            "donor dashboard displays shared available food");
                    check(hasVisibleTextContaining(donorDashboard, "Offers:")
                                    && hasVisibleTextContaining(donorDashboard, "Unread:"),
                            "donor marketplace card shows live offer and unread counts");
                    check(hasExactText(donorDashboard, "ALL")
                                    && hasExactText(donorDashboard, "HUMAN")
                                    && hasExactText(donorDashboard, "ANIMAL"),
                            "shared donor inventory can filter all, human, and animal food");
                    DonorDashboardFrame donorSummary = new DonorDashboardFrame();
                    check(hasVisibleText(donorSummary, "Available Food Inventory"),
                            "donor summary displays shared available food");
                    AddFoodFrame donorAddFood = new AddFoodFrame();
                    check(hasVisibleText(donorAddFood, "ANIMAL FOOD"),
                            "donor can select animal food donations");
                    check(hasVisibleText(donorAddFood, "Price per KG (INR):"),
                            "donor can set a listing price");
                    check(hasExactText(donorDashboard, "Marketplace & Sales"),
                            "donor dashboard links to marketplace and sales");
                    JFrame donorMarketplace = marketplaceFrame("DonorMarketplaceFrame");
                    checkTabs(donorMarketplace, "My Listings", "Incoming Offers",
                            "Payments to Confirm", "Sales & Proceeds");
                    check(hasExactText(donorMarketplace, "SET / CHANGE PRICE")
                                    && hasExactText(donorMarketplace, "SET FREE")
                                    && hasExactText(donorMarketplace, "WITHDRAW LISTING")
                                    && hasExactText(donorMarketplace, "WITHDRAW DEAL")
                                    && hasExactText(donorMarketplace, "CONFIRM OFFLINE PAYMENT")
                                    && hasExactText(donorMarketplace, "EXPORT PROCEEDS CSV")
                                    && hasExactText(donorMarketplace, "Show closed")
                                    && hasTableColumn(donorMarketplace, "Asking/KG")
                                    && hasTableColumn(donorMarketplace, "Offer/KG"),
                            "donor marketplace exposes listing, payment, and proceeds actions");
                    checkNoText(donorMarketplace, "MAKE OFFER", "PAY NOW",
                            "BROWSE LISTINGS", "EXPORT PURCHASES CSV");
                    checkMarketplaceGuard("AdminMarketplaceFrame");
                    checkMarketplaceGuard("NgoMarketplaceFrame");
                    List<JFrame> donorFrames = List.of(
                            donorDashboard, donorSummary, donorAddFood,
                            donorMarketplace,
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

    private static JFrame marketplaceFrame(String className) {
        try {
            return (JFrame) Class.forName(className).getDeclaredConstructor().newInstance();
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Marketplace screen failed: " + className, cause);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("FAIL: missing role-specific screen " + className, ex);
        }
    }

    private static void checkMarketplaceGuard(String className) {
        try {
            marketplaceFrame(className);
        } catch (SecurityException ex) {
            return;
        }
        throw new IllegalStateException("FAIL: role guard allowed " + className);
    }

    private static void checkTabs(JFrame frame, String... expected) {
        JTabbedPane tabs = findTabbedPane(frame);
        check(tabs != null, frame.getClass().getSimpleName() + " has its role tabs");
        for (String title : expected) {
            boolean found = false;
            for (int index = 0; index < tabs.getTabCount(); index++) {
                found |= title.equals(tabs.getTitleAt(index));
            }
            check(found, frame.getClass().getSimpleName() + " has tab " + title);
        }
    }

    private static JTabbedPane findTabbedPane(Container container) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTabbedPane tabs) {
                return tabs;
            }
            if (component instanceof Container child) {
                JTabbedPane found = findTabbedPane(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean hasTableColumn(Container container, String expected) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTable table) {
                for (int index = 0; index < table.getColumnCount(); index++) {
                    if (expected.equalsIgnoreCase(table.getColumnName(index))) {
                        return true;
                    }
                }
            }
            if (component instanceof Container child && hasTableColumn(child, expected)) {
                return true;
            }
        }
        return false;
    }

    private static void checkNoText(Container container, String... forbidden) {
        for (String text : forbidden) {
            check(!hasExactText(container, text),
                    container.getClass().getSimpleName() + " hides " + text);
        }
    }

    private static boolean hasScrollablePage(JFrame frame) {
        if (!(frame.getContentPane().getLayout() instanceof java.awt.BorderLayout layout)) {
            return false;
        }
        Component center = layout.getLayoutComponent(java.awt.BorderLayout.CENTER);
        return center instanceof JScrollPane scroll
                && scroll.getVerticalScrollBarPolicy()
                == ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED;
    }

    /** Checks that the user dashboard contains no admin-only menu labels. */
    private static void checkUserDashboard(UserDashboardFrame frame, boolean ngo) {
        for (String forbidden : new String[]{
                "Animal Food", "Manage Users", "Reports", "Activity Log", "Requests"}) {
            check(!hasExactText(frame, forbidden),
                    "user dashboard hides " + forbidden);
        }
        for (String item : new String[]{"History", "Profile", "Change Password", "Help", "Logout"}) {
            check(hasExactText(frame, item), "user menu includes " + item);
        }
        check(hasVisibleTextContaining(frame, "Notifications"),
                "user dashboard has a single notifications action");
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

    private static boolean hasVisibleTextContaining(Container container, String expected) {
        for (Component component : container.getComponents()) {
            if (component instanceof AbstractButton button && button.isVisible()
                    && button.getText().contains(expected)) {
                return true;
            }
            if (component instanceof JLabel label && label.isVisible()
                    && label.getText().contains(expected)) {
                return true;
            }
            if (component instanceof Container child
                    && hasVisibleTextContaining(child, expected)) {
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
