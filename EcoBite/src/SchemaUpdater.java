import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adds the multi-role schema without removing existing data. */
final class SchemaUpdater {
    private SchemaUpdater() {
    }

    /** Applies missing tables, columns, indexes, and foreign keys safely. */
    static void update() throws Exception {
        try (Connection connection = DB.get()) {
            addColumn(connection, "users", "role",
                    "ALTER TABLE users ADD COLUMN role VARCHAR(10) NOT NULL DEFAULT 'USER'");
            addColumn(connection, "users", "user_type",
                    "ALTER TABLE users ADD COLUMN user_type VARCHAR(10) NULL");
            addColumn(connection, "users", "full_name",
                    "ALTER TABLE users ADD COLUMN full_name VARCHAR(50) NOT NULL DEFAULT ''");
            addColumn(connection, "users", "organization",
                    "ALTER TABLE users ADD COLUMN organization VARCHAR(100) NOT NULL DEFAULT ''");
            addColumn(connection, "users", "phone",
                    "ALTER TABLE users ADD COLUMN phone VARCHAR(10) NOT NULL DEFAULT ''");
            addColumn(connection, "users", "email",
                    "ALTER TABLE users ADD COLUMN email VARCHAR(254) NOT NULL DEFAULT ''");
            addColumn(connection, "users", "is_active",
                    "ALTER TABLE users ADD COLUMN is_active TINYINT(1) NOT NULL DEFAULT 1");
            addColumn(connection, "users", "must_change_password",
                    "ALTER TABLE users ADD COLUMN must_change_password TINYINT(1) NOT NULL DEFAULT 0");
            addColumn(connection, "users", "created_at",
                    "ALTER TABLE users ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP");
            addColumn(connection, "users", "last_login",
                    "ALTER TABLE users ADD COLUMN last_login DATETIME NULL");

            addColumn(connection, "food", "donor_id",
                    "ALTER TABLE food ADD COLUMN donor_id INT NULL");
            addColumn(connection, "food", "price_per_kg",
                    "ALTER TABLE food ADD COLUMN price_per_kg DECIMAL(10,2) NOT NULL DEFAULT 0.00");
            migrateFoodQuantity(connection);
            addColumn(connection, "requests", "user_id",
                    "ALTER TABLE requests ADD COLUMN user_id INT NULL");
            addColumn(connection, "requests", "admin_note",
                    "ALTER TABLE requests ADD COLUMN admin_note VARCHAR(255) NULL");

            execute(connection, "CREATE TABLE IF NOT EXISTS activity_log ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id INT NULL, "
                    + "action VARCHAR(40) NOT NULL, details VARCHAR(500) NOT NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "INDEX idx_activity_created (created_at), INDEX idx_activity_user (user_id), "
                    + "CONSTRAINT fk_activity_user FOREIGN KEY (user_id) REFERENCES users(id) "
                    + "ON DELETE SET NULL)");
            execute(connection, "CREATE TABLE IF NOT EXISTS notifications ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id INT NOT NULL, "
                    + "message VARCHAR(255) NOT NULL, is_read TINYINT(1) NOT NULL DEFAULT 0, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "INDEX idx_notifications_user_read (user_id, is_read), "
                    + "CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id))");
            addColumn(connection, "notifications", "type",
                    "ALTER TABLE notifications ADD COLUMN type VARCHAR(20) NULL");
            addColumn(connection, "notifications", "ref_id",
                    "ALTER TABLE notifications ADD COLUMN ref_id INT NULL");
            execute(connection, "CREATE TABLE IF NOT EXISTS app_settings ("
                    + "setting_key VARCHAR(60) PRIMARY KEY, setting_value VARCHAR(100) NOT NULL, "
                    + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP "
                    + "ON UPDATE CURRENT_TIMESTAMP)");
            execute(connection, "INSERT IGNORE INTO app_settings (setting_key, setting_value) "
                    + "VALUES ('admin_commission_percent', '10.00')");
            execute(connection, "CREATE TABLE IF NOT EXISTS marketplace_deals ("
                    + "id INT AUTO_INCREMENT PRIMARY KEY, food_id INT NOT NULL, ngo_id INT NOT NULL, "
                    + "donor_id INT NOT NULL, quantity DECIMAL(12,2) NOT NULL, "
                    + "price_per_kg DECIMAL(10,2) NOT NULL, "
                    + "admin_commission_percent DECIMAL(5,2) NOT NULL DEFAULT 10.00, "
                    + "status VARCHAR(24) NOT NULL, payment_method VARCHAR(20) NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP "
                    + "ON UPDATE CURRENT_TIMESTAMP, INDEX idx_market_deals_ngo_status (ngo_id, status), "
                    + "INDEX idx_market_deals_donor_status (donor_id, status), "
                    + "INDEX idx_market_deals_food_status (food_id, status), "
                    + "CONSTRAINT fk_market_deals_food FOREIGN KEY (food_id) REFERENCES food(id) "
                    + "ON DELETE RESTRICT, CONSTRAINT fk_market_deals_ngo FOREIGN KEY (ngo_id) "
                    + "REFERENCES users(id) ON DELETE RESTRICT, "
                    + "CONSTRAINT fk_market_deals_donor FOREIGN KEY (donor_id) REFERENCES users(id) "
                    + "ON DELETE RESTRICT)");
            execute(connection, "CREATE TABLE IF NOT EXISTS marketplace_messages ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deal_id INT NOT NULL, sender_id INT NOT NULL, "
                    + "price_per_kg DECIMAL(10,2) NOT NULL, message VARCHAR(255) NOT NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "INDEX idx_market_messages_deal_created (deal_id, created_at), "
                    + "CONSTRAINT fk_market_messages_deal FOREIGN KEY (deal_id) "
                    + "REFERENCES marketplace_deals(id) ON DELETE RESTRICT, "
                    + "CONSTRAINT fk_market_messages_sender FOREIGN KEY (sender_id) "
                    + "REFERENCES users(id) ON DELETE RESTRICT)");

            addIndex(connection, "users", "idx_users_role_active",
                    "CREATE INDEX idx_users_role_active ON users(role, is_active)");
            addIndex(connection, "food", "idx_food_donor_status",
                    "CREATE INDEX idx_food_donor_status ON food(donor_id, status)");
            addIndex(connection, "requests", "idx_requests_user_status",
                    "CREATE INDEX idx_requests_user_status ON requests(user_id, status)");
            addForeignKey(connection, "food", "fk_food_donor",
                    "ALTER TABLE food ADD CONSTRAINT fk_food_donor FOREIGN KEY (donor_id) "
                            + "REFERENCES users(id) ON DELETE SET NULL");
            addForeignKey(connection, "requests", "fk_requests_user",
                    "ALTER TABLE requests ADD CONSTRAINT fk_requests_user FOREIGN KEY (user_id) "
                            + "REFERENCES users(id) ON DELETE SET NULL");
            ensureMarketplaceIntegrity(connection);
            try (PreparedStatement promote = connection.prepareStatement(
                    "UPDATE users SET role='ADMIN', user_type=NULL WHERE username=?")) {
                promote.setString(1, "admin");
                promote.executeUpdate();
            }
        }
    }

