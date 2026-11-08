import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;

/** Adds validated food and links donor-owned food to the signed-in donor. */
final class FoodService {
    private FoodService() {
    }

    /** Saves food for an administrator or donor and records the change. */
    static int add(String name, String quantityText, String type, String hoursText) throws Exception {
        String foodType = type == null ? "" : type.trim().toUpperCase();
        int donorId;
        if (Session.hasRole("ADMIN")) {
            Access.requireAdmin();
            donorId = 0;
        } else {
            Access.requireDonor();
            if (!"HUMAN".equals(foodType)) {
                throw new SecurityException("Donors can add human food only.");
            }
            donorId = Session.userId();
        }
        String foodName = name == null ? "" : name.trim();
        String error = Validator.foodName(foodName);
        if (error == null) {
            error = Validator.quantity(quantityText);
        }
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        double quantity = Double.parseDouble(quantityText.trim());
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
                             + "status, donor_id) VALUES (?, ?, ?, ?, ?, 'AVAILABLE', ?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            connection.setAutoCommit(false);
            try {
                Timestamp now = new Timestamp(System.currentTimeMillis());
                statement.setString(1, foodName);
                statement.setDouble(2, quantity);
                statement.setString(3, foodType);
                statement.setTimestamp(4, now);
                statement.setTimestamp(5, new Timestamp(now.getTime() + (long) (hours * 3_600_000)));
                if (donorId > 0) {
                    statement.setInt(6, donorId);
                } else {
                    statement.setNull(6, java.sql.Types.INTEGER);
                }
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
}
