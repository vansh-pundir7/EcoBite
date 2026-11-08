import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

/** Runs database-backed checks without opening Swing windows. */
public class SmokeTest {

    private static final String PREFIX = "Smoke-" + UUID.randomUUID().toString().substring(0, 8);
    private static final String TEST_USERS = "test" + UUID.randomUUID().toString().substring(0, 8);

    /** Runs the core workflow checks and cleans up test rows. */
    public static void main(String[] args) throws Exception {
        boolean connected = false;
        try {
            SchemaUpdater.update();
            SchemaUpdater.update();
            PasswordHasher.ensureDefaultAdmin();
            try (Connection connection = DB.get()) {
                connected = true;
                pass("MySQL connection and default account");
                checkSchema(connection);
                checkValidators();
                checkPasswords(connection);
                runWorkflows(connection);
                checkMultiRoleWorkflows();
            }
            pass("Smoke test completed");
        } finally {
            if (connected) {
                cleanRows();
            }
        }
    }

    /** Checks signup, role access, scoped workflows, notices, reports, and account controls. */
    private static void checkMultiRoleWorkflows() throws Exception {
                check(Validator.fullName("Test NGO") == null, "full name accepted");
                check(Validator.fullName("A") != null, "short name rejected");
                check(Validator.username(TEST_USERS + "-bad") != null, "username punctuation rejected");
                check(Validator.password("short") != null
                        && Validator.password("password1") == null, "password policy");

                String ngoName = TEST_USERS + "n";
                String secondNgoName = TEST_USERS + "m";
                String donorName = TEST_USERS + "d";
                String secondDonorName = TEST_USERS + "e";
                String validPassword = "NgoPass123";
                int ngoId = AccountService.register("Smoke NGO", ngoName, "Smoke NGO One",
                        "9876543210", ngoName + "@example.com", "NGO", validPassword);
                int secondNgoId = AccountService.register("Other NGO", secondNgoName, "Smoke NGO Two",
                        "9876543211", secondNgoName + "@example.com", "NGO", validPassword);
                int donorId = AccountService.register("Smoke Donor", donorName, "Smoke Donor One",
                        "9876543212", donorName + "@example.com", "DONOR", validPassword);
                int secondDonorId = AccountService.register("Other Donor", secondDonorName,
                        "Smoke Donor Two", "9876543213", secondDonorName + "@example.com",
                        "DONOR", validPassword);
                check(throwsIllegalArgument(() -> AccountService.register("Duplicate User",
                        ngoName.toUpperCase(), "Duplicate Org", "9876543299",
                        "duplicate@example.com", "NGO", validPassword)),
                        "duplicate username rejected case-insensitively");
                check(throwsIllegalArgument(() -> AccountService.register("Bad User", TEST_USERS + "x",
                        "Org", "9876543214", "bad@example.com", "ADMIN", validPassword)),
                        "signup cannot create an administrator");

                AuthService.Result adminOnUserTab = AuthService.authenticate(
                        "admin", "admin123", "USER");
                AuthService.Result ngoOnAdminTab = AuthService.authenticate(
                        ngoName, validPassword, "ADMIN");
                AuthService.Result donorOnAdminTab = AuthService.authenticate(
                        donorName, validPassword, "ADMIN");
                check("WRONG_TAB".equals(adminOnUserTab.state)
                                && "ADMIN".equals(adminOnUserTab.role),
                        "admin credentials rejected on the user tab");
                check("WRONG_TAB".equals(ngoOnAdminTab.state)
                                && "USER".equals(ngoOnAdminTab.role),
                        "NGO credentials rejected on the admin tab");
                check("WRONG_TAB".equals(donorOnAdminTab.state)
                                && "USER".equals(donorOnAdminTab.role),
                        "donor credentials rejected on the admin tab");
                check(LoginLockout.remaining("admin", System.currentTimeMillis()) == 0
                                && LoginLockout.remaining(ngoName, System.currentTimeMillis()) == 0
                                && LoginLockout.remaining(donorName, System.currentTimeMillis()) == 0,
                        "valid credentials on the wrong tab do not count as bad passwords");

                AuthService.Result adminLogin = AuthService.authenticate("admin", "admin123", "ADMIN");
                AuthService.Result ngoLogin = AuthService.authenticate(ngoName, validPassword, "USER");
                AuthService.Result donorLogin = AuthService.authenticate(donorName, validPassword, "USER");
                check(adminLogin.success && "ADMIN".equals(adminLogin.role), "admin login role");
                check(ngoLogin.success && "NGO".equals(ngoLogin.userType), "NGO login role");
                check(donorLogin.success && "DONOR".equals(donorLogin.userType), "donor login role");
                check(throwsSecurity(() -> {
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    Access.requireAdmin();
                }), "NGO cannot pass admin guard");
                Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                Access.requireNgo();
                Access.requireUser();
                check(throwsSecurity(Access::requireAdmin), "user cannot pass admin guard");
                check(throwsSecurity(Access::requireDonor), "NGO cannot pass donor guard");
                Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                Access.requireDonor();
                Access.requireUser();
                check(throwsSecurity(Access::requireNgo), "donor cannot pass NGO guard");
                Session.start(adminLogin.userId, "admin", "ADMIN", null, "EcoBite Administrator");
                check(throwsSecurity(Access::requireUser), "admin cannot pass user guard");

                String inactiveName = secondNgoName;
                setActive(secondNgoId, false);
                check("INACTIVE".equals(AuthService.authenticate(inactiveName, validPassword).state),
                        "inactive account blocked");
                setActive(secondNgoId, true);

                for (int attempt = 1; attempt <= 5; attempt++) {
                    AuthService.Result failed = AuthService.authenticate(ngoName, "WrongPass123");
                    check(attempt < 5 ? "INVALID".equals(failed.state) : "LOCKED".equals(failed.state),
                            "five-failure login lockout " + attempt);
                }
                check(LoginLockout.remaining(ngoName, System.currentTimeMillis()) > 0,
                        "username lockout active");
                check("LOCKED".equals(AuthService.authenticate(ngoName, validPassword).state),
                        "locked username cannot sign in");
                LoginLockout.succeeded(ngoName);

                int adminId = findUserId("admin");
                int approveBefore = activityCount(adminId, "APPROVE");
                int rejectBefore = activityCount(adminId, "REJECT");
                int shelterBefore = activityCount(adminId, "ASSIGN_SHELTER");
                int discardBefore = activityCount(adminId, "DISCARD");
                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                Access.requireAdmin();
                check(throwsSecurity(Access::requireNgo), "admin is not treated as an NGO");
                check(throwsIllegalState(() -> UserAdminRules.requireCanDeactivate(
                                adminId, adminId, "ADMIN", true, 1)),
                        "administrator cannot deactivate self");
                check(throwsIllegalState(() -> UserAdminRules.requireCanDeactivate(
                                adminId, 999999, "ADMIN", true, 1)),
                        "last active administrator cannot be deactivated");
                check(throwsIllegalState(() -> UserAdminRules.requireCanChangeRole(
                                adminId, adminId, "ADMIN", true, 2)),
                        "administrator cannot demote self");
                check(throwsIllegalState(() -> UserAdminRules.requireCanChangeRole(
                                adminId, 999999, "ADMIN", true, 1)),
                        "last active administrator cannot be demoted");
                String temporary = UserAdminService.resetPassword(secondDonorId, secondDonorName);
                check(temporary.length() == 10 && Validator.password(temporary) == null,
                        "administrator reset password policy");
                AuthService.Result temporaryLogin = AuthService.authenticate(secondDonorName, temporary);
                check(temporaryLogin.success && temporaryLogin.mustChangePassword,
                        "temporary password requires change");
                Session.start(secondDonorId, secondDonorName, temporaryLogin.role,
                        temporaryLogin.userType, temporaryLogin.fullName, true);
                check(throwsSecurity(Access::requireReady), "forced password blocks other screens");
                PasswordService.change(secondDonorId, temporary, "ChangedPass123", "ChangedPass123");
                AuthService.Result changedLogin = AuthService.authenticate(secondDonorName, "ChangedPass123");
                check(changedLogin.success && !changedLogin.mustChangePassword,
                        "forced password change clears flag");
                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");

                Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                ReportService.Snapshot before = ReportService.load(java.time.LocalDate.now(),
                        java.time.LocalDate.now());
                int foodA = FoodService.add(PREFIX + "-multi-a", "7", "HUMAN", "24");
                int foodB = FoodService.add(PREFIX + "-multi-b", "3", "HUMAN", "24");
                int foodC = FoodService.add(PREFIX + "-multi-c", "2", "HUMAN", "24");
                Session.start(secondDonorId, secondDonorName, "USER", "DONOR", "Other Donor");
                int foodD = FoodService.add(PREFIX + "-multi-d", "1", "HUMAN", "24");
                int foodF = FoodService.add(PREFIX + "-multi-f", "5", "HUMAN", "24");
                check(foodOwner(foodA) == donorId && foodOwner(foodB) == donorId
                                && foodOwner(foodD) == secondDonorId,
                        "donor food is linked to its owner");
                check(countFoodByOwner(donorId) == 3 && countFoodByOwner(secondDonorId) == 2,
                        "donors see only their own food");

                Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                int requestA = createRequest(foodA, ngoId, "Smoke NGO", "Smoke NGO One");
                Session.start(secondNgoId, secondNgoName, "USER", "NGO", "Other NGO");
                int requestB = createRequest(foodC, secondNgoId, "Other NGO", "Smoke NGO Two");
                Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                int requestD = createRequest(foodD, ngoId, "Smoke NGO", "Smoke NGO One");
                check(countRequestsByOwner(ngoId) == 2 && countRequestsByOwner(secondNgoId) == 1,
                        "NGOs see only their own requests");
                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                decideRequest(requestA, "COMPLETED", null);
                decideRequest(requestB, "REJECTED", "Food condition did not meet our requirements.");
                check("Food condition did not meet our requirements.".equals(requestNote(requestB)),
                        "rejection reason saved");
                Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                cancelRequest(requestD, ngoId);
                check("CANCELLED".equals(requestStatus(requestD))
                                && "AVAILABLE".equals(foodStatusById(foodD)),
                        "NGO cancels pending request and restores food");

                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                int animal = FoodService.add(PREFIX + "-multi-shelter", "4", "ANIMAL", "24");
                assignShelter(animal, "Smoke Shelter");
                discardFood(foodF);
                check(notificationCount(ngoId, "approved") == 1, "NGO approval notification");
                check(notificationCount(secondNgoId, "rejected") == 1, "NGO rejection notification");
                check(notificationCount(donorId, "taken") == 1, "donor approval notification");
                check(notificationCount(secondDonorId, "discarded") == 1, "donor discard notification");
                check("COMPLETED".equals(requestStatus(requestA))
                                && "REJECTED".equals(requestStatus(requestB)),
                        "NGO sees completed and rejected request states");

                ReportService.Snapshot after = ReportService.load(java.time.LocalDate.now(),
                        java.time.LocalDate.now());
                check(closeTo(after.added - before.added, 22), "report total food added");
                check(closeTo(after.delivered - before.delivered, 7), "report NGO delivered quantity");
                check(closeTo(after.shelter - before.shelter, 4), "report shelter quantity");
                check(closeTo(after.discarded - before.discarded, 5), "report discarded quantity");
                check(after.ngos.stream().anyMatch(entry -> "Smoke NGO One".equals(entry.name)),
                        "report top NGO");
                check(after.donors.stream().anyMatch(entry -> "Smoke Donor One".equals(entry.name)),
                        "report top donor");
                check(ReportsFrame.csv("Rice, \"fresh\"").equals("\"Rice, \"\"fresh\"\"\""),
                        "report CSV escaping");
                check(activityCount(ngoId, "SIGN_UP") == 1, "signup logged");
                check(activityCount(ngoId, "LOGIN_SUCCESS") >= 1, "successful login logged");
                check(activityCount(ngoId, "LOGIN_TAB_MISMATCH") >= 1,
                        "wrong login tab is logged without counting a password failure");
                check(activityCount(ngoId, "LOGIN_FAILURE") >= 5, "failed logins logged");
                check(activityCount(donorId, "FOOD_ADDED") == 3, "food additions logged");
                check(activityCount(adminId, "APPROVE") - approveBefore == 1, "approval logged");
                check(activityCount(adminId, "REJECT") - rejectBefore == 1, "rejection logged");
                check(activityCount(adminId, "ASSIGN_SHELTER") - shelterBefore == 1,
                        "shelter assignment logged");
                check(activityCount(adminId, "DISCARD") - discardBefore == 1, "discard logged");
                check(activityCount(secondDonorId, "PASSWORD_CHANGE") == 1, "password change logged");
                Session.clear();
                pass("Multi-role signup, authentication, scoped workflows, notices, reports, and user rules");
            }