    /** Runs the updater twice when invoked directly, for a quick idempotency check. */
    public static void main(String[] args) throws Exception {
        update();
        update();
        System.out.println("Schema update completed twice.");
    }

    private static void migrateFoodQuantity(Connection connection) throws Exception {
        boolean correctType = false;
        try (ResultSet columns = connection.getMetaData().getColumns(
                connection.getCatalog(), null, "food", "quantity")) {
            if (!columns.next()) {
                throw new IllegalStateException("food.quantity is missing.");
            }
            correctType = "DECIMAL".equalsIgnoreCase(columns.getString("TYPE_NAME"))
                    && columns.getInt("COLUMN_SIZE") == 12
                    && columns.getInt("DECIMAL_DIGITS") == 2;
        }
        if (correctType) {
            return;
        }
        ensureNoRows(connection,
                "SELECT id FROM food WHERE quantity<0 OR quantity>9999999999.99 LIMIT 1",
                "food.quantity contains values outside the DECIMAL(12,2) range.");
        execute(connection, "ALTER TABLE food MODIFY quantity DECIMAL(12,2) NOT NULL");
    }

    private static void ensureMarketplaceIntegrity(Connection connection) throws Exception {
        ensureMarketplaceForeignKey(connection, "marketplace_deals", "fk_market_deals_food",
                "food_id", "food", "id");
        ensureMarketplaceForeignKey(connection, "marketplace_deals", "fk_market_deals_ngo",
                "ngo_id", "users", "id");
        ensureMarketplaceForeignKey(connection, "marketplace_deals", "fk_market_deals_donor",
                "donor_id", "users", "id");
        ensureMarketplaceForeignKey(connection, "marketplace_messages", "fk_market_messages_deal",
                "deal_id", "marketplace_deals", "id");
        ensureMarketplaceForeignKey(connection, "marketplace_messages", "fk_market_messages_sender",
                "sender_id", "users", "id");

        if (!supportsCheckConstraints(connection)) {
            return;
        }
        ensureNoRows(connection,
                "SELECT id FROM food WHERE quantity<0 OR price_per_kg<0 LIMIT 1",
                "Food rows violate non-negative quantity or price constraints.");
        ensureNoRows(connection,
                "SELECT id FROM marketplace_deals WHERE quantity<=0 OR price_per_kg<0 "
                        + "OR admin_commission_percent<0 OR admin_commission_percent>50 LIMIT 1",
                "Marketplace deals violate quantity, price, or commission constraints.");
        ensureCheckConstraint(connection, "food", "chk_food_quantity_nonnegative",
                "ALTER TABLE food ADD CONSTRAINT chk_food_quantity_nonnegative "
                        + "CHECK (quantity >= 0)");
        ensureCheckConstraint(connection, "food", "chk_food_price_nonnegative",
                "ALTER TABLE food ADD CONSTRAINT chk_food_price_nonnegative "
                        + "CHECK (price_per_kg >= 0)");
        ensureCheckConstraint(connection, "marketplace_deals",
                "chk_market_deal_quantity_positive",
                "ALTER TABLE marketplace_deals ADD CONSTRAINT "
                        + "chk_market_deal_quantity_positive CHECK (quantity > 0)");
        ensureCheckConstraint(connection, "marketplace_deals",
                "chk_market_deal_price_nonnegative",
                "ALTER TABLE marketplace_deals ADD CONSTRAINT "
                        + "chk_market_deal_price_nonnegative CHECK (price_per_kg >= 0)");
        ensureCheckConstraint(connection, "marketplace_deals",
                "chk_market_deal_commission_range",
                "ALTER TABLE marketplace_deals ADD CONSTRAINT "
                        + "chk_market_deal_commission_range "
                        + "CHECK (admin_commission_percent BETWEEN 0 AND 50)");
    }

