package cs202;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

final class Db {
    @FunctionalInterface
    interface Work<T> {
        T run(Connection connection) throws Exception;
    }

    record Grid(List<String> columns, List<Object[]> rows) {
        boolean empty() {
            return rows.isEmpty();
        }
    }

    record Choice(int id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final String url;
    private final Properties settings = new Properties();

    Db(String url, String user, char[] password) {
        this.url = url;
        settings.setProperty("user", user);
        settings.setProperty("password", new String(password));
        settings.setProperty("connectTimeout", "5");
        settings.setProperty("socketTimeout", "25");
        settings.setProperty("ApplicationName", "CS202 Electronics Benchmark");
    }

    <T> T read(Work<T> work) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, settings)) {
            connection.setReadOnly(true);
            return work.run(connection);
        }
    }

    <T> T write(Work<T> work) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, settings)) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (Exception failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        }
    }

    Grid grid(String sql, Object... values) throws Exception {
        return read(connection -> grid(connection, sql, values));
    }

    List<Choice> choices(String sql, Object... values) throws Exception {
        return grid(sql, values).rows().stream()
                .map(row -> new Choice(((Number) row[0]).intValue(), row[1].toString()))
                .toList();
    }

    int change(String sql, Object... values) throws Exception {
        return write(connection -> update(connection, sql, values));
    }

    static Grid grid(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values);
             ResultSet result = statement.executeQuery()) {
            int width = result.getMetaData().getColumnCount();
            List<String> columns = new ArrayList<>();
            for (int i = 1; i <= width; i++) {
                columns.add(result.getMetaData().getColumnLabel(i));
            }
            List<Object[]> rows = new ArrayList<>();
            while (result.next()) {
                Object[] row = new Object[width];
                for (int i = 0; i < width; i++) {
                    row[i] = result.getObject(i + 1);
                }
                rows.add(row);
            }
            return new Grid(columns, rows);
        }
    }

    static int update(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values)) {
            return statement.executeUpdate();
        }
    }

    static int id(Connection connection, String sql, Object... values) throws SQLException {
        Grid result = grid(connection, sql, values);
        if (result.empty()) {
            throw new IllegalArgumentException("The selected record is no longer available.");
        }
        return ((Number) result.rows().get(0)[0]).intValue();
    }

    static void changed(int count, String message) {
        if (count == 0) {
            throw new IllegalArgumentException(message);
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object[] values)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            return statement;
        } catch (SQLException failure) {
            statement.close();
            throw failure;
        }
    }
}
