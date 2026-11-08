import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Adds validated food and links donor-owned food to the signed-in donor. */
final class FoodService {
    private FoodService() {
    }

    /** Lists every available food item regardless of which role added it. */
    static List<AvailableListing> availableFood() throws Exception {
        return availableFood(null);
    }

    /** Lists available human food for NGO requests. */
    static List<AvailableListing> availableHumanFood() throws Exception {
        return availableFood("HUMAN");
    }

    /** Lists human food that is not already reserved by a marketplace bargain. */
    static List<AvailableListing> availableHumanFoodForRequest() throws Exception {
        return availableFood("HUMAN", true);
    }

    /** Lists available animal food for the shared inventory. */
    static List<AvailableListing> availableAnimalFood() throws Exception {
        return availableFood("ANIMAL");
    }

    private static List<AvailableListing> availableFood(String type) throws Exception {
        return availableFood(type, false);
    }

    private static List<AvailableListing> availableFood(String type, boolean excludeBargains)
            throws Exception {
        Access.requireReady();
        List<AvailableListing> listings = new ArrayList<>();
        String reserved = "COALESCE((SELECT SUM(d.quantity) FROM marketplace_deals d "
                + "WHERE d.food_id=f.id AND d.status IN "
                + "('WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING')),0)";
        String sql = "SELECT f.id, f.food_name, f.quantity-" + reserved
                + " AS quantity, f.type, f.expiry_time FROM food f "
                + "WHERE f.status='AVAILABLE' "
                + (type == null ? "AND f.type IN ('HUMAN', 'ANIMAL') " : "AND f.type=? ")
                + (excludeBargains ? "AND NOT EXISTS (SELECT 1 FROM marketplace_deals d "
                        + "WHERE d.food_id=f.id AND d.status IN "
                        + "('WAITING_DONOR','WAITING_NGO','ACCEPTED','PAYMENT_PENDING')) " : "")
                + "AND f.quantity-" + reserved + ">0 "
                + "ORDER BY CASE WHEN f.type='HUMAN' THEN 0 ELSE 1 END, f.expiry_time";
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (type != null) {
                statement.setString(1, type);
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    listings.add(new AvailableListing(result.getInt("id"),
                            result.getString("food_name"), result.getBigDecimal("quantity"),
                            result.getString("type"), result.getTimestamp("expiry_time")));
                }
            }
        }
        return listings;
    }

    /** Saves food for an administrator or donor and records the change. */
    static int add(String name, String quantityText, String type, String hoursText) throws Exception {
        return add(name, quantityText, type, hoursText, "0");
    }

    /** Saves food and its optional donor-set marketplace price. */
    static int add(String name, String quantityText, String type, String hoursText,
                   String pricePerKgText) throws Exception {
        String foodType = type == null ? "" : type.trim().toUpperCase();
        int donorId;
        if (Session.hasRole("ADMIN")) {
            Access.requireAdmin();
            donorId = 0;
        } else {
            Access.requireDonor();
            donorId = Session.userId();
        }
        String foodName = name == null ? "" : name.trim();
        String error = Validator.foodName(foodName);
        if (error == null) {
            error = Validator.quantity(quantityText);
        }
        if (error == null) {
            error = Validator.pricePerKg(pricePerKgText);
        }
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        BigDecimal quantity = new BigDecimal(quantityText.trim())
                .setScale(2, RoundingMode.HALF_UP);
        if (quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be at least 0.01 KG.");
        }
        double pricePerKg = Double.parseDouble(pricePerKgText.trim());
        double hours;
        try {
            hours = Double.parseDouble(hoursText.trim());
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Expiry time must be a number of hours.", ex);
        }
        if (!Double.isFinite(hours) || hours <= 0 || hours > 8760) {
            throw new IllegalArgumentException(
                    "Expiry time must be greater than 0 and no more than 8,760 hours.");
        }
        if (!foodType.equals("HUMAN") && !foodType.equals("ANIMAL")) {
            throw new IllegalArgumentException("Choose a valid food type.");
        }
        try (Connection connection = DB.get();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO food (food_name, quantity, type, prepared_time, expiry_time, "
                             + "status, donor_id, price_per_kg) "
                             + "VALUES (?, ?, ?, ?, ?, 'AVAILABLE', ?, ?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false);
            try {
                Timestamp now = new Timestamp(System.currentTimeMillis());
                statement.setString(1, foodName);
                statement.setBigDecimal(2, quantity);
                statement.setString(3, foodType);
                statement.setTimestamp(4, now);
                statement.setTimestamp(5, new Timestamp(now.getTime() + (long) (hours * 3_600_000)));
                if (donorId > 0) {
                    statement.setInt(6, donorId);
                } else {
                    statement.setNull(6, java.sql.Types.INTEGER);
                }
                statement.setDouble(7, pricePerKg);
                statement.executeUpdate();
                try (java.sql.ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("The food id was not returned.");
                    }
                    int foodId = keys.getInt(1);
                    ActivityLog.record(connection, Session.userId(), "FOOD_ADDED",
                            "Added food donation: " + foodName + ".");
                    connection.commit();
                    return foodId;
                }
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    record AvailableListing(int id, String name, BigDecimal quantity, String type, Timestamp expiry) {
    }
}
