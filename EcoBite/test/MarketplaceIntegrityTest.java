import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** Verifies marketplace schema integrity after SchemaUpdater has run. */
public final class MarketplaceIntegrityTest {
    private MarketplaceIntegrityTest() {
    }

    public static void main(String[] args) throws Exception {
        try (Connection connection = DB.get()) {
            if (args.length > 0 && "migration".equals(args[0])) {
                checkMigrationPreservesRows(connection);
                System.out.println("PASS: DOUBLE-to-DECIMAL migration preserves rows and rounds to two places");
                return;
            }
            checkQuantityType(connection);
            DatabaseMetaData metadata = connection.getMetaData();
            checkRestricted(metadata, connection.getCatalog(), "marketplace_deals", "food_id");
            checkRestricted(metadata, connection.getCatalog(), "marketplace_deals", "ngo_id");
            checkRestricted(metadata, connection.getCatalog(), "marketplace_deals", "donor_id");
            checkRestricted(metadata, connection.getCatalog(), "marketplace_messages", "deal_id");
            checkRestricted(metadata, connection.getCatalog(), "marketplace_messages", "sender_id");
            if (supportsCheckConstraints(connection)) {
                checkCheckConstraints(connection);
                checkNegativeFoodQuantityRejected(connection);
            }
        }
        System.out.println("PASS: marketplace quantity precision, foreign-key rules, and CHECK constraints");
    }

    private static void checkMigrationPreservesRows(Connection connection) throws Exception {
        require("ecobite_scratch".equals(connection.getCatalog()),
                "migration probe may run only on ecobite_scratch");
        long originalCount = foodCount(connection);
        java.math.BigDecimal originalTotal = roundedFoodTotal(connection);
        String foodName = "T2-migration-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            if (supportsCheckConstraints(connection)) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("ALTER TABLE food DROP CHECK chk_food_quantity_nonnegative");
                }
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE food MODIFY quantity DOUBLE NOT NULL");
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO food (food_name, quantity, type, prepared_time, expiry_time, status) "
                            + "VALUES (?, 1.236, 'HUMAN', NOW(), "
                            + "DATE_ADD(NOW(), INTERVAL 1 HOUR), 'AVAILABLE')")) {
                insert.setString(1, foodName);
                insert.executeUpdate();
            }
            SchemaUpdater.update();
            SchemaUpdater.update();
            checkQuantityType(connection);
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT quantity FROM food WHERE food_name=?")) {
                select.setString(1, foodName);
                try (ResultSet result = select.executeQuery()) {
                    require(result.next()
                                    && result.getBigDecimal(1).compareTo(
                                    new java.math.BigDecimal("1.24")) == 0,
                            "legacy DOUBLE quantity must round to DECIMAL cents");
                }
            }
            require(foodCount(connection) == originalCount + 1,
                    "food row count must be preserved during migration");
            require(roundedFoodTotal(connection).compareTo(
                            originalTotal.add(new java.math.BigDecimal("1.24"))) == 0,
                    "pre-existing rounded food quantities must be preserved");
        } finally {
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM food WHERE food_name=?")) {
                delete.setString(1, foodName);
                delete.executeUpdate();
            }
            SchemaUpdater.update();
        }
        require(foodCount(connection) == originalCount,
                "migration probe food row must be removed");
    }

    private static long foodCount(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM food")) {
            result.next();
            return result.getLong(1);
        }
    }

    private static java.math.BigDecimal roundedFoodTotal(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT COALESCE(SUM(CAST(ROUND(quantity,2) AS DECIMAL(12,2))),0.00) "
                             + "FROM food")) {
            result.next();
            return result.getBigDecimal(1).setScale(2);
        }
    }

    private static void checkQuantityType(Connection connection) throws Exception {
        try (ResultSet columns = connection.getMetaData().getColumns(
                connection.getCatalog(), null, "food", "quantity")) {
            require(columns.next()
                            && "DECIMAL".equalsIgnoreCase(columns.getString("TYPE_NAME"))
                            && columns.getInt("COLUMN_SIZE") == 12
                            && columns.getInt("DECIMAL_DIGITS") == 2,
                    "food.quantity must be DECIMAL(12,2)");
        }
    }

    private static void checkRestricted(DatabaseMetaData metadata, String catalog,
                                        String table, String column) throws Exception {
        boolean found = false;
        try (ResultSet keys = metadata.getImportedKeys(catalog, null, table)) {
            while (keys.next()) {
                if (column.equalsIgnoreCase(keys.getString("FKCOLUMN_NAME"))) {
                    short rule = keys.getShort("DELETE_RULE");
                    found = rule == DatabaseMetaData.importedKeyRestrict
                            || rule == DatabaseMetaData.importedKeyNoAction;
                    break;
                }
            }
        }
        require(found, table + "." + column + " must use ON DELETE RESTRICT");
    }

    private static boolean supportsCheckConstraints(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT VERSION()")) {
            if (!result.next()) {
                throw new IllegalStateException("Database version was not returned.");
            }
            String version = result.getString(1);
            String numeric = version.split("[- ]", 2)[0];
            String[] parts = numeric.split("\\.");
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
            if (version.toLowerCase().contains("mariadb")) {
                return major > 10 || major == 10 && minor >= 2;
            }
            return major > 8 || major == 8 && (minor > 0 || patch >= 16);
        }
    }

    private static void checkCheckConstraints(Connection connection) throws Exception {
        String sql = "SELECT COUNT(DISTINCT CONSTRAINT_NAME) "
                + "FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=DATABASE() "
                + "AND CONSTRAINT_TYPE='CHECK' AND CONSTRAINT_NAME IN "
                + "('chk_food_quantity_nonnegative','chk_food_price_nonnegative',"
                + "'chk_market_deal_quantity_positive','chk_market_deal_price_nonnegative',"
                + "'chk_market_deal_commission_range')";
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            require(result.next() && result.getInt(1) == 5,
                    "all expected CHECK constraints must be installed");
        }
    }

    private static void checkNegativeFoodQuantityRejected(Connection connection)
            throws Exception {
        String name = "T2-check-" + UUID.randomUUID().toString().substring(0, 8);
        boolean rejected = false;
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO food (food_name, quantity, type, prepared_time, expiry_time, status) "
                        + "VALUES (?, -1, 'HUMAN', NOW(), DATE_ADD(NOW(), INTERVAL 1 HOUR), "
                        + "'AVAILABLE')")) {
            insert.setString(1, name);
            try {
                insert.executeUpdate();
            } catch (SQLException ex) {
                boolean integrityFailure = ex.getErrorCode() == 3819
                        || ex.getSQLState() != null && ex.getSQLState().startsWith("23");
                if (!integrityFailure) {
                    throw ex;
                }
                rejected = true;
            }
        } finally {
            if (!rejected) {
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM food WHERE food_name=?")) {
                    delete.setString(1, name);
                    delete.executeUpdate();
                }
            }
        }
        require(rejected, "negative food quantity must be rejected");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("FAIL: " + message);
        }
    }
}
