import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/** Creates validated NGO and donor accounts. */
final class AccountService {
    private AccountService() {
    }

    /** Validates and registers an active NGO or donor account. */
    static int register(String fullName, String username, String organization, String phone,
                        String email, String userType, String password) throws Exception {
        String error = Validator.fullName(fullName);
        if (error == null) {
            error = Validator.username(username == null ? null : username.trim());
        }
        if (error == null) {
            error = Validator.required(organization, "Organization");
        }
        if (error == null && organization.trim().length() > 100) {
            error = "Organization must be 100 characters or fewer.";
        }
        if (error == null) {
            error = Validator.phone(phone == null ? null : phone.trim());
        }
        if (error == null) {
            error = email == null || email.trim().length() > 254
                    ? "Enter a valid email address." : Validator.email(email);
        }
        if (error == null) {
            error = Validator.password(password);
        }
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        String type = userType == null ? "" : userType.toUpperCase();
        if (!type.equals("NGO") && !type.equals("DONOR")) {
            throw new IllegalArgumentException("Select an NGO or DONOR account type.");
        }
        try (Connection connection = DB.get()) {
            try (PreparedStatement duplicate = connection.prepareStatement(
                    "SELECT id FROM users WHERE LOWER(username)=LOWER(?)")) {
                duplicate.setString(1, username.trim());
                try (ResultSet result = duplicate.executeQuery()) {
                    if (result.next()) {
                        throw new IllegalArgumentException("That username is already in use.");
                    }
                }
            }
            connection.setAutoCommit(false);
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO users (username, password, role, user_type, full_name, "
                            + "organization, phone, email, is_active) "
                            + "VALUES (?, ?, 'USER', ?, ?, ?, ?, ?, 1)",
                    Statement.RETURN_GENERATED_KEYS)) {
                insert.setString(1, username.trim());
                insert.setString(2, PasswordHasher.hash(password));
                insert.setString(3, type);
                insert.setString(4, fullName.trim());
                insert.setString(5, organization.trim());
                insert.setString(6, phone.trim());
                insert.setString(7, email.trim());
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new IllegalStateException("The new account id was not returned.");
                    }
                    int userId = keys.getInt(1);
                    ActivityLog.record(connection, userId, "SIGN_UP",
                            "Created a " + type + " account.");
                    connection.commit();
                    return userId;
                }
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
