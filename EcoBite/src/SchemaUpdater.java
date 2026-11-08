import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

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
