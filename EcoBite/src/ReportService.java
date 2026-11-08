import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Reads the date-bounded totals and top groups used by administrator reports. */
final class ReportService {
    private ReportService() {
    }

    /** Builds report data for the inclusive date range. */
    static Snapshot load(LocalDate start, LocalDate end) throws Exception {
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("The report date range is invalid.");
        }
        Timestamp startAt = Timestamp.valueOf(start.atStartOfDay());
        Timestamp endAt = Timestamp.valueOf(end.plusDays(1).atStartOfDay());
        try (Connection connection = DB.get()) {
            double added = sum(connection,
                    "SELECT COALESCE(SUM(quantity),0) FROM food WHERE prepared_time>=? AND prepared_time<?",
                    startAt, endAt);
            double delivered = sum(connection,
                    "SELECT COALESCE(SUM(f.quantity),0) FROM requests r "
                            + "JOIN food f ON f.id=r.food_id WHERE r.status='COMPLETED' "
                            + "AND r.receiver_name<>'SHELTER' AND r.created_at>=? AND r.created_at<?",
                    startAt, endAt);
            double shelter = sum(connection,
                    "SELECT COALESCE(SUM(f.quantity),0) FROM requests r "
                            + "JOIN food f ON f.id=r.food_id WHERE r.status='COMPLETED' "
                            + "AND r.receiver_name='SHELTER' AND r.created_at>=? AND r.created_at<?",
                    startAt, endAt);
            double discarded = sum(connection,
                    "SELECT COALESCE(SUM(quantity),0) FROM food "
                            + "WHERE status='DISCARDED' AND prepared_time>=? AND prepared_time<?",
                    startAt, endAt);
            List<Entry> topNgos = top(connection,
                    "SELECT r.organization, COALESCE(SUM(f.quantity),0) AS total "
                            + "FROM requests r JOIN food f ON f.id=r.food_id "
                            + "WHERE r.status='COMPLETED' AND r.receiver_name<>'SHELTER' "
                            + "AND r.created_at>=? AND r.created_at<? "
                            + "GROUP BY r.organization ORDER BY total DESC LIMIT 5",
                    startAt, endAt);
            List<Entry> topDonors = top(connection,
                    "SELECT COALESCE(NULLIF(u.organization,''),u.full_name,u.username) AS donor, "
                            + "COALESCE(SUM(f.quantity),0) AS total FROM food f "
                            + "JOIN users u ON u.id=f.donor_id WHERE f.prepared_time>=? "
                            + "AND f.prepared_time<? GROUP BY u.id ORDER BY total DESC LIMIT 5",
                    startAt, endAt);
            return new Snapshot(added, delivered, shelter, discarded, topNgos, topDonors);
        }
    }

    /** Reads one aggregate value for the selected date range. */
    private static double sum(Connection connection, String sql, Timestamp start, Timestamp end)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, start);
            statement.setTimestamp(2, end);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getDouble(1) : 0;
            }
        }
    }

    /** Reads a top-five grouping for the selected date range. */
    private static List<Entry> top(Connection connection, String sql, Timestamp start, Timestamp end)
            throws Exception {
        List<Entry> entries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, start);
            statement.setTimestamp(2, end);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(new Entry(result.getString(1), result.getDouble(2)));
                }
            }
        }
        return entries;
    }

    /** Stores one name and quantity in a top report. */
    static final class Entry {
        final String name;
        final double quantity;

        Entry(String name, double quantity) {
            this.name = name;
            this.quantity = quantity;
        }
    }

    /** Stores the report totals and top groups. */
    static final class Snapshot {
        final double added;
        final double delivered;
        final double shelter;
        final double discarded;
        final List<Entry> ngos;
        final List<Entry> donors;

        Snapshot(double added, double delivered, double shelter, double discarded,
                 List<Entry> ngos, List<Entry> donors) {
            this.added = added;
            this.delivered = delivered;
            this.shelter = shelter;
            this.discarded = discarded;
            this.ngos = List.copyOf(ngos);
            this.donors = List.copyOf(donors);
        }
    }
}
