import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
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

    private static double foodQuantityById(int foodId) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT quantity FROM food WHERE id=?")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getDouble(1) : 0;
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
                AuthService.Result ngoOnDonorTab = AuthService.authenticate(
                        ngoName, validPassword, "DONOR");
                AuthService.Result donorOnNgoTab = AuthService.authenticate(
                        donorName, validPassword, "NGO");
                check("WRONG_TAB".equals(adminOnUserTab.state)
                                && "ADMIN".equals(adminOnUserTab.role),
                        "admin credentials rejected on the user tab");
                check("WRONG_TAB".equals(ngoOnAdminTab.state)
                                && "USER".equals(ngoOnAdminTab.role),
                        "NGO credentials rejected on the admin tab");
                check("WRONG_TAB".equals(donorOnAdminTab.state)
                                && "USER".equals(donorOnAdminTab.role),
                        "donor credentials rejected on the admin tab");
                check("WRONG_TAB".equals(ngoOnDonorTab.state)
                                && "NGO".equals(ngoOnDonorTab.userType),
                        "NGO credentials rejected on the donor tab");
                check("WRONG_TAB".equals(donorOnNgoTab.state)
                                && "DONOR".equals(donorOnNgoTab.userType),
                        "donor credentials rejected on the NGO tab");
                check(LoginLockout.remaining("admin", System.currentTimeMillis()) == 0
                                && LoginLockout.remaining(ngoName, System.currentTimeMillis()) == 0
                                && LoginLockout.remaining(donorName, System.currentTimeMillis()) == 0,
                        "valid credentials on the wrong tab do not count as bad passwords");

                AuthService.Result adminLogin = AuthService.authenticate("admin", "admin123", "ADMIN");
                AuthService.Result ngoLogin = AuthService.authenticate(ngoName, validPassword, "NGO");
                AuthService.Result donorLogin = AuthService.authenticate(donorName, validPassword, "DONOR");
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
                int animalFood = FoodService.add(PREFIX + "-multi-animal", "4", "ANIMAL", "24");
                int marketFood = FoodService.add(PREFIX + "-multi-market",
                        "10", "ANIMAL", "24", "20");
                int freeMarketFood = FoodService.add(PREFIX + "-multi-market-free",
                        "2", "HUMAN", "24", "0");
                Session.start(secondDonorId, secondDonorName, "USER", "DONOR", "Other Donor");
                int foodD = FoodService.add(PREFIX + "-multi-d", "1", "HUMAN", "24");
                int foodF = FoodService.add(PREFIX + "-multi-f", "5", "HUMAN", "24");
                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                int adminFood = FoodService.add(PREFIX + "-multi-admin", "6", "HUMAN", "24");
                List<FoodService.AvailableListing> sharedFood = FoodService.availableHumanFood();
                List<FoodService.AvailableListing> sharedInventory = FoodService.availableFood();
                List<FoodService.AvailableListing> animalListings = FoodService.availableAnimalFood();
                check(foodOwner(foodA) == donorId && foodOwner(foodB) == donorId
                                && foodOwner(animalFood) == donorId && foodOwner(foodD) == secondDonorId,
                        "donor food is linked to its owner");
                check(countFoodByOwner(donorId) == 6 && countFoodByOwner(secondDonorId) == 2,
                        "donors see only their own food");
                check(sharedFood.stream().anyMatch(food -> food.id() == foodA)
                                && sharedFood.stream().anyMatch(food -> food.id() == foodD)
                                && sharedFood.stream().anyMatch(food -> food.id() == adminFood),
                        "shared inventory includes admin and all donors' available human food");
                check(sharedInventory.stream().anyMatch(food ->
                                food.id() == animalFood && "ANIMAL".equals(food.type()))
                                && animalListings.stream().anyMatch(food -> food.id() == animalFood),
                        "available animal food is listed separately and in shared inventory");

                Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                check(MarketplaceService.donorListings().stream()
                                .anyMatch(listing -> listing.id() == marketFood),
                        "donor marketplace lists the signed-in donor's own food");
                check(MarketplaceService.donorListings().stream()
                                .noneMatch(listing -> listing.id() == foodD),
                        "donor marketplace hides another donor's food");
                MarketplaceService.setListingPrice(freeMarketFood, "4.50");
                check(MarketplaceService.donorListings().stream()
                                .filter(listing -> listing.id() == freeMarketFood)
                                .findFirst().orElseThrow().pricePerKg()
                                .compareTo(new java.math.BigDecimal("4.50")) == 0,
                        "donor can set a listing price");
                MarketplaceService.setListingPrice(freeMarketFood, "0");
                check(MarketplaceService.donorListings().stream()
                                .filter(listing -> listing.id() == freeMarketFood)
                                .findFirst().orElseThrow().pricePerKg().signum() == 0,
                        "donor can set a listing free");
                MarketplaceService.withdrawListing(foodB);
                check("WITHDRAWN".equals(foodStatusById(foodB)),
                        "donor can withdraw an unreserved listing");

                Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                java.math.BigDecimal originalMargin = MarketplaceService.adminMargin();
                try {
                    MarketplaceService.updateAdminMargin("12.5");
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    check(throwsSecurity(MarketplaceService::donorListings),
                            "NGO cannot open donor-only listing data");
                    check(throwsSecurity(() -> MarketplaceService.forceExpireDeal(1, "wrong role")),
                            "NGO cannot force-expire an admin deal");
                    check(MarketplaceService.availableListings().stream()
                                    .anyMatch(listing -> listing.id() == marketFood
                                            && "ANIMAL".equals(listing.type())),
                            "NGO sees priced animal marketplace listings");
                    check(FoodService.availableFood().stream()
                                    .anyMatch(food -> food.id() == animalFood
                                            && "ANIMAL".equals(food.type())),
                            "NGO available-food inventory includes animal food");
                    check(MarketplaceService.availableListings().stream()
                                    .anyMatch(listing -> listing.id() == freeMarketFood
                                            && "HUMAN".equals(listing.type())
                                            && listing.pricePerKg().signum() == 0),
                            "NGO sees free human-food listings in the marketplace");
                    int dealId = MarketplaceService.startOffer(marketFood, "4", "15");
                    check(throwsSecurity(() -> MarketplaceService.setListingPrice(marketFood, "22")),
                            "NGO cannot change a donor listing price");
                    check(MarketplaceService.actionCounts().waitingOffers() == 0,
                            "NGO counters show no incoming offer before a donor response");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    check(MarketplaceService.actionCounts().waitingOffers() == 1,
                            "donor counters show an incoming offer");
                    check(throwsIllegalState(() ->
                                    MarketplaceService.setListingPrice(marketFood, "22")),
                            "donor cannot change a listing with an open bargain");
                    MarketplaceService.respond(dealId, "COUNTER", "18");
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    check(hasTypedNotification(ngoId, "DEAL", dealId, "4.00 KG at Rs. 18.00"),
                            "counteroffer notification includes quantity, price, and deal target");
                    MarketplaceService.respond(dealId, "ACCEPT", "");
                    check(MarketplaceService.actionCounts().nextActions() == 1,
                            "NGO counters show an accepted deal awaiting checkout");
                    check(throwsSecurity(() ->
                                    MarketplaceService.confirmOfflinePayment(dealId)),
                            "NGO cannot confirm a donor's offline payment");
                    check(MarketplaceService.availableListings().stream()
                                    .anyMatch(listing -> listing.id() == marketFood
                                            && listing.quantity().compareTo(
                                            new java.math.BigDecimal("6")) == 0),
                            "accepted bargains reserve only their agreed quantity");
                    check(throwsIllegalArgument(() ->
                                    MarketplaceService.startOffer(marketFood, "7", "18")),
                            "new bargains cannot exceed unreserved food quantity");
                    MarketplaceService.checkout(dealId, "OFFLINE");
                    check("PAYMENT_PENDING".equals(MarketplaceService.myDeals().stream()
                                    .filter(deal -> deal.id() == dealId).findFirst().orElseThrow().status()),
                            "offline checkout waits for donor payment confirmation");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    check(MarketplaceService.actionCounts().nextActions() == 1,
                            "donor counters show an offline payment to confirm");
                    MarketplaceService.confirmOfflinePayment(dealId);
                    MarketplaceService.Deal paid = MarketplaceService.myDeals().stream()
                            .filter(deal -> deal.id() == dealId).findFirst().orElseThrow();
                    check("PAID".equals(paid.status())
                                    && closeTo(paid.adminEarnings().doubleValue(), 9)
                                    && closeTo(paid.donorEarnings().doubleValue(), 63),
                            "accepted price is split between donor and configurable admin margin");
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    int freeDealId = MarketplaceService.startOffer(freeMarketFood, "1", "0");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    MarketplaceService.respond(freeDealId, "ACCEPT", "");
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    check(MarketplaceService.myDeals().stream()
                                    .anyMatch(deal -> deal.id() == freeDealId
                                            && "ACCEPTED".equals(deal.status())
                                            && deal.total().signum() == 0),
                            "NGO can agree to a zero-price free marketplace listing");
                    MarketplaceService.cancelDeal(freeDealId, "Smoke test cleanup");
                    check(MarketplaceUi.receipt(paid).contains("Demo Marketplace Receipt")
                                    && MarketplaceUi.receipt(paid).contains("Rs. 9.00"),
                            "NGO and donor can create a matching demo receipt");
                    check(MarketplaceUi.csvField("Rice, \"fresh\"")
                                    .equals("\"Rice, \"\"fresh\"\"\""),
                            "marketplace exports escape commas and quotes");
                    check(closeTo(foodQuantityById(marketFood), 6)
                                    && "AVAILABLE".equals(foodStatusById(marketFood)),
                            "paid partial purchase reduces available food quantity");
                    int buyNowId = MarketplaceService.buyNow(marketFood, "2");
                    MarketplaceService.Deal bought = MarketplaceService.myDeals().stream()
                            .filter(deal -> deal.id() == buyNowId).findFirst().orElseThrow();
                    check("ACCEPTED".equals(bought.status())
                                    && bought.askingPrice().compareTo(new java.math.BigDecimal("20")) == 0
                                    && bought.pricePerKg().compareTo(bought.askingPrice()) == 0
                                    && bought.total().compareTo(new java.math.BigDecimal("40.00")) == 0,
                            "buy now accepts the listed price and reserves the requested quantity");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    long buyNoticeId;
                    try (Connection connection = DB.get();
                         PreparedStatement statement = connection.prepareStatement(
                                 "SELECT id, message FROM notifications WHERE user_id=? "
                                         + "AND type='DEAL' AND ref_id=? ORDER BY id DESC LIMIT 1")) {
                        statement.setInt(1, donorId);
                        statement.setInt(2, buyNowId);
                        try (java.sql.ResultSet result = statement.executeQuery()) {
                            check(result.next() && result.getString(2).contains("awaiting payment"),
                                    "buy now notifies the donor with a deal deep link");
                            buyNoticeId = result.getLong(1);
                        }
                    }
                    Notifications.markRead(buyNoticeId);
                    try (Connection connection = DB.get();
                         PreparedStatement statement = connection.prepareStatement(
                                 "SELECT is_read FROM notifications WHERE id=? AND user_id=?")) {
                        statement.setLong(1, buyNoticeId);
                        statement.setInt(2, donorId);
                        try (java.sql.ResultSet result = statement.executeQuery()) {
                            check(result.next() && result.getInt(1) == 1,
                                    "a notification can be marked read by its owner");
                        }
                    }
                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    MarketplaceService.cancelDeal(buyNowId, "Smoke test cancellation reason");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    try (Connection connection = DB.get();
                         PreparedStatement statement = connection.prepareStatement(
                                 "SELECT message FROM notifications WHERE user_id=? "
                                         + "AND type='DEAL' AND ref_id=? ORDER BY id DESC LIMIT 1")) {
                        statement.setInt(1, donorId);
                        statement.setInt(2, buyNowId);
                        try (java.sql.ResultSet result = statement.executeQuery()) {
                            check(result.next()
                                            && result.getString(1).contains("Smoke test cancellation reason"),
                                    "cancellation notifications include their reason");
                        }
                    }
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    check(closeTo(MarketplaceService.totalAdminEarnings(
                                    MarketplaceService.allSales().stream()
                                            .filter(sale -> sale.id() == dealId).toList())
                                    .doubleValue(), 9),
                            "admin sales ledger totals paid commission");
                    MarketplaceService.Sale paidSale = MarketplaceService.allSales().stream()
                            .filter(sale -> sale.id() == dealId).findFirst().orElseThrow();
                    java.time.LocalDate paidDate =
                            paidSale.paidAt().toLocalDateTime().toLocalDate();
                    ReportService.MarketplaceSnapshot earnings =
                            ReportService.marketplaceEarnings(paidDate, paidDate);
                    List<MarketplaceService.Sale> paidSales = earnings.deals().stream()
                            .filter(sale -> "PAID".equals(sale.status())).toList();
                    java.math.BigDecimal reportGross = paidSales.stream()
                            .map(MarketplaceService.Sale::total)
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    java.math.BigDecimal reportDonorProceeds = paidSales.stream()
                            .map(MarketplaceService.Sale::donorEarnings)
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    check(earnings.deals().stream().anyMatch(sale -> sale.id() == dealId)
                                    && earnings.gross().compareTo(reportGross) == 0
                                    && earnings.commission().compareTo(
                                    MarketplaceService.totalAdminEarnings(paidSales)) == 0
                                    && earnings.donorProceeds().compareTo(reportDonorProceeds) == 0,
                            "shared report filters paid sales and reconciles gross, commission, and proceeds");
                    check(earnings.reconciliationDifference().signum() == 0
                                    && earnings.unbalancedDeals() == 0
                                    && earnings.last30Days().size() == 30
                                    && earnings.last30Days().stream().anyMatch(day ->
                                    day.date().equals(java.time.LocalDate.now())),
                            "shared report reconciles paid deals and returns a rolling 30-day series");
                    check(earnings.topNgos().size() <= 5 && earnings.topDonors().size() <= 5
                                    && !earnings.topNgos().isEmpty()
                                    && !earnings.topDonors().isEmpty()
                                    && earnings.topNgos().get(0).amount().compareTo(
                                    earnings.topNgos().stream()
                                            .map(ReportService.PartyTotal::amount)
                                            .max(java.math.BigDecimal::compareTo)
                                            .orElseThrow()) == 0
                                    && earnings.topDonors().get(0).amount().compareTo(
                                    earnings.topDonors().stream()
                                            .map(ReportService.PartyTotal::amount)
                                            .max(java.math.BigDecimal::compareTo)
                                            .orElseThrow()) == 0,
                            "shared report ranks top NGOs by spend and donors by proceeds");
                    java.math.BigDecimal expectedPending = MarketplaceService.allSales().stream()
                            .filter(sale -> "ACCEPTED".equals(sale.status())
                                    || "PAYMENT_PENDING".equals(sale.status()))
                            .map(MarketplaceService.Sale::adminEarnings)
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    check(earnings.pendingCommission().compareTo(expectedPending) == 0
                                    && earnings.paidDeals() == paidSales.size()
                                    && earnings.averageCommissionRate().signum() >= 0,
                            "shared report summarizes open-deal commission and paid-deal metrics");
                    check(ReportService.marketplaceEarnings(paidDate.plusDays(1),
                                    paidDate.plusDays(2)).deals().stream()
                                    .noneMatch(sale -> sale.id() == dealId),
                            "shared report date range excludes deals outside the selected dates");
                    check(throwsIllegalArgument(() -> ReportService.marketplaceEarnings(
                                    paidDate.plusDays(1), paidDate)),
                            "shared report rejects a reversed date range");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    check(throwsSecurity(() ->
                                    ReportService.marketplaceEarnings(null, null)),
                            "donor cannot access the admin earnings report");
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor");
                    check(throwsSecurity(MarketplaceService::allDeals),
                            "donor cannot read the admin deals ledger");

                    Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO");
                    int monitoredDeal = MarketplaceService.startOffer(marketFood, "1", "18");
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    check(MarketplaceService.messages(monitoredDeal).stream()
                                    .anyMatch(message -> message.message().contains("NGO offered")),
                            "admin can read deal messages for monitoring");
                    check(throwsIllegalArgument(() ->
                                    MarketplaceService.forceExpireDeal(monitoredDeal, " ")),
                            "admin must provide a force-expiry reason");
                    MarketplaceService.forceExpireDeal(monitoredDeal, "Smoke monitor check");
                    check(MarketplaceService.allDeals().stream()
                                    .anyMatch(deal -> deal.id() == monitoredDeal
                                            && "EXPIRED".equals(deal.status())),
                            "admin can force-expire an open deal");
                    check(MarketplaceService.messages(monitoredDeal).stream()
                                    .anyMatch(message -> message.message()
                                            .contains("Smoke monitor check")),
                            "force-expiry reason is saved in the thread");
                } finally {
                    Session.start(adminId, "admin", "ADMIN", null, "EcoBite Administrator");
                    MarketplaceService.updateAdminMargin(originalMargin.toPlainString());
                }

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
                assignShelter(animalFood, "Smoke Shelter");
                discardFood(foodF);
                check(notificationCount(ngoId, "approved") == 1, "NGO approval notification");
                check(notificationCount(secondNgoId, "rejected") == 1, "NGO rejection notification");
                check(notificationCount(donorId, "taken") == 1, "donor approval notification");
                check(notificationCount(secondDonorId, "discarded") == 1, "donor discard notification");
                check(hasTypedNotification(ngoId, "REQUEST", requestA, "approved")
                                && hasTypedNotification(donorId, "REQUEST", requestA, "taken"),
                        "request notifications include the request deep link");
                check("COMPLETED".equals(requestStatus(requestA))
                                && "REJECTED".equals(requestStatus(requestB)),
                        "NGO sees completed and rejected request states");

                ReportService.Snapshot after = ReportService.load(java.time.LocalDate.now(),
                        java.time.LocalDate.now());
                check(closeTo(after.added - before.added, 36), "report total food added");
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
                check(activityCount(donorId, "FOOD_ADDED") == 6, "food additions logged");
                check(activityCount(adminId, "APPROVE") - approveBefore == 1, "approval logged");
                check(activityCount(adminId, "REJECT") - rejectBefore == 1, "rejection logged");
                check(activityCount(adminId, "ASSIGN_SHELTER") - shelterBefore == 1,
                        "shelter assignment logged");
                check(activityCount(adminId, "DISCARD") - discardBefore == 1, "discard logged");
                check(activityCount(secondDonorId, "PASSWORD_CHANGE") == 1, "password change logged");
                checkMarketplaceLifecycle(ngoId, ngoName, secondNgoId, secondNgoName,
                        donorId, donorName);
                Session.clear();
                pass("Multi-role signup, authentication, scoped workflows, notices, reports, and user rules");
            }

    /** Exercises marketplace cancellation, withdrawal, timeouts, and food expiry. */
    private static void checkMarketplaceLifecycle(int ngoId, String ngoName, int secondNgoId,
                                                  String secondNgoName, int donorId,
                                                  String donorName) throws Exception {
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        int precisionFood = FoodService.add(PREFIX + "-t2-decimal-rounding",
                "1.236", "HUMAN", "120");
        check(foodQuantityDecimalById(precisionFood).compareTo(
                        new java.math.BigDecimal("1.24")) == 0,
                "food quantity is stored to two decimal places");
        pass("Decimal food quantity storage");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        check(throwsIllegalArgument(() -> FoodService.add(
                        PREFIX + "-t1-below-cent", "0.001", "HUMAN", "120")),
                "food quantity that rounds below one cent is rejected");

        int cancelFood = addMarketplaceFood(donorId, donorName, "cancel-offer");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int cancelOffer = MarketplaceService.startOffer(cancelFood, "1", "10");
        check(throwsIllegalArgument(() -> MarketplaceService.cancelOffer(cancelOffer, " ")),
                "NGO cancellation requires a reason");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        check(throwsSecurity(() ->
                        MarketplaceService.cancelOffer(cancelOffer, "wrong account")),
                "donor cannot cancel an NGO offer");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        MarketplaceService.cancelOffer(cancelOffer, "NGO changed its plans");
        check("CANCELLED".equals(dealStatus(cancelOffer))
                        && messageContains(cancelOffer, "NGO changed its plans")
                        && notificationCount(donorId, "cancel-offer") > 0,
                "NGO can cancel an open offer with a reason and donor notice");

        int acceptedFood = addMarketplaceFood(donorId, donorName, "cancel-accepted");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int acceptedDeal = MarketplaceService.startOffer(acceptedFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(acceptedDeal, "ACCEPT", "");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        MarketplaceService.cancelDeal(acceptedDeal, "The pickup is no longer possible");
        check("CANCELLED".equals(dealStatus(acceptedDeal))
                        && messageContains(acceptedDeal, "The pickup is no longer possible"),
                "NGO can cancel an accepted bargain with a reason");

        int pendingFood = addMarketplaceFood(donorId, donorName, "cancel-pending");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int pendingDeal = MarketplaceService.startOffer(pendingFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(pendingDeal, "ACCEPT", "");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        MarketplaceService.checkout(pendingDeal, "OFFLINE");
        MarketplaceService.cancelDeal(pendingDeal, "Payment arrangement changed");
        check("CANCELLED".equals(dealStatus(pendingDeal))
                        && messageContains(pendingDeal, "Payment arrangement changed"),
                "NGO can cancel a payment-pending bargain with a reason");

        int withdrawFood = addMarketplaceFood(donorId, donorName, "withdraw-pending");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int withdrawDeal = MarketplaceService.startOffer(withdrawFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(withdrawDeal, "ACCEPT", "");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        MarketplaceService.checkout(withdrawDeal, "OFFLINE");
        check(throwsSecurity(() ->
                        MarketplaceService.withdrawDeal(withdrawDeal, "wrong account")),
                "NGO cannot withdraw a donor's deal");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.withdrawDeal(withdrawDeal, "Transfer was not completed");
        check("CANCELLED".equals(dealStatus(withdrawDeal))
                        && messageContains(withdrawDeal, "Transfer was not completed")
                        && notificationCount(ngoId, "withdraw-pending") > 0,
                "donor can withdraw a pre-payment deal with a reason and NGO notice");

        int waitingFood = addMarketplaceFood(donorId, donorName, "timeout-48");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int waitingDeal = MarketplaceService.startOffer(waitingFood, "1", "10");
        setDealAgeHours(waitingDeal, 49);
        ExpiryService.checkExpiredFood();
        check("EXPIRED".equals(dealStatus(waitingDeal))
                        && messageContains(waitingDeal, "48-hour")
                        && notificationCount(ngoId, "timeout-48") > 0
                        && notificationCount(donorId, "timeout-48") > 0,
                "waiting bargains expire after 48 hours and notify both parties");

        int acceptedTimeoutFood = addMarketplaceFood(donorId, donorName, "timeout-accepted");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int acceptedTimeout = MarketplaceService.startOffer(acceptedTimeoutFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(acceptedTimeout, "ACCEPT", "");
        setDealAgeHours(acceptedTimeout, 73);
        ExpiryService.checkExpiredFood();
        check("EXPIRED".equals(dealStatus(acceptedTimeout))
                        && messageContains(acceptedTimeout, "72-hour"),
                "accepted bargains expire after 72 hours");

        int paymentTimeoutFood = addMarketplaceFood(donorId, donorName, "timeout-payment");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int paymentTimeout = MarketplaceService.startOffer(paymentTimeoutFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(paymentTimeout, "ACCEPT", "");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        MarketplaceService.checkout(paymentTimeout, "OFFLINE");
        setDealAgeHours(paymentTimeout, 73);
        ExpiryService.checkExpiredFood();
        check("EXPIRED".equals(dealStatus(paymentTimeout))
                        && messageContains(paymentTimeout, "72-hour"),
                "payment-pending bargains expire after 72 hours");

        int expiredFood = addMarketplaceFood(donorId, donorName, "food-expiry");
        Session.start(ngoId, ngoName, "USER", "NGO", "Smoke NGO One");
        int firstExpiredDeal = MarketplaceService.startOffer(expiredFood, "1", "10");
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        MarketplaceService.respond(firstExpiredDeal, "COUNTER", "11");
        Session.start(secondNgoId, secondNgoName, "USER", "NGO", "Smoke NGO Two");
        int secondExpiredDeal = MarketplaceService.startOffer(expiredFood, "1", "10");
        setFoodExpired(expiredFood);
        ExpiryService.checkExpiredFood();
        check("ANIMAL_REVIEW".equals(foodStatusById(expiredFood))
                        && "EXPIRED".equals(dealStatus(firstExpiredDeal))
                        && "EXPIRED".equals(dealStatus(secondExpiredDeal))
                        && messageContains(firstExpiredDeal, "food expired")
                        && messageContains(secondExpiredDeal, "food expired")
                        && notificationCount(ngoId, "food-expiry") > 0
                        && notificationCount(secondNgoId, "food-expiry") > 0
                        && notificationCount(donorId, "food-expiry") > 0,
                "human-food expiry transaction expires every open deal and notifies all parties");
        pass("Marketplace cancellation, withdrawal, and expiry lifecycle");
    }

    private static int addMarketplaceFood(int donorId, String donorName, String suffix)
            throws Exception {
        Session.start(donorId, donorName, "USER", "DONOR", "Smoke Donor One");
        return FoodService.add(PREFIX + "-t1-" + suffix, "10", "HUMAN", "120");
    }

    private static String dealStatus(int dealId) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT status FROM marketplace_deals WHERE id=?")) {
            statement.setInt(1, dealId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    private static java.math.BigDecimal foodQuantityDecimalById(int foodId) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT quantity FROM food WHERE id=?")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getBigDecimal(1) : java.math.BigDecimal.ZERO;
            }
        }
    }

    private static boolean messageContains(int dealId, String fragment) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM marketplace_messages WHERE deal_id=? AND message LIKE ?")) {
            statement.setInt(1, dealId);
            statement.setString(2, "%" + fragment + "%");
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) > 0;
            }
        }
    }

    private static void setDealAgeHours(int dealId, int hours) throws Exception {
        java.sql.Timestamp timestamp = new java.sql.Timestamp(
                System.currentTimeMillis() - hours * 3_600_000L);
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE marketplace_deals SET updated_at=? WHERE id=?")) {
            statement.setTimestamp(1, timestamp);
            statement.setInt(2, dealId);
            check(statement.executeUpdate() == 1, "deal timestamp updated for timeout test");
        }
    }

    private static void setFoodExpired(int foodId) throws Exception {
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE food SET expiry_time=DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id=?")) {
            statement.setInt(1, foodId);
            check(statement.executeUpdate() == 1, "food expiry timestamp updated for lifecycle test");
        }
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
                                ? "Your food request was approved." : "Your food request was rejected.",
                                "REQUEST", requestId);
                        if (status.equals("COMPLETED")) {
                            Notifications.send(connection, donorId,
                                    "Your food donation was taken by an NGO.", "REQUEST", requestId);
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

            private static boolean hasTypedNotification(int userId, String type, int reference,
                                                        String messageFragment) throws Exception {
                try (Connection connection = DB.get();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT 1 FROM notifications WHERE user_id=? AND type=? AND ref_id=? "
                                     + "AND message LIKE ? LIMIT 1")) {
                    statement.setInt(1, userId);
                    statement.setString(2, type);
                    statement.setInt(3, reference);
                    statement.setString(4, "%" + messageFragment + "%");
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next();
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
        check(Validator.pricePerKg("12.50") == null
                        && Validator.pricePerKg("-1") != null,
                "marketplace price validation");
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
             PreparedStatement messages = connection.prepareStatement(
                     "DELETE m FROM marketplace_messages m JOIN marketplace_deals d ON d.id=m.deal_id "
                             + "LEFT JOIN food f ON f.id=d.food_id "
                             + "LEFT JOIN users n ON n.id=d.ngo_id "
                             + "LEFT JOIN users u ON u.id=d.donor_id "
                             + "LEFT JOIN users s ON s.id=m.sender_id "
                             + "WHERE f.food_name LIKE ? OR n.username LIKE ? "
                             + "OR u.username LIKE ? OR s.username LIKE ?");
             PreparedStatement deals = connection.prepareStatement(
                     "DELETE d FROM marketplace_deals d LEFT JOIN food f ON f.id=d.food_id "
                             + "LEFT JOIN users n ON n.id=d.ngo_id "
                             + "LEFT JOIN users u ON u.id=d.donor_id "
                             + "WHERE f.food_name LIKE ? OR n.username LIKE ? OR u.username LIKE ?");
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
            messages.setString(1, PREFIX + "-%");
            messages.setString(2, TEST_USERS + "%");
            messages.setString(3, TEST_USERS + "%");
            messages.setString(4, TEST_USERS + "%");
            messages.executeUpdate();
            deals.setString(1, PREFIX + "-%");
            deals.setString(2, TEST_USERS + "%");
            deals.setString(3, TEST_USERS + "%");
            deals.executeUpdate();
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
