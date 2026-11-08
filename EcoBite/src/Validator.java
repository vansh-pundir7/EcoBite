import java.math.BigDecimal;

/** Contains small input checks shared by EcoBite forms. */
final class Validator {

    /** Prevents creating instances of this utility class. */
    private Validator() {
    }

    /** Returns a clear error when a food name is empty or longer than 50 characters. */
    static String foodName(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "Enter a food name.";
        }
        return value.trim().length() > 50 ? "Food name must be 50 characters or fewer." : null;
    }

    /** Returns a clear error when the quantity is invalid or greater than 100,000 KG. */
    static String quantity(String value) {
        try {
            BigDecimal quantity = new BigDecimal(value == null ? "" : value.trim());
            return quantity.signum() > 0
                    && quantity.compareTo(new BigDecimal("100000")) <= 0
                    ? null : "Quantity must be greater than 0 and no more than 100,000 KG.";
        } catch (RuntimeException ex) {
            return "Enter a valid quantity greater than 0.";
        }
    }

    /** Checks an INR price per kilogram. */
    static String pricePerKg(String value) {
        try {
            double price = Double.parseDouble(value == null ? "" : value.trim());
            return Double.isFinite(price) && price >= 0 && price <= 99_999_999.99
                    ? null : "Price must be between Rs. 0 and Rs. 99,999,999.99 per KG.";
        } catch (RuntimeException ex) {
            return "Enter a valid price per KG.";
        }
    }

    /** Returns a clear error when a required name field is empty. */
    static String required(String value, String label) {
        return value == null || value.trim().isEmpty() ? label + " cannot be empty." : null;
    }

    /** Returns a clear error unless the phone number has exactly ten digits. */
    static String phone(String value) {
        return value != null && value.matches("\\d{10}")
                ? null : "Phone number must contain exactly 10 digits.";
    }

    /** Checks a person's display name. */
    static String fullName(String value) {
        String text = value == null ? "" : value.trim();
        return text.length() >= 2 && text.length() <= 50
                ? null : "Full name must be 2 to 50 characters.";
    }

    /** Checks the sign-in username format. */
    static String username(String value) {
        return value != null && value.matches("[A-Za-z0-9_]{4,20}")
                ? null : "Username must be 4 to 20 letters, digits, or underscores.";
    }

    /** Checks a basic email address format. */
    static String email(String value) {
        return value != null && value.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                ? null : "Enter a valid email address.";
    }

    /** Checks the minimum password rule used for new passwords. */
    static String password(String value) {
        if (value == null || value.length() < 8
                || !value.matches(".*[A-Za-z].*") || !value.matches(".*\\d.*")) {
            return "Password must be at least 8 characters and include a letter and a digit.";
        }
        return null;
    }
}