            /** Runs a check and returns true when it throws an argument error. */
            private static boolean throwsIllegalArgument(ThrowingAction action) {
                try {
                    action.run();
                    return false;
                } catch (IllegalArgumentException ex) {
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }

            /** Runs a check and returns true when it throws a security error. */
            private static boolean throwsSecurity(ThrowingAction action) {
                try {
                    action.run();
                    return false;
                } catch (SecurityException ex) {
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }

            /** Runs a check and returns true when it throws a protected-action error. */
            private static boolean throwsIllegalState(ThrowingAction action) {
                try {
                    action.run();
                    return false;
                } catch (IllegalStateException ex) {
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }

            /** Stores one checked operation used by expected-error tests. */
            @FunctionalInterface
            private interface ThrowingAction {
                void run() throws Exception;
            }

            /** Finds the id for one account. */
            private static int findUserId(String username) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT id FROM users WHERE username=?")) {
                    statement.setString(1, username);
                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next()) {
                            throw new IllegalStateException("Test account was not found.");
                        }
                        return result.getInt(1);
                    }
                }
            }

            /** Changes a test account's active status. */
            private static void setActive(int userId, boolean active) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "UPDATE users SET is_active=? WHERE id=?")) {
                    statement.setInt(1, active ? 1 : 0);
                    statement.setInt(2, userId);
                    statement.executeUpdate();
                }
            }

            /** Counts food owned by one donor under this smoke test's name prefix. */
            private static int countFoodByOwner(int userId) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT COUNT(*) FROM food WHERE donor_id=? AND food_name LIKE ?")) {
                    statement.setInt(1, userId);
                    statement.setString(2, PREFIX + "-multi-%");
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getInt(1) : 0;
                    }
                }
    }

    /** Reads the owner id from a food record. */
    private static int foodOwner(int foodId) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT donor_id FROM food WHERE id=?")) {
                    statement.setInt(1, foodId);
                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next()) {
                            return 0;
                        }
                        return result.getInt(1);
                    }
                }
    }

            /** Creates a pending request and changes food status in one transaction. */
            private static int createRequest(int foodId, int userId, String receiver, String organization)
                    throws Exception {
                try (Connection connection = DB.get()) {
                    connection.setAutoCommit(false);
                    try {
                        try (PreparedStatement update = connection.prepareStatement(
                                "UPDATE food SET status='REQUESTED' WHERE id=? AND status='AVAILABLE'");
                             PreparedStatement insert = connection.prepareStatement(
                                     "INSERT INTO requests (food_id,user_id,receiver_name,organization,phone,status) "
                                             + "VALUES (?,?,?,?,?,'PENDING')",
                                     Statement.RETURN_GENERATED_KEYS)) {
                            update.setInt(1, foodId);
                            check(update.executeUpdate() == 1, "test food becomes requested");
                            insert.setInt(1, foodId);
                            insert.setInt(2, userId);
                            insert.setString(3, receiver);
                            insert.setString(4, organization);
                            insert.setString(5, "9876543210");
                            insert.executeUpdate();
                            try (ResultSet keys = insert.getGeneratedKeys()) {
                                if (!keys.next()) {
                                    throw new IllegalStateException("Test request id was not returned.");
                                }
                                int requestId = keys.getInt(1);
                                ActivityLog.record(connection, userId, "REQUEST",
                                        "Requested test food " + foodId + ".");
                                connection.commit();
                                return requestId;
                            }
                        }
                    } catch (Exception ex) {
                        connection.rollback();
                        throw ex;
                    }
                }
            }

            /** Completes or rejects a request and writes its notices and activity log. */
            private static void decideRequest(int requestId, String status, String note) throws Exception {
                int foodId;
                int ngoId;
                int donorId;
                try (Connection connection = DB.get()) {
                    connection.setAutoCommit(false);
                    try {
                        try (PreparedStatement find = connection.prepareStatement(
                                "SELECT r.food_id,r.user_id,f.donor_id FROM requests r "
                                        + "JOIN food f ON f.id=r.food_id WHERE r.id=?")) {
                            find.setInt(1, requestId);
                            try (ResultSet result = find.executeQuery()) {
                                if (!result.next()) {
                                    throw new IllegalStateException("Test request was not found.");
                                }
                                foodId = result.getInt(1);
                                ngoId = result.getInt(2);
                                donorId = result.getInt(3);
                            }
                        }
                        try (PreparedStatement request = connection.prepareStatement(
                                "UPDATE requests SET status=?, admin_note=? WHERE id=?");
                             PreparedStatement food = connection.prepareStatement(
                                     "UPDATE food SET status=? WHERE id=?")) {
                            request.setString(1, status);
                            request.setString(2, note);
                            request.setInt(3, requestId);
                            request.executeUpdate();
                            food.setString(1, status.equals("COMPLETED") ? "COMPLETED" : "AVAILABLE");
                            food.setInt(2, foodId);
                            food.executeUpdate();
                        }
                        Notifications.send(connection, ngoId, status.equals("COMPLETED")
                                ? "Your food request was approved." : "Your food request was rejected.");
                        if (status.equals("COMPLETED")) {
                            Notifications.send(connection, donorId, "Your food donation was taken by an NGO.");
                        }
                        ActivityLog.record(connection, Session.userId(),
                                status.equals("COMPLETED") ? "APPROVE" : "REJECT",
                                PREFIX + " changed request " + requestId + " to " + status + ".");
                        connection.commit();
                    } catch (Exception ex) {
                        connection.rollback();
                        throw ex;
                    }
                }
            }

            /** Cancels an NGO's request and restores its food in one transaction. */
            private static void cancelRequest(int requestId, int userId) throws Exception {
                try (Connection connection = DB.get()) {
                    connection.setAutoCommit(false);
                    try {
                        int foodId;
                        try (PreparedStatement find = connection.prepareStatement(
                                "SELECT food_id FROM requests WHERE id=? AND user_id=? AND status='PENDING'")) {
                            find.setInt(1, requestId);
                            find.setInt(2, userId);
                            try (ResultSet result = find.executeQuery()) {
                                if (!result.next()) {
                                    throw new IllegalStateException("Test request was not pending.");
                                }
                                foodId = result.getInt(1);
                            }
                        }
                        try (PreparedStatement request = connection.prepareStatement(
                                "UPDATE requests SET status='CANCELLED' WHERE id=? AND user_id=?");
                             PreparedStatement food = connection.prepareStatement(
                                     "UPDATE food SET status='AVAILABLE' WHERE id=?")) {
                            request.setInt(1, requestId);
                            request.setInt(2, userId);
                            request.executeUpdate();
                            food.setInt(1, foodId);
                            food.executeUpdate();
                        }
                        ActivityLog.record(connection, userId, "CANCEL", "Cancelled test request.");
                        connection.commit();
                    } catch (Exception ex) {
                        connection.rollback();
                        throw ex;
                    }
                }
            }

            /** Assigns test animal food to a shelter in one transaction. */
            private static void assignShelter(int foodId, String name) throws Exception {
                try (Connection connection = DB.get()) {
                    connection.setAutoCommit(false);
                    try (PreparedStatement food = connection.prepareStatement(
                            "UPDATE food SET status='COMPLETED' WHERE id=?");
                         PreparedStatement request = connection.prepareStatement(
                                 "INSERT INTO requests (food_id,receiver_name,organization,phone,status) "
                                         + "VALUES (?,'SHELTER',?,'','COMPLETED')")) {
                        food.setInt(1, foodId);
                        food.executeUpdate();
                        request.setInt(1, foodId);
                        request.setString(2, name);
                        request.executeUpdate();
                        ActivityLog.record(connection, Session.userId(), "ASSIGN_SHELTER",
                                PREFIX + " assigned food to shelter.");
                        connection.commit();
                    } catch (Exception ex) {
                        connection.rollback();
                        throw ex;
                    }
                }
            }

            /** Discards test food and notifies its donor. */
            private static void discardFood(int foodId) throws Exception {
                try (Connection connection = DB.get()) {
                    connection.setAutoCommit(false);
                    try {
                        int donorId;
                        try (PreparedStatement owner = connection.prepareStatement(
                                "SELECT donor_id FROM food WHERE id=?")) {
                            owner.setInt(1, foodId);
                            try (ResultSet result = owner.executeQuery()) {
                                result.next();
                                donorId = result.getInt(1);
                            }
                        }
                        try (PreparedStatement update = connection.prepareStatement(
                                "UPDATE food SET status='DISCARDED' WHERE id=?")) {
                            update.setInt(1, foodId);
                            update.executeUpdate();
                        }
                        Notifications.send(connection, donorId, "Your food donation was discarded.");
                        ActivityLog.record(connection, Session.userId(), "DISCARD",
                                PREFIX + " discarded food " + foodId + ".");
                        connection.commit();
                    } catch (Exception ex) {
                        connection.rollback();
                        throw ex;
                    }
                }
            }

            /** Counts requests for one NGO test account. */
            private static int countRequestsByOwner(int userId) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT COUNT(*) FROM requests WHERE user_id=?")) {
                    statement.setInt(1, userId);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getInt(1) : 0;
                    }
                }
            }

            /** Reads one request status. */
            private static String requestStatus(int requestId) throws Exception {
                return lookupRequest(requestId, "status");
            }

            /** Reads one saved administrator note. */
            private static String requestNote(int requestId) throws Exception {
                return lookupRequest(requestId, "admin_note");
            }

            /** Reads a fixed request field by its primary key. */
            private static String lookupRequest(int requestId, String column) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT " + column + " FROM requests WHERE id=?")) {
                    statement.setInt(1, requestId);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getString(1) : null;
                    }
                }
            }

            /** Reads one food status by id. */
            private static String foodStatusById(int foodId) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT status FROM food WHERE id=?")) {
                    statement.setInt(1, foodId);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getString(1) : null;
                    }
                }
            }

            /** Counts matching notifications for one user. */
            private static int notificationCount(int userId, String fragment) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT COUNT(*) FROM notifications WHERE user_id=? AND message LIKE ?")) {
                    statement.setInt(1, userId);
                    statement.setString(2, "%" + fragment + "%");
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getInt(1) : 0;
                    }
                }
            }

            /** Counts one account action in the activity log. */
            private static int activityCount(int userId, String action) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT COUNT(*) FROM activity_log WHERE user_id=? AND action=?")) {
                    statement.setInt(1, userId);
                    statement.setString(2, action);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getInt(1) : 0;
                    }
                }
            }
    /** Confirms required request schema elements are installed. */
    private static void checkSchema(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeQuery("SELECT created_at FROM requests WHERE 1=0").close();
        }
        DatabaseMetaData metadata = connection.getMetaData();
        boolean foreignKey = false;
        try (ResultSet keys = metadata.getImportedKeys(connection.getCatalog(), null, "requests")) {
            while (keys.next()) {
                if ("food".equalsIgnoreCase(keys.getString("PKTABLE_NAME"))
                        && "food_id".equalsIgnoreCase(keys.getString("FKCOLUMN_NAME"))) {
                    foreignKey = true;
                }
            }
        }
        check(foreignKey, "requests.food_id foreign key exists");
        pass("Schema");
    }

    /** Checks representative accepted and rejected form values. */
    private static void checkValidators() {
        check(Validator.foodName("Rice") == null, "valid food name");
        check(Validator.foodName("x".repeat(51)) != null, "food name length");
        check(Validator.quantity("5.5") == null, "valid quantity");
        check(Validator.quantity("0") != null && Validator.quantity("100001") != null,
                "quantity limits");
        check(Validator.phone("1234567890") == null
                && Validator.phone("12345") != null, "phone format");
        check(Validator.required(" ", "Name") != null, "required name");
        pass("Input validation");
    }

    /** Checks salted password hashing and confirms the default account can authenticate. */
    private static void checkPasswords(Connection connection) throws Exception {
        String hashed = PasswordHasher.hash("smoke-password");
        check(hashed.startsWith("sha256:"), "password format");
        check(PasswordHasher.verify("smoke-password", hashed), "correct password");
        check(!PasswordHasher.verify("wrong-password", hashed), "wrong password rejected");
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT password FROM users WHERE username='admin'");
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new IllegalStateException("Default admin row is missing.");
            }
            String stored = result.getString(1);
            check(PasswordHasher.verify("admin123", stored), "default account login check");
            check(!PasswordHasher.verify("wrong-password", stored),
                    "default account rejects an incorrect password");
        }
        pass("Password hashing and login");
    }

    /** Exercises expiry, request decisions, shelter assignment, and history queries. */
    private static void runWorkflows(Connection connection) throws Exception {
        double[] before = DashboardFrame.queryStats(connection);
        int expired = insertFood(connection, "expired", "HUMAN", -60);
        int approve = insertFood(connection, "approve", "HUMAN", 180);
        int reject = insertFood(connection, "reject", "HUMAN", 180);
        int animal = insertFood(connection, "animal", "ANIMAL", 180);
        int discard = insertFood(connection, "discard", "HUMAN", -60);

        ExpiryService.checkExpiredFood();
        check("ANIMAL_REVIEW".equals(foodStatus(connection, expired)), "expiry review status");
        long now = System.currentTimeMillis();
        check(FoodListFrame.formatTimeLeft(new java.sql.Timestamp(now + 65_000), now)
                        .equals("00:01:05"), "countdown formatting");
        pass("Food expiry");

        int approvedRequest = insertRequest(connection, approve, "Community NGO");
        updateRequest(connection, approvedRequest, "COMPLETED", "COMPLETED");
        check("COMPLETED".equals(foodStatus(connection, approve)), "approved food status");
        int rejectedRequest = insertRequest(connection, reject, "Local NGO");
        updateRequest(connection, rejectedRequest, "REJECTED", "AVAILABLE");
        check("AVAILABLE".equals(foodStatus(connection, reject)), "rejected food status");
        pass("Request approval and rejection");

        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE food SET type='ANIMAL', status='AVAILABLE' "
                        + "WHERE id=? AND status='ANIMAL_REVIEW'")) {
            statement.setInt(1, expired);
            check(statement.executeUpdate() == 1, "safe-for-animal status update");
        }
        check("ANIMAL".equals(foodType(connection, expired)), "animal type after review");
        pass("Safe for animals");

        try (Connection transaction = DB.get()) {
            transaction.setAutoCommit(false);
            try (PreparedStatement insert = transaction.prepareStatement(
                    "INSERT INTO requests (food_id, receiver_name, organization, phone, status) "
                            + "VALUES (?, 'SHELTER', 'Smoke Shelter', '', 'COMPLETED')");
                 PreparedStatement update = transaction.prepareStatement(
                         "UPDATE food SET status='COMPLETED' WHERE id=?")) {
                update.setInt(1, animal);
                check(update.executeUpdate() == 1, "shelter food status");
                insert.setInt(1, animal);
                insert.executeUpdate();
                transaction.commit();
            } catch (Exception ex) {
                transaction.rollback();
                throw ex;
            }
        }
        check("COMPLETED".equals(foodStatus(connection, animal)), "shelter assignment");
        pass("Shelter assignment");

        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE food SET status='DISCARDED' WHERE id=?")) {
            statement.setInt(1, discard);
            statement.executeUpdate();
        }
        check("DISCARDED".equals(foodStatus(connection, discard)), "discarded status");
        pass("Discard");

        double[] dashboard = DashboardFrame.queryStats(connection);
        check(dashboard.length == 6 && closeTo(dashboard[0] - before[0], 4)
                        && closeTo(dashboard[1] - before[1], 2)
                        && closeTo(dashboard[2] - before[2], 2),
                "dashboard total and category quantities");
        check((int) dashboard[4] - (int) before[4] == 2,
                "dashboard completed count");
        check(historyContains(connection, approve, "Community NGO"), "history receiver join");
        check(HistoryFrame.csv("Rice, \"fresh\"").equals("\"Rice, \"\"fresh\"\"\""),
                "CSV escaping");
        Path csv = Files.createTempFile("ecobite-smoke-", ".csv");
        try {
            Files.writeString(csv, HistoryFrame.csv("Food, \"saved\""), StandardCharsets.UTF_8);
            check(Files.readString(csv, StandardCharsets.UTF_8)
                    .equals("\"Food, \"\"saved\"\"\""), "CSV file output");
        } finally {
            Files.deleteIfExists(csv);
        }
        pass("Dashboard, history, and CSV");
    }

    /** Inserts a uniquely named test food row with an offset expiry time. */
    private static int insertFood(Connection connection, String suffix, String type, int offsetMinutes)
            throws Exception {
        String sql = "INSERT INTO food (food_name, quantity, type, prepared_time, expiry_time, status) "
                + "VALUES (?, 2, ?, NOW(), DATE_ADD(NOW(), INTERVAL ? MINUTE), 'AVAILABLE')";
        try (PreparedStatement statement = connection.prepareStatement(sql,
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, PREFIX + "-" + suffix);
            statement.setString(2, type);
            statement.setInt(3, offsetMinutes);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("Food insert returned no id.");
                }
                return keys.getInt(1);
            }
        }
    }

    /** Inserts one pending smoke-test request. */
    private static int insertRequest(Connection connection, int foodId, String organization)
            throws Exception {
        String sql = "INSERT INTO requests "
                + "(food_id, receiver_name, organization, phone, status) VALUES (?, 'Smoke User', ?, "
                + "'1234567890', 'PENDING')";
        try (PreparedStatement statement = connection.prepareStatement(sql,
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, foodId);
            statement.setString(2, organization);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("Request insert returned no id.");
                }
                return keys.getInt(1);
            }
        }
    }

    /** Updates request and food statuses in one smoke-test transaction. */
    private static void updateRequest(Connection connection, int requestId,
                                      String requestStatus, String foodStatus) throws Exception {
        try (Connection transaction = DB.get()) {
            transaction.setAutoCommit(false);
            try {
                int foodId;
                try (PreparedStatement select = transaction.prepareStatement(
                        "SELECT food_id FROM requests WHERE id=?")) {
                    select.setInt(1, requestId);
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            throw new IllegalStateException("Request not found.");
                        }
                        foodId = result.getInt(1);
                    }
                }
                try (PreparedStatement updateRequest = transaction.prepareStatement(
                        "UPDATE requests SET status=? WHERE id=?");
                     PreparedStatement updateFood = transaction.prepareStatement(
                             "UPDATE food SET status=? WHERE id=?")) {
                    updateRequest.setString(1, requestStatus);
                    updateRequest.setInt(2, requestId);
                    updateRequest.executeUpdate();
                    updateFood.setString(1, foodStatus);
                    updateFood.setInt(2, foodId);
                    updateFood.executeUpdate();
                }
                transaction.commit();
            } catch (Exception ex) {
                transaction.rollback();
                throw ex;
            }
        }
    }

    /** Returns the status for a food id. */
    private static String foodStatus(Connection connection, int foodId) throws Exception {
        return foodValue(connection, foodId, "status");
    }

    /** Returns the food type for a food id. */
    private static String foodType(Connection connection, int foodId) throws Exception {
        return foodValue(connection, foodId, "type");
    }

    /** Reads one fixed food column by its id. */
    private static String foodValue(Connection connection, int foodId, String column) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT " + column + " FROM food WHERE id=?")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    /** Confirms the history join contains a completed receiver. */
    private static boolean historyContains(Connection connection, int foodId, String organization)
            throws Exception {
        String sql = "SELECT r.organization FROM food f LEFT JOIN requests r "
                + "ON r.food_id=f.id AND r.status='COMPLETED' "
                + "WHERE f.id=? AND f.status='COMPLETED'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && organization.equals(result.getString(1));
            }
        }
    }

    /** Deletes only requests and foods created by this smoke-test run. */
    private static void cleanRows() throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement requests = connection.prepareStatement(
                     "DELETE r FROM requests r LEFT JOIN food f ON f.id=r.food_id "
                             + "LEFT JOIN users u ON u.id=r.user_id "
                             + "WHERE f.food_name LIKE ? OR u.username LIKE ?");
             PreparedStatement notifications = connection.prepareStatement(
                     "DELETE n FROM notifications n JOIN users u ON u.id=n.user_id "
                             + "WHERE u.username LIKE ?");
             PreparedStatement logs = connection.prepareStatement(
                     "DELETE a FROM activity_log a LEFT JOIN users u ON u.id=a.user_id "
                             + "WHERE u.username LIKE ? OR a.details LIKE ? OR a.details LIKE ?");
             PreparedStatement food = connection.prepareStatement(
                     "DELETE FROM food WHERE food_name LIKE ?");
             PreparedStatement users = connection.prepareStatement(
                     "DELETE FROM users WHERE username LIKE ?")) {
            requests.setString(1, PREFIX + "-%");
            requests.setString(2, TEST_USERS + "%");
            requests.executeUpdate();
            notifications.setString(1, TEST_USERS + "%");
            notifications.executeUpdate();
            logs.setString(1, TEST_USERS + "%");
            logs.setString(2, TEST_USERS + "%");
            logs.setString(3, "%" + PREFIX + "%");
            logs.executeUpdate();
            food.setString(1, PREFIX + "-%");
            food.executeUpdate();
            users.setString(1, TEST_USERS + "%");
            users.executeUpdate();
            pass("Smoke rows cleaned");
        }
    }

    /** Fails fast with a useful message when a smoke-test expectation is false. */
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("FAIL: " + message);
        }
    }

    /** Compares dashboard quantities with a small tolerance for decimal storage. */
    private static boolean closeTo(double actual, double expected) {
        return Math.abs(actual - expected) < 0.01;
    }

    /** Prints one successful smoke-test section. */
    private static void pass(String message) {
        System.out.println("PASS: " + message);
    }
}
