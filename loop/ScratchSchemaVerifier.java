import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;

final class ScratchSchemaVerifier {
    public static void main(String[] args) throws Exception {
        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(args[0])) {
            properties.load(input);
        }
        String url = properties.getProperty("jdbc.url");
        if (url == null || !url.matches("^jdbc:mysql://[^/]+/ecobite_scratch(?:\\?.*)?$")) {
            throw new IllegalArgumentException("Only ecobite_scratch may be inspected.");
        }
        try (Connection connection = DriverManager.getConnection(url,
                properties.getProperty("jdbc.user"), properties.getProperty("jdbc.password"))) {
            List<String> tables = new ArrayList<>();
            try (ResultSet result = connection.getMetaData().getTables(
                    connection.getCatalog(), null, "%", new String[]{"TABLE"})) {
                while (result.next()) tables.add(result.getString("TABLE_NAME"));
            }
            Collections.sort(tables);
            for (String table : tables) {
                List<String> rows = new ArrayList<>();
                try (Statement statement = connection.createStatement();
                     ResultSet result = statement.executeQuery(
                             "SELECT * FROM `" + table.replace("`", "``") + "`")) {
                    int count = result.getMetaData().getColumnCount();
                    while (result.next()) {
                        StringBuilder row = new StringBuilder();
                        for (int i = 1; i <= count; i++) {
                            String value = result.getString(i);
                            row.append(value == null ? -1 : value.length()).append(':')
                                    .append(value == null ? "" : value).append('|');
                        }
                        rows.add(row.toString());
                    }
                }
                Collections.sort(rows);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                for (String row : rows) {
                    digest.update(row.getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) '\n');
                }
                System.out.println(table + "|" + rows.size() + "|"
                        + HexFormat.of().formatHex(digest.digest()));
            }
        }
    }
}
