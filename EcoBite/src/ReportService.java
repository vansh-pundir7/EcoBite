import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

    /** Loads the shared marketplace metrics used by earnings and reports screens. */
    static MarketplaceSnapshot marketplaceEarnings(LocalDate start, LocalDate end)
            throws Exception {
        Access.requireAdmin();
        if (start != null && end != null && end.isBefore(start)) {
            throw new IllegalArgumentException("The marketplace date range is invalid.");
        }
        LocalDate today = LocalDate.now();
        LocalDate chartStart = today.minusDays(29);
        Map<LocalDate, BigDecimal> daily = new TreeMap<>();
        for (int day = 0; day < 30; day++) {
            daily.put(chartStart.plusDays(day), BigDecimal.ZERO);
        }
        Map<String, PartyAccumulator> donors = new HashMap<>();
        Map<String, PartyAccumulator> ngos = new HashMap<>();
        List<MarketplaceService.Sale> deals = new ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal commission = BigDecimal.ZERO;
        BigDecimal proceeds = BigDecimal.ZERO;
        BigDecimal earnedToday = BigDecimal.ZERO;
        BigDecimal earnedThisMonth = BigDecimal.ZERO;
        BigDecimal pendingCommission = BigDecimal.ZERO;
        int paidDeals = 0;
        int unbalancedDeals = 0;
        for (MarketplaceService.Sale sale : MarketplaceService.allSales()) {
            boolean paid = "PAID".equals(sale.status());
            if (isPending(sale.status())) {
                pendingCommission = pendingCommission.add(sale.adminEarnings());
            }
            LocalDate paidDate = null;
            if (paid) {
                if (sale.paidAt() == null) {
                    throw new IllegalStateException("Paid marketplace deal " + sale.id()
                            + " has no payment timestamp.");
                }
                paidDate = sale.paidAt().toLocalDateTime().toLocalDate();
                BigDecimal earned = sale.adminEarnings();
                if (paidDate.equals(today)) {
                    earnedToday = earnedToday.add(earned);
                }
                if (paidDate.getYear() == today.getYear()
                        && paidDate.getMonth() == today.getMonth()) {
                    earnedThisMonth = earnedThisMonth.add(earned);
                }
                if (!paidDate.isBefore(chartStart) && !paidDate.isAfter(today)) {
                    daily.merge(paidDate, earned, BigDecimal::add);
                }
            }
            LocalDate reportDate = paid ? paidDate
                    : sale.createdAt().toLocalDateTime().toLocalDate();
            if ((start == null || !reportDate.isBefore(start))
                    && (end == null || !reportDate.isAfter(end))) {
                deals.add(sale);
                if (paid) {
                    BigDecimal saleGross = sale.total();
                    BigDecimal saleCommission = sale.adminEarnings();
                    BigDecimal donorEarnings = sale.donorEarnings();
                    gross = gross.add(saleGross);
                    commission = commission.add(saleCommission);
                    proceeds = proceeds.add(donorEarnings);
                    paidDeals++;
                    accumulate(ngos, sale.ngoName(), saleGross);
                    accumulate(donors, sale.donorName(), donorEarnings);
                    if (saleGross.compareTo(saleCommission.add(donorEarnings)) != 0) {
                        unbalancedDeals++;
                    }
                }
            }
        }
        BigDecimal averageRate = gross.signum() == 0 ? BigDecimal.ZERO.setScale(2)
                : commission.multiply(new BigDecimal("100"))
                .divide(gross, 2, RoundingMode.HALF_UP);
        BigDecimal difference = gross.subtract(commission.add(proceeds))
                .setScale(2, RoundingMode.HALF_UP);
        List<DayTotal> dailyTotals = daily.entrySet().stream()
                .map(entry -> new DayTotal(entry.getKey(), entry.getValue()))
                .toList();
        return new MarketplaceSnapshot(gross, commission, proceeds, earnedToday,
                earnedThisMonth, pendingCommission, averageRate, MarketplaceService.adminMargin(),
                paidDeals, difference, unbalancedDeals, deals, dailyTotals,
                topParties(donors), topParties(ngos));
    }

    private static boolean isPending(String status) {
        return "ACCEPTED".equals(status) || "PAYMENT_PENDING".equals(status);
    }

    private static void accumulate(Map<String, PartyAccumulator> parties, String name,
                                   BigDecimal amount) {
        PartyAccumulator totals = parties.computeIfAbsent(name, PartyAccumulator::new);
        totals.amount = totals.amount.add(amount);
        totals.paidDeals++;
    }

    private static List<PartyTotal> topParties(Map<String, PartyAccumulator> parties) {
        return parties.values().stream().map(PartyAccumulator::toReport)
                .sorted(Comparator.comparing(PartyTotal::amount).reversed()
                        .thenComparing(PartyTotal::name, String.CASE_INSENSITIVE_ORDER))
                .limit(5).toList();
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

    record MarketplaceSnapshot(BigDecimal gross, BigDecimal commission,
                               BigDecimal donorProceeds, BigDecimal earnedToday,
                               BigDecimal earnedThisMonth, BigDecimal pendingCommission,
                               BigDecimal averageCommissionRate, BigDecimal currentCommissionRate,
                               int paidDeals, BigDecimal reconciliationDifference,
                               int unbalancedDeals, List<MarketplaceService.Sale> deals,
                               List<DayTotal> last30Days, List<PartyTotal> topDonors,
                               List<PartyTotal> topNgos) {
        MarketplaceSnapshot {
            deals = List.copyOf(deals);
            last30Days = List.copyOf(last30Days);
            topDonors = List.copyOf(topDonors);
            topNgos = List.copyOf(topNgos);
        }
    }

    record DayTotal(LocalDate date, BigDecimal amount) {
    }

    record PartyTotal(String name, BigDecimal amount, int paidDeals) {
    }

    private static final class PartyAccumulator {
        private final String name;
        private BigDecimal amount = BigDecimal.ZERO;
        private int paidDeals;

        private PartyAccumulator(String name) {
            this.name = name;
        }

        private PartyTotal toReport() {
            return new PartyTotal(name, amount, paidDeals);
        }
    }
}