    private static void ensureMarketplaceForeignKey(Connection connection, String table,
                                                    String key, String column,
                                                    String referenceTable, String referenceColumn)
            throws Exception {
        boolean found = false;
        boolean restricted = false;
        try (ResultSet keys = connection.getMetaData().getImportedKeys(
                connection.getCatalog(), null, table)) {
            while (keys.next()) {
                if (key.equalsIgnoreCase(keys.getString("FK_NAME"))) {
                    found = true;
                    short rule = keys.getShort("DELETE_RULE");
                    restricted = rule == DatabaseMetaData.importedKeyRestrict
                            || rule == DatabaseMetaData.importedKeyNoAction;
                    break;
                }
            }
        }
        if (restricted) {
            return;
        }
        if (found) {
            execute(connection, "ALTER TABLE `" + table + "` DROP FOREIGN KEY `" + key + "`");
        }
        execute(connection, "ALTER TABLE `" + table + "` ADD CONSTRAINT `" + key
                + "` FOREIGN KEY (`" + column + "`) REFERENCES `" + referenceTable
                + "` (`" + referenceColumn + "`) ON DELETE RESTRICT");
    }

    private static boolean supportsCheckConstraints(Connection connection) throws Exception {
        DatabaseMetaData metadata = connection.getMetaData();
        String product = metadata.getDatabaseProductName().toLowerCase(Locale.ROOT);
        String version = metadata.getDatabaseProductVersion();
        Pattern pattern = product.contains("mariadb")
                ? Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)-MariaDB",
                        Pattern.CASE_INSENSITIVE)
                : Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)");
        Matcher matcher = pattern.matcher(version);
        if (!matcher.find()) {
            throw new IllegalStateException("Unable to determine database CHECK support.");
        }
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        int patch = Integer.parseInt(matcher.group(3));
        return product.contains("mariadb")
                ? major > 10 || major == 10 && (minor > 2 || minor == 2 && patch >= 1)
                : major > 8 || major == 8 && (minor > 0 || patch >= 16);
    }

    private static void ensureCheckConstraint(Connection connection, String table,
                                              String constraint, String sql) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM information_schema.TABLE_CONSTRAINTS "
                        + "WHERE CONSTRAINT_SCHEMA=DATABASE() AND TABLE_NAME=? "
                        + "AND CONSTRAINT_NAME=? AND CONSTRAINT_TYPE='CHECK' LIMIT 1")) {
            statement.setString(1, table);
            statement.setString(2, constraint);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return;
                }
            }
        }
        execute(connection, sql);
    }

    private static void ensureNoRows(Connection connection, String sql, String message)
            throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            if (result.next()) {
                throw new IllegalStateException(message);
            }
        }
    }

    /** Adds a column only when it is missing. */
    private static void addColumn(Connection connection, String table, String column, String sql)
            throws Exception {
        DatabaseMetaData metadata = connection.getMetaData();
        try (ResultSet columns = metadata.getColumns(connection.getCatalog(), null, table, column)) {
            if (!columns.next()) {
                execute(connection, sql);
            }
        }
    }

    /** Adds an index only when its name is missing. */
    private static void addIndex(Connection connection, String table, String index, String sql)
            throws Exception {
        DatabaseMetaData metadata = connection.getMetaData();
        try (ResultSet indexes = metadata.getIndexInfo(connection.getCatalog(), null, table, false, false)) {
            while (indexes.next()) {
                if (index.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) {
                    return;
                }
            }
        }
        execute(connection, sql);
    }

    /** Adds a foreign key only when its name is missing. */
    private static void addForeignKey(Connection connection, String table, String key, String sql)
            throws Exception {
        DatabaseMetaData metadata = connection.getMetaData();
        try (ResultSet keys = metadata.getImportedKeys(connection.getCatalog(), null, table)) {
            while (keys.next()) {
                if (key.equalsIgnoreCase(keys.getString("FK_NAME"))) {
                    return;
                }
            }
        }
        execute(connection, sql);
    }

    /** Executes one fixed schema statement. */
    private static void execute(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
