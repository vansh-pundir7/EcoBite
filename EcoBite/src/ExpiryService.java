import javax.swing.Timer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/** Checks for expired human food on one shared Swing timer. */
final class ExpiryService {

    private static Timer timer;

    /** Prevents creating instances of this utility class. */
    private ExpiryService() {
    }

    /** Starts the app-wide expiry check once, on the Swing event thread. */
    static void start() {
        if (timer == null) {
            timer = new Timer(5000, event -> checkExpiredFood());
            timer.start();
        }
    }

    /** Moves expired available human food to review and reports database errors. */
    static void checkExpiredFood() {
        try (Connection connection = DB.get()) {
            connection.setAutoCommit(false);
            try {
                List<Integer> expiredFoodIds = new ArrayList<>();
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT id FROM food WHERE type='HUMAN' AND status='AVAILABLE' "
                                + "AND expiry_time<NOW() ORDER BY id FOR UPDATE");
                     ResultSet result = select.executeQuery()) {
                    while (result.next()) {
                        expiredFoodIds.add(result.getInt(1));
                    }
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE food SET status='ANIMAL_REVIEW' "
                                + "WHERE id=? AND type='HUMAN' AND status='AVAILABLE'")) {
                    for (int foodId : expiredFoodIds) {
                        MarketplaceService.expireDealsForFood(connection, foodId);
                        update.setInt(1, foodId);
                        if (update.executeUpdate() != 1) {
                            throw new IllegalStateException(
                                    "Expired food changed before its review status was saved.");
                        }
                    }
                }
                MarketplaceService.expireTimedOutDeals(connection);
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        } catch (Exception ex) {
            System.err.println("EcoBite expiry check failed: " + ex.getMessage());
        }
    }
}
