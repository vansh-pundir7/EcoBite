import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Coordinates donor listings, NGO bargaining, demo payments, and admin commissions. */
final class MarketplaceService {
    private static final String ACTIVE_DEALS =
            "'WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING'";
    private static final BigDecimal MAX_PERCENT = new BigDecimal("50.00");

    private MarketplaceService() {
    }

    private static String truncateNotification(String message) {
        return message.substring(0, Math.min(255, message.length()));
    }

    static List<Listing> availableListings() throws Exception {
        Access.requireNgo();
        String sql = "SELECT f.id, f.food_name, f.type, f.quantity - COALESCE(("
                + "SELECT SUM(d.quantity) FROM marketplace_deals d WHERE d.food_id=f.id "
                + "AND d.status IN (" + ACTIVE_DEALS + ")),0) AS available_quantity, "
                + "f.price_per_kg, f.expiry_time, u.full_name FROM food f "
                + "JOIN users u ON u.id=f.donor_id WHERE f.status='AVAILABLE' "
                + "AND f.price_per_kg>=0 AND f.expiry_time>NOW() "
                + "AND f.quantity-COALESCE((SELECT SUM(d.quantity) FROM marketplace_deals d "
                + "WHERE d.food_id=f.id AND d.status IN (" + ACTIVE_DEALS + ")),0)>0 "
                + "ORDER BY f.expiry_time";
        List<Listing> listings = new ArrayList<>();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                listings.add(new Listing(result.getInt("id"), result.getString("food_name"),
                        result.getString("type"), result.getBigDecimal("available_quantity"),
                        result.getBigDecimal("price_per_kg"), result.getTimestamp("expiry_time"),
                        result.getString("full_name")));
            }
        }
        return listings;
    }

    static List<Deal> myDeals() throws Exception {
        Access.requireUser();
        boolean ngo = Session.hasUserType("NGO");
        String owner = ngo ? "d.ngo_id" : "d.donor_id";
        String sql = "SELECT d.id, f.food_name, f.type, d.quantity, f.price_per_kg AS asking_price, "
                + "d.price_per_kg, "
                + "d.admin_commission_percent, d.status, d.payment_method, "
                + "n.full_name AS ngo_name, u.full_name AS donor_name, d.created_at "
                + "FROM marketplace_deals d JOIN food f ON f.id=d.food_id "
                + "JOIN users n ON n.id=d.ngo_id JOIN users u ON u.id=d.donor_id "
                + "WHERE " + owner + "=? ORDER BY d.updated_at DESC, d.id DESC";
        List<Deal> deals = new ArrayList<>();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    deals.add(new Deal(result.getInt("id"), result.getString("food_name"),
                            result.getString("type"), result.getBigDecimal("quantity"),
                            result.getBigDecimal("asking_price"),
                            result.getBigDecimal("price_per_kg"),
                            result.getBigDecimal("admin_commission_percent"),
                            result.getString("status"), result.getString("payment_method"),
                            result.getString("ngo_name"), result.getString("donor_name"),
                            result.getTimestamp("created_at")));
                }
            }
        }
        return deals;
    }

    /** Lists only the signed-in donor's active and withdrawn food listings. */
    static List<DonorListing> donorListings() throws Exception {
        Access.requireDonor();
        String sql = "SELECT f.id, f.food_name, f.type, f.quantity, f.price_per_kg, "
                + "f.status, f.expiry_time, (SELECT COUNT(*) FROM marketplace_deals d "
                + "WHERE d.food_id=f.id AND d.status IN (" + ACTIVE_DEALS + ")) AS open_deals "
                + "FROM food f WHERE f.donor_id=? AND f.status IN ('AVAILABLE','WITHDRAWN') "
                + "ORDER BY f.prepared_time DESC, f.id DESC";
        List<DonorListing> listings = new ArrayList<>();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    listings.add(new DonorListing(result.getInt("id"),
                            result.getString("food_name"), result.getString("type"),
                            result.getBigDecimal("quantity"), result.getBigDecimal("price_per_kg"),
                            result.getString("status"), result.getTimestamp("expiry_time"),
                            result.getInt("open_deals")));
                }
            }
        }
        return listings;
    }

    /** Changes a donor's asking price only when no bargain reserves the food. */
    static void setListingPrice(int foodId, String priceText) throws Exception {
        Access.requireDonor();
        String validation = Validator.pricePerKg(priceText);
        if (validation != null) {
            throw new IllegalArgumentException(validation);
        }
        BigDecimal price = new BigDecimal(priceText.trim()).setScale(2, RoundingMode.HALF_UP);
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                lockOwnedListing(connection, foodId);
                ensureNoOpenDeal(connection, foodId);
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE food SET price_per_kg=? WHERE id=? AND donor_id=? "
                                + "AND status='AVAILABLE'")) {
                    update.setBigDecimal(1, price);
                    update.setInt(2, foodId);
                    update.setInt(3, Session.userId());
                    requireUpdated(update.executeUpdate(), "This listing is no longer available.");
                }
                ActivityLog.record(connection, Session.userId(), "MARKET_PRICE",
                        "Updated marketplace price for food item " + foodId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    /** Withdraws a donor listing only when no bargain reserves its food. */
    static void withdrawListing(int foodId) throws Exception {
        Access.requireDonor();
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                lockOwnedListing(connection, foodId);
                ensureNoOpenDeal(connection, foodId);
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE food SET status='WITHDRAWN' WHERE id=? AND donor_id=? "
                                + "AND status='AVAILABLE'")) {
                    update.setInt(1, foodId);
                    update.setInt(2, Session.userId());
                    requireUpdated(update.executeUpdate(), "This listing is no longer available.");
                }
                ActivityLog.record(connection, Session.userId(), "MARKET_WITHDRAW",
                        "Withdrew marketplace food item " + foodId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    /** Counts the current user's offers, next actions, and unread notices. */
    static ActionCounts actionCounts() throws Exception {
        Access.requireUser();
        boolean ngo = Session.hasUserType("NGO");
        if (!ngo && !Session.hasUserType("DONOR")) {
            throw new SecurityException("Marketplace counters require an NGO or donor account.");
        }
        String owner = ngo ? "ngo_id" : "donor_id";
        String waiting = ngo ? "WAITING_NGO" : "WAITING_DONOR";
        String next = ngo ? "ACCEPTED" : "PAYMENT_PENDING";
        String sql = "SELECT SUM(status=?), SUM(status=?) FROM marketplace_deals WHERE "
                + owner + "=?";
        int offers;
        int actions;
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, waiting);
            statement.setString(2, next);
            statement.setInt(3, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Unable to load marketplace counters.");
                }
                offers = result.getInt(1);
                actions = result.getInt(2);
            }
        }
        return new ActionCounts(offers, actions, Notifications.unreadCount());
    }

    /** Expires an open deal for admin monitoring and records the required reason. */
    static void forceExpireDeal(int dealId, String reasonText) throws Exception {
        Access.requireAdmin();
        String reason = reasonText == null ? "" : reasonText.trim();
        if (reason.isEmpty() || reason.length() > 200) {
            throw new IllegalArgumentException("Enter a reason of 1 to 200 characters.");
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                if (!isActive(deal.status)) {
                    throw new IllegalStateException("Only an open bargain can be expired.");
                }
                updateStatus(connection, dealId, deal.status, "EXPIRED");
                addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                        "Admin expired this bargain: " + reason);
                Notifications.send(connection, deal.ngoId,
                        "Admin expired your bargain for " + deal.foodName + ".", "DEAL", dealId);
                Notifications.send(connection, deal.donorId,
                        "Admin expired the bargain for " + deal.foodName + ".", "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_FORCE_EXPIRE",
                        "Expired marketplace bargain " + dealId + ": " + reason);
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    /** Returns the current user's deals for receipts, exports, or role tabs. */
    static Deal dealForCurrentUser(int dealId) throws Exception {
        Access.requireUser();
        return myDeals().stream().filter(deal -> deal.id() == dealId).findFirst()
                .orElseThrow(() -> new SecurityException("This bargain belongs to another account."));
    }

    static int startOffer(int foodId, String quantityText, String priceText) throws Exception {
        Access.requireNgo();
        BigDecimal quantity = positiveAmount(quantityText, "Quantity");
        BigDecimal price = nonnegativeAmount(priceText, "Offer per KG");
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                int donorId;
                BigDecimal free;
                String foodName;
                try (PreparedStatement food = connection.prepareStatement(
                        "SELECT id, donor_id, food_name, quantity, status, expiry_time "
                                + "FROM food WHERE id=? FOR UPDATE")) {
                    food.setInt(1, foodId);
                    try (ResultSet result = food.executeQuery()) {
                        if (!result.next() || !"AVAILABLE".equals(result.getString("status"))
                                || result.getTimestamp("expiry_time").getTime() <= System.currentTimeMillis()) {
                            throw new IllegalStateException("This listing is no longer available.");
                        }
                        donorId = result.getInt("donor_id");
                        if (result.wasNull() || donorId <= 0 || donorId == Session.userId()) {
                            throw new IllegalStateException("This listing cannot be purchased.");
                        }
                        foodName = result.getString("food_name");
                        BigDecimal listed = result.getBigDecimal("quantity");
                        free = remainingQuantity(connection, foodId, listed);
                    }
                }
                if (quantity.compareTo(free) > 0) {
                    throw new IllegalArgumentException("Only " + free.toPlainString()
                            + " KG is currently available.");
                }
                int dealId;
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO marketplace_deals (food_id, ngo_id, donor_id, quantity, "
                                + "price_per_kg, admin_commission_percent, status) "
                                + "VALUES (?, ?, ?, ?, ?, ?, 'WAITING_DONOR')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    insert.setInt(1, foodId);
                    insert.setInt(2, Session.userId());
                    insert.setInt(3, donorId);
                    insert.setBigDecimal(4, quantity);
                    insert.setBigDecimal(5, price);
                    insert.setBigDecimal(6, adminMargin(connection));
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new IllegalStateException("The bargain id was not returned.");
                        }
                        dealId = keys.getInt(1);
                    }
                }
                addMessage(connection, dealId, Session.userId(), price,
                        "NGO offered " + money(price) + " per KG for " + quantity + " KG.");
                Notifications.send(connection, donorId, "New bargain offer for " + foodName
                        + ": " + quantity + " KG at " + money(price) + " per KG.", "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_OFFER",
                        "Started a bargain for food item " + foodId + ".");
                connection.commit();
                return dealId;
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    static int buyNow(int foodId, String quantityText) throws Exception {
        Access.requireNgo();
        BigDecimal quantity = positiveAmount(quantityText, "Quantity");
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                int donorId;
                BigDecimal free;
                BigDecimal askingPrice;
                String foodName;
                try (PreparedStatement food = connection.prepareStatement(
                        "SELECT id, donor_id, food_name, quantity, price_per_kg, status, expiry_time "
                                + "FROM food WHERE id=? FOR UPDATE")) {
                    food.setInt(1, foodId);
                    try (ResultSet result = food.executeQuery()) {
                        if (!result.next() || !"AVAILABLE".equals(result.getString("status"))
                                || result.getTimestamp("expiry_time").getTime()
                                <= System.currentTimeMillis()) {
                            throw new IllegalStateException("This listing is no longer available.");
                        }
                        donorId = result.getInt("donor_id");
                        if (result.wasNull() || donorId <= 0 || donorId == Session.userId()) {
                            throw new IllegalStateException("This listing cannot be purchased.");
                        }
                        foodName = result.getString("food_name");
                        askingPrice = result.getBigDecimal("price_per_kg");
                        free = remainingQuantity(connection, foodId, result.getBigDecimal("quantity"));
                    }
                }
                if (quantity.compareTo(free) > 0) {
                    throw new IllegalArgumentException("Only " + free.toPlainString()
                            + " KG is currently available.");
                }
                int dealId;
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO marketplace_deals (food_id, ngo_id, donor_id, quantity, "
                                + "price_per_kg, admin_commission_percent, status) "
                                + "VALUES (?, ?, ?, ?, ?, ?, 'ACCEPTED')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    insert.setInt(1, foodId);
                    insert.setInt(2, Session.userId());
                    insert.setInt(3, donorId);
                    insert.setBigDecimal(4, quantity);
                    insert.setBigDecimal(5, askingPrice);
                    insert.setBigDecimal(6, adminMargin(connection));
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new IllegalStateException("The bargain id was not returned.");
                        }
                        dealId = keys.getInt(1);
                    }
                }
                addMessage(connection, dealId, Session.userId(), askingPrice,
                        "NGO bought at listed price.");
                Notifications.send(connection, donorId, "NGO bought " + quantity
                        + " KG of " + foodName + " at " + money(askingPrice)
                        + " per KG; awaiting payment.", "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_BUY_NOW",
                        "Bought " + quantity + " KG of food item " + foodId
                                + " at the listed price.");
                connection.commit();
                return dealId;
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    static void respond(int dealId, String action, String priceText) throws Exception {
        Access.requireUser();
        String normalizedAction = action == null ? "" : action.trim().toUpperCase();
        BigDecimal price = "COUNTER".equals(normalizedAction)
                ? nonnegativeAmount(priceText, "Counter offer per KG") : null;
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                boolean donor = Session.hasUserType("DONOR");
                boolean ngo = Session.hasUserType("NGO");
                if ((!donor || deal.donorId != Session.userId())
                        && (!ngo || deal.ngoId != Session.userId())) {
                    throw new SecurityException("This bargain belongs to another account.");
                }
                String expected = donor ? "WAITING_DONOR" : "WAITING_NGO";
                if (!expected.equals(deal.status)) {
                    throw new IllegalStateException("This bargain is no longer awaiting your response.");
                }
                int otherUser = donor ? deal.ngoId : deal.donorId;
                String foodName = deal.foodName;
                switch (normalizedAction) {
                    case "ACCEPT" -> {
                        BigDecimal margin = adminMargin(connection);
                        try (PreparedStatement update = connection.prepareStatement(
                                "UPDATE marketplace_deals SET status='ACCEPTED', "
                                        + "admin_commission_percent=? WHERE id=? AND status=?")) {
                            update.setBigDecimal(1, margin);
                            update.setInt(2, dealId);
                            update.setString(3, expected);
                            requireUpdated(update.executeUpdate(), "This bargain has changed.");
                        }
                        addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                                "Offer accepted at " + money(deal.pricePerKg) + " per KG.");
                        Notifications.send(connection, otherUser, "Your bargain for " + foodName
                                + " was accepted at " + money(deal.pricePerKg) + " per KG. "
                                + "Complete checkout from Marketplace.", "DEAL", dealId);
                    }
                    case "COUNTER" -> {
                        String nextStatus = donor ? "WAITING_NGO" : "WAITING_DONOR";
                        try (PreparedStatement update = connection.prepareStatement(
                                "UPDATE marketplace_deals SET price_per_kg=?, status=? "
                                        + "WHERE id=? AND status=?")) {
                            update.setBigDecimal(1, price);
                            update.setString(2, nextStatus);
                            update.setInt(3, dealId);
                            update.setString(4, expected);
                            requireUpdated(update.executeUpdate(), "This bargain has changed.");
                        }
                        addMessage(connection, dealId, Session.userId(), price,
                                (donor ? "Donor" : "NGO") + " countered at "
                                        + money(price) + " per KG.");
                        Notifications.send(connection, otherUser, "New counteroffer for "
                                + foodName + ": " + deal.quantity + " KG at " + money(price)
                                + " per KG.", "DEAL", dealId);
                    }
                    case "REJECT" -> {
                        updateStatus(connection, dealId, expected, "REJECTED");
                        addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                                "Offer declined.");
                        Notifications.send(connection, otherUser, "Your bargain for " + foodName
                                + " was declined.", "DEAL", dealId);
                    }
                    default -> throw new IllegalArgumentException("Choose accept, counter, or reject.");
                }
                ActivityLog.record(connection, Session.userId(), "MARKET_" + normalizedAction,
                        "Updated marketplace bargain " + dealId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    static void cancelOffer(int dealId, String reasonText) throws Exception {
        Access.requireNgo();
        cancelNgoDeal(dealId, reasonText, true);
    }

    static void cancelDeal(int dealId, String reasonText) throws Exception {
        Access.requireNgo();
        cancelNgoDeal(dealId, reasonText, false);
    }

    static void withdrawDeal(int dealId, String reasonText) throws Exception {
        Access.requireDonor();
        String reason = cancellationReason(reasonText);
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                if (deal.donorId != Session.userId() || !isActive(deal.status)) {
                    throw new IllegalStateException(
                            "Only your unpaid marketplace bargains can be withdrawn.");
                }
                updateStatus(connection, dealId, deal.status, "CANCELLED");
                addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                        "Donor withdrew before payment. Reason: " + reason);
                Notifications.send(connection, deal.ngoId, truncateNotification(
                        "The donor withdrew the bargain for " + deal.foodName + " before payment. Reason: "
                                + reason), "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_WITHDRAW_DEAL",
                        "Withdrew marketplace bargain " + dealId + ": " + reason);
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    private static void cancelNgoDeal(int dealId, String reasonText, boolean openOffer)
            throws Exception {
        String reason = cancellationReason(reasonText);
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                boolean allowedStatus = openOffer
                        ? "WAITING_DONOR".equals(deal.status) || "WAITING_NGO".equals(deal.status)
                        : "ACCEPTED".equals(deal.status) || "PAYMENT_PENDING".equals(deal.status);
                if (deal.ngoId != Session.userId() || !allowedStatus) {
                    throw new IllegalStateException(openOffer
                            ? "Only your open offers can be cancelled."
                            : "Only your accepted or payment-pending bargains can be cancelled.");
                }
                updateStatus(connection, dealId, deal.status, "CANCELLED");
                String stage = openOffer ? "bargain" : "accepted bargain";
                addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                        "NGO cancelled the " + stage + ". Reason: " + reason);
                Notifications.send(connection, deal.donorId, truncateNotification(
                        "The NGO cancelled its bargain for " + deal.foodName + ". Reason: "
                                + reason), "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(),
                        openOffer ? "MARKET_CANCEL" : "MARKET_CANCEL_DEAL",
                        "Cancelled marketplace bargain " + dealId + ": " + reason);
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    private static String cancellationReason(String reasonText) {
        String reason = reasonText == null ? "" : reasonText.trim();
        if (reason.isEmpty() || reason.length() > 200) {
            throw new IllegalArgumentException("Enter a reason of 1 to 200 characters.");
        }
        return reason;
    }

    /** Expires all open deals for a food item inside the caller's transaction. */
    static void expireDealsForFood(Connection connection, int foodId) throws Exception {
        List<Integer> dealIds = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM marketplace_deals WHERE food_id=? AND status IN ("
                        + ACTIVE_DEALS + ") ORDER BY id FOR UPDATE")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    dealIds.add(result.getInt(1));
                }
            }
        }
        for (int dealId : dealIds) {
            LockedDeal deal = lockDeal(connection, dealId);
            expireDeal(connection, deal, "Bargain expired because the food expired.");
        }
    }

    /** Expires response and checkout timeouts inside the caller's transaction. */
    static void expireTimedOutDeals(Connection connection) throws Exception {
        List<Integer> dealIds = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM marketplace_deals WHERE "
                        + "(status IN ('WAITING_DONOR','WAITING_NGO') "
                        + "AND updated_at < DATE_SUB(NOW(), INTERVAL 48 HOUR)) OR "
                        + "(status IN ('ACCEPTED','PAYMENT_PENDING') "
                        + "AND updated_at < DATE_SUB(NOW(), INTERVAL 72 HOUR)) "
                        + "ORDER BY id FOR UPDATE");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                dealIds.add(result.getInt(1));
            }
        }
        for (int dealId : dealIds) {
            LockedDeal deal = lockDeal(connection, dealId);
            String reason = timeoutReason(deal);
            if (reason != null) {
                expireDeal(connection, deal, "Bargain expired after the " + reason + ".");
            }
        }
    }

    private static String timeoutReason(LockedDeal deal) {
        long ageMillis = System.currentTimeMillis() - deal.updatedAt.getTime();
        if (("WAITING_DONOR".equals(deal.status) || "WAITING_NGO".equals(deal.status))
                && ageMillis >= 48L * 60 * 60 * 1000) {
            return "48-hour response timeout";
        }
        if (("ACCEPTED".equals(deal.status) || "PAYMENT_PENDING".equals(deal.status))
                && ageMillis >= 72L * 60 * 60 * 1000) {
            return "72-hour completion timeout";
        }
        return null;
    }

    private static void expireDeal(Connection connection, LockedDeal deal, String reason)
            throws Exception {
        updateStatus(connection, deal.id, deal.status, "EXPIRED");
        addMessage(connection, deal.id, deal.donorId, deal.pricePerKg, "System: " + reason);
        String notice = "Marketplace bargain for " + deal.foodName + " expired.";
        Notifications.send(connection, deal.ngoId, notice, "DEAL", deal.id);
        Notifications.send(connection, deal.donorId, notice, "DEAL", deal.id);
    }

    static void checkout(int dealId, String method) throws Exception {
        Access.requireNgo();
        String paymentMethod = method == null ? "" : method.trim().toUpperCase();
        if (!"DEMO_ONLINE".equals(paymentMethod) && !"OFFLINE".equals(paymentMethod)) {
            throw new IllegalArgumentException("Choose a supported demo payment method.");
        }
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                if (deal.ngoId != Session.userId() || !"ACCEPTED".equals(deal.status)) {
                    throw new IllegalStateException("This accepted bargain is not ready for checkout.");
                }
                if ("DEMO_ONLINE".equals(paymentMethod)) {
                    markPaid(connection, deal);
                    Notifications.send(connection, deal.donorId, "Demo online payment recorded for "
                            + deal.foodName + ". No real money was transferred.", "DEAL", dealId);
                } else {
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE marketplace_deals SET status='PAYMENT_PENDING', "
                                    + "payment_method='OFFLINE' WHERE id=? AND status='ACCEPTED'")) {
                        update.setInt(1, dealId);
                        requireUpdated(update.executeUpdate(), "This bargain has changed.");
                    }
                    addMessage(connection, dealId, Session.userId(), deal.pricePerKg,
                            "NGO selected offline payment; donor confirmation is required.");
                    Notifications.send(connection, deal.donorId, "Offline payment is awaiting your "
                            + "confirmation for " + deal.foodName + ".", "DEAL", dealId);
                }
                Notifications.send(connection, deal.ngoId, "Checkout updated for " + deal.foodName
                        + (paymentMethod.equals("DEMO_ONLINE")
                        ? ". Demo payment is complete; no real money was transferred."
                        : ". The donor must confirm offline payment."), "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_CHECKOUT",
                        "Selected " + paymentMethod + " for marketplace bargain " + dealId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    static void confirmOfflinePayment(int dealId) throws Exception {
        Access.requireDonor();
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                LockedDeal deal = lockDeal(connection, dealId);
                if (deal.donorId != Session.userId() || !"PAYMENT_PENDING".equals(deal.status)
                        || !"OFFLINE".equals(deal.paymentMethod)) {
                    throw new IllegalStateException("There is no offline payment to confirm.");
                }
                markPaid(connection, deal);
                Notifications.send(connection, deal.ngoId, "Offline payment was recorded for "
                        + deal.foodName + ".", "DEAL", dealId);
                Notifications.send(connection, deal.donorId, "Offline payment was recorded for "
                        + deal.foodName + ". Your donor proceeds are now visible.", "DEAL", dealId);
                ActivityLog.record(connection, Session.userId(), "MARKET_OFFLINE_PAID",
                        "Confirmed offline payment for marketplace bargain " + dealId + ".");
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    static List<OfferMessage> messages(int dealId) throws Exception {
        Access.requireReady();
        boolean admin = Session.hasRole("ADMIN");
        if (admin) {
            Access.requireAdmin();
        } else {
            Access.requireUser();
        }
        LockedDeal deal;
        try (Connection connection = DB.get()) {
            deal = readDeal(connection, dealId);
        }
        if (deal == null || (!admin
                && Session.userId() != deal.ngoId && Session.userId() != deal.donorId)) {
            throw new SecurityException("This bargain belongs to another account.");
        }
        List<OfferMessage> messages = new ArrayList<>();
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT u.full_name, m.price_per_kg, m.message, m.created_at "
                             + "FROM marketplace_messages m JOIN users u ON u.id=m.sender_id "
                             + "WHERE m.deal_id=? ORDER BY m.id")) {
            statement.setInt(1, dealId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    messages.add(new OfferMessage(result.getString(1), result.getBigDecimal(2),
                            result.getString(3), result.getTimestamp(4)));
                }
            }
        }
        return messages;
    }

    static BigDecimal adminMargin() throws Exception {
        Access.requireAdmin();
        try (Connection connection = DB.get()) {
            return adminMargin(connection);
        }
    }

    static BigDecimal updateAdminMargin(String text) throws Exception {
        Access.requireAdmin();
        BigDecimal margin;
        try {
            margin = new BigDecimal(text == null ? "" : text.trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter a valid commission percentage.", ex);
        }
        if (margin.signum() < 0 || margin.compareTo(MAX_PERCENT) > 0) {
            throw new IllegalArgumentException("Admin commission must be between 0% and 50%.");
        }
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO app_settings (setting_key, setting_value) VALUES "
                             + "('admin_commission_percent', ?) ON DUPLICATE KEY UPDATE "
                             + "setting_value=VALUES(setting_value)")) {
            statement.setString(1, margin.toPlainString());
            statement.executeUpdate();
            ActivityLog.record("MARKET_MARGIN", "Set marketplace commission to "
                    + margin.toPlainString() + "%.");
        }
        return margin;
    }

    static List<Sale> allSales() throws Exception {
        Access.requireAdmin();
        List<Sale> sales = new ArrayList<>();
        String sql = "SELECT d.id, f.food_name, n.full_name, u.full_name, d.quantity, "
                + "d.price_per_kg, d.admin_commission_percent, d.status, d.payment_method, "
                + "d.created_at, CASE WHEN d.status='PAID' THEN d.updated_at END AS paid_at "
                + "FROM marketplace_deals d JOIN food f ON f.id=d.food_id "
                + "JOIN users n ON n.id=d.ngo_id JOIN users u ON u.id=d.donor_id "
                + "ORDER BY d.updated_at DESC";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                sales.add(new Sale(result.getInt(1), result.getString(2), result.getString(3),
                        result.getString(4), result.getBigDecimal(5), result.getBigDecimal(6),
                        result.getBigDecimal(7), result.getString(8), result.getString(9),
                        result.getTimestamp(10), result.getTimestamp(11)));
            }
        }
        return sales;
    }

    /** Reads marketplace deals for the admin ledger. */
    static List<Sale> allDeals() throws Exception {
        Access.requireAdmin();
        return allSales();
    }

    static BigDecimal totalAdminEarnings(List<Sale> sales) {
        return sales.stream().filter(sale -> "PAID".equals(sale.status()))
                .map(Sale::adminEarnings).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal totalDonorEarnings(List<Deal> deals) {
        return deals.stream().filter(deal -> "PAID".equals(deal.status()))
                .map(Deal::donorEarnings).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static String money(BigDecimal amount) {
        return "Rs. " + (amount == null ? BigDecimal.ZERO : amount)
                .setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static BigDecimal adminMargin(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT setting_value FROM app_settings WHERE setting_key='admin_commission_percent'");
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new IllegalStateException("Marketplace commission setting is missing.");
            }
            try {
                return new BigDecimal(result.getString(1)).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException ex) {
                throw new IllegalStateException("Marketplace commission setting is invalid.", ex);
            }
        }
    }

    /** Locks one available listing owned by the current donor. */
    private static void lockOwnedListing(Connection connection, int foodId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM food WHERE id=? AND donor_id=? AND status='AVAILABLE' FOR UPDATE")) {
            statement.setInt(1, foodId);
            statement.setInt(2, Session.userId());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("This available listing does not belong to you.");
                }
            }
        }
    }

    /** Rejects a listing change while an open bargain reserves any quantity. */
    private static void ensureNoOpenDeal(Connection connection, int foodId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM marketplace_deals WHERE food_id=? AND status IN ("
                        + ACTIVE_DEALS + ") LIMIT 1 FOR UPDATE")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    throw new IllegalStateException(
                            "This listing cannot change while an open bargain exists.");
                }
            }
        }
    }

    /** Checks whether a deal reserves food or awaits payment. */
    private static boolean isActive(String status) {
        return "WAITING_DONOR".equals(status) || "WAITING_NGO".equals(status)
                || "ACCEPTED".equals(status) || "PAYMENT_PENDING".equals(status);
    }

    private static BigDecimal positiveAmount(String text, String label) {
        BigDecimal value = amount(text, label);
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(label + " must be greater than zero.");
        }
        return value;
    }

    private static BigDecimal nonnegativeAmount(String text, String label) {
        BigDecimal value = amount(text, label);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(label + " cannot be negative.");
        }
        return value;
    }

    private static BigDecimal amount(String text, String label) {
        BigDecimal value;
        try {
            value = new BigDecimal(text == null ? "" : text.trim())
                    .setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " must be a valid amount.", ex);
        }
        if (value.precision() > 10) {
            throw new IllegalArgumentException(label + " is too large.");
        }
        return value;
    }

    private static BigDecimal remainingQuantity(Connection connection, int foodId,
                                                BigDecimal listed) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COALESCE(SUM(quantity),0) FROM marketplace_deals "
                        + "WHERE food_id=? AND status IN (" + ACTIVE_DEALS + ")")) {
            statement.setInt(1, foodId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Unable to check reserved quantity.");
                }
                return listed.subtract(result.getBigDecimal(1)).max(BigDecimal.ZERO)
                        .setScale(2, RoundingMode.HALF_UP);
            }
        }
    }

    private static LockedDeal lockDeal(Connection connection, int dealId) throws Exception {
        LockedDeal deal = readDeal(connection, dealId, true);
        if (deal == null) {
            throw new IllegalArgumentException("Bargain was not found.");
        }
        return deal;
    }

    private static LockedDeal readDeal(Connection connection, int dealId) throws Exception {
        return readDeal(connection, dealId, false);
    }

    private static LockedDeal readDeal(Connection connection, int dealId, boolean lock)
            throws Exception {
        String sql = "SELECT d.id, d.food_id, d.ngo_id, d.donor_id, d.quantity, d.price_per_kg, "
                + "d.admin_commission_percent, d.status, d.payment_method, d.updated_at, f.food_name "
                + "FROM marketplace_deals d JOIN food f ON f.id=d.food_id WHERE d.id=?"
                + (lock ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, dealId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? new LockedDeal(result.getInt("id"), result.getInt("food_id"),
                        result.getInt("ngo_id"), result.getInt("donor_id"),
                        result.getBigDecimal("quantity"), result.getBigDecimal("price_per_kg"),
                        result.getBigDecimal("admin_commission_percent"), result.getString("status"),
                        result.getString("payment_method"), result.getString("food_name"),
                        result.getTimestamp("updated_at")) : null;
            }
        }
    }

    private static void markPaid(Connection connection, LockedDeal deal) throws Exception {
        try (PreparedStatement food = connection.prepareStatement(
                "UPDATE food SET "
                        + "status=CASE WHEN quantity-?<=0 THEN 'COMPLETED' ELSE 'AVAILABLE' END, "
                        + "quantity=quantity-? "
                        + "WHERE id=? AND status='AVAILABLE' AND quantity>=?");
             PreparedStatement update = connection.prepareStatement(
                     "UPDATE marketplace_deals SET status='PAID' WHERE id=? "
                             + "AND status IN ('ACCEPTED','PAYMENT_PENDING')")) {
            food.setBigDecimal(1, deal.quantity);
            food.setBigDecimal(2, deal.quantity);
            food.setInt(3, deal.foodId);
            food.setBigDecimal(4, deal.quantity);
            requireUpdated(food.executeUpdate(), "The listing no longer has enough available food.");
            update.setInt(1, deal.id);
            requireUpdated(update.executeUpdate(), "This bargain has already been paid or changed.");
        }
        addMessage(connection, deal.id, Session.userId(), deal.pricePerKg,
                "Payment recorded at " + money(deal.pricePerKg.multiply(deal.quantity))
                        + ". Platform commission " + deal.commissionPercent.toPlainString()
                        + "%; donor proceeds " + money(deal.donorEarnings()) + ".");
    }

    private static void updateStatus(Connection connection, int dealId, String expected,
                                     String next) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE marketplace_deals SET status=? WHERE id=? AND status=?")) {
            statement.setString(1, next);
            statement.setInt(2, dealId);
            statement.setString(3, expected);
            requireUpdated(statement.executeUpdate(), "This bargain has changed.");
        }
    }

    private static void addMessage(Connection connection, int dealId, int senderId,
                                   BigDecimal price, String message) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO marketplace_messages (deal_id, sender_id, price_per_kg, message) "
                        + "VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, dealId);
            statement.setInt(2, senderId);
            statement.setBigDecimal(3, price);
            statement.setString(4, message);
            statement.executeUpdate();
        }
    }

    private static void requireUpdated(int count, String message) {
        if (count != 1) {
            throw new IllegalStateException(message);
        }
    }

    record Listing(int id, String name, String type, BigDecimal quantity,
                   BigDecimal pricePerKg, Timestamp expiry, String donorName) {
        BigDecimal total() {
            return pricePerKg.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        }
    }

    record DonorListing(int id, String name, String type, BigDecimal quantity,
                        BigDecimal pricePerKg, String status, Timestamp expiry, int openDeals) {
    }

    record ActionCounts(int waitingOffers, int nextActions, int unreadNotifications) {
    }

    record Deal(int id, String foodName, String type, BigDecimal quantity, BigDecimal askingPrice,
                BigDecimal pricePerKg, BigDecimal commissionPercent, String status,
                String paymentMethod, String ngoName, String donorName, Timestamp createdAt) {
        BigDecimal total() {
            return pricePerKg.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal adminEarnings() {
            return total().multiply(commissionPercent)
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        }

        BigDecimal donorEarnings() {
            return total().subtract(adminEarnings()).setScale(2, RoundingMode.HALF_UP);
        }
    }

    record OfferMessage(String sender, BigDecimal pricePerKg, String message, Timestamp createdAt) {
    }

    record Sale(int id, String foodName, String ngoName, String donorName, BigDecimal quantity,
                BigDecimal pricePerKg, BigDecimal commissionPercent, String status,
                String paymentMethod, Timestamp createdAt, Timestamp paidAt) {
        BigDecimal total() {
            return quantity.multiply(pricePerKg).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal adminEarnings() {
            return total().multiply(commissionPercent)
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        }

        BigDecimal donorEarnings() {
            return total().subtract(adminEarnings()).setScale(2, RoundingMode.HALF_UP);
        }
    }

    private record LockedDeal(int id, int foodId, int ngoId, int donorId, BigDecimal quantity,
                              BigDecimal pricePerKg, BigDecimal commissionPercent, String status,
                              String paymentMethod, String foodName, Timestamp updatedAt) {
        BigDecimal donorEarnings() {
            BigDecimal total = pricePerKg.multiply(quantity);
            return total.subtract(total.multiply(commissionPercent)
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP))
                    .setScale(2, RoundingMode.HALF_UP);
        }
    }
}
