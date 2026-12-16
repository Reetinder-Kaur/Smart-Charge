package com.evstation.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {
    private static volatile boolean hasSuccessfulConnection;
    private static final String URL =
            System.getenv().getOrDefault("VOLTGRID_DB_URL", "jdbc:mysql://localhost:3306/voltgrid");
    private static final String USER =
            System.getenv().getOrDefault("VOLTGRID_DB_USER", "root");
    private static final String PASSWORD =
            System.getenv().getOrDefault("VOLTGRID_DB_PASSWORD", "dbms");

    public static Connection getConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
        hasSuccessfulConnection = true;
        return connection;
    }

    public static boolean isAvailable() {
        try (Connection connection = getConnection()) {
            ensureCurrentSchema(connection);
            return true;
        } catch (SQLException e) {
            hasSuccessfulConnection = false;
            System.err.println("Database unavailable at " + URL + ": " + e.getMessage());
            System.err.println("VoltGrid is running without database persistence. Add MySQL Connector/J " +
                    "to the configured classpath and check the database credentials/schema.");
            return false;
        }
    }

    private static void ensureCurrentSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS drivers (" +
                    "driver_id VARCHAR(40) PRIMARY KEY, name VARCHAR(100) NOT NULL, " +
                    "phone VARCHAR(30) NOT NULL, membership_tier VARCHAR(20) NOT NULL, " +
                    "wallet_balance DOUBLE NOT NULL DEFAULT 0)");
            // Vehicles must exist before creating tables with a foreign key to vehicles(vin).
            // This also lets the application start against a fresh database without requiring
            // the user to create the vehicles table manually first.
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS vehicles (" +
                    "vin VARCHAR(17) PRIMARY KEY, license_plate VARCHAR(20) NOT NULL, " +
                    "model VARCHAR(80), connector VARCHAR(20) NOT NULL, " +
                    "battery_capacity DOUBLE NOT NULL, soc DOUBLE NOT NULL, " +
                    "vehicle_type VARCHAR(80) NOT NULL, driver_id VARCHAR(40) NULL, " +
                    "FOREIGN KEY (driver_id) REFERENCES drivers(driver_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS waiting_queue (" +
                    "vin VARCHAR(17) PRIMARY KEY, queued_at DATETIME NOT NULL, " +
                    "FOREIGN KEY (vin) REFERENCES vehicles(vin))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS station_activity (" +
                    "activity_id BIGINT AUTO_INCREMENT PRIMARY KEY, message VARCHAR(500) NOT NULL, " +
                    "logged_at DATETIME NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS system_state (" +
                    "state_key VARCHAR(80) PRIMARY KEY, state_value VARCHAR(255) NOT NULL)");
        }
        ensureColumn(connection, "vehicles", "driver_id", "VARCHAR(40) NULL");
        ensureVehicleTypeSize(connection);
        ensureColumn(connection, "charging_bays", "current_vin", "VARCHAR(17) NULL");
        ensureColumn(connection, "charging_sessions", "driver_id", "VARCHAR(40) NULL");
        ensureColumn(connection, "reservations", "driver_id", "VARCHAR(40) NULL");
        ensureColumn(connection, "transactions", "base_rate", "DOUBLE NOT NULL DEFAULT 0");
        ensureColumn(connection, "transactions", "subtotal", "DOUBLE NOT NULL DEFAULT 0");
        ensureColumn(connection, "transactions", "discount_amount", "DOUBLE NOT NULL DEFAULT 0");
        ensureColumn(connection, "transactions", "tax_amount", "DOUBLE NOT NULL DEFAULT 0");
    }

    private static void ensureVehicleTypeSize(Connection connection) throws SQLException {
        try (var columns = connection.getMetaData().getColumns(connection.getCatalog(), null, "vehicles", "vehicle_type")) {
            if (columns.next() && columns.getInt("COLUMN_SIZE") >= 80) return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE vehicles MODIFY COLUMN vehicle_type VARCHAR(80) NOT NULL");
        }
    }

    private static void ensureColumn(Connection connection, String table, String column, String definition)
            throws SQLException {
        try (var columns = connection.getMetaData().getColumns(connection.getCatalog(), null, table, column)) {
            if (columns.next()) return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    public static boolean hasSuccessfulConnection() {
        return hasSuccessfulConnection;
    }

    public static void execute(String sql) throws SQLException {
        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
