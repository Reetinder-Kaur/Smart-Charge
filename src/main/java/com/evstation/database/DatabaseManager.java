package com.evstation.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {

    private static volatile boolean hasSuccessfulConnection = false;

    private static final String URL =
            "jdbc:mysql://localhost:3306/voltgrid";

    private static final String USER = "root";

    private static final String PASSWORD = "dbms";


    // Establish database connection
    public static Connection getConnection() throws SQLException {
        Connection connection =
                DriverManager.getConnection(URL, USER, PASSWORD);

        hasSuccessfulConnection = true;
        return connection;
    }


    // Check database connection and update schema
    public static boolean isAvailable() {
        try (Connection connection = getConnection()) {
            ensureCurrentSchema(connection);
            return true;

        } catch (SQLException e) {
            hasSuccessfulConnection = false;
            return false;
        }
    }


    // Create required tables and update existing columns
    private static void ensureCurrentSchema(Connection connection)
            throws SQLException {

        try (Statement statement = connection.createStatement()) {

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS drivers (" +
                    "driver_id VARCHAR(40) PRIMARY KEY, " +
                    "name VARCHAR(100) NOT NULL, " +
                    "phone VARCHAR(30) NOT NULL, " +
                    "membership_tier VARCHAR(20) NOT NULL, " +
                    "wallet_balance DOUBLE NOT NULL DEFAULT 0)"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS waiting_queue (" +
                    "vin VARCHAR(17) PRIMARY KEY, " +
                    "queued_at DATETIME NOT NULL, " +
                    "FOREIGN KEY (vin) REFERENCES vehicles(vin))"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS station_activity (" +
                    "activity_id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "message VARCHAR(500) NOT NULL, " +
                    "logged_at DATETIME NOT NULL)"
            );

            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS system_state (" +
                    "state_key VARCHAR(80) PRIMARY KEY, " +
                    "state_value VARCHAR(255) NOT NULL)"
            );
        }

        ensureColumn(connection, "vehicles",
                "driver_id", "VARCHAR(40) NULL");

        ensureVehicleTypeSize(connection);

        ensureColumn(connection, "charging_bays",
                "current_vin", "VARCHAR(17) NULL");

        ensureColumn(connection, "charging_sessions",
                "driver_id", "VARCHAR(40) NULL");

        ensureColumn(connection, "reservations",
                "driver_id", "VARCHAR(40) NULL");

        ensureColumn(connection, "transactions",
                "base_rate", "DOUBLE NOT NULL DEFAULT 0");

        ensureColumn(connection, "transactions",
                "subtotal", "DOUBLE NOT NULL DEFAULT 0");

        ensureColumn(connection, "transactions",
                "discount_amount", "DOUBLE NOT NULL DEFAULT 0");

        ensureColumn(connection, "transactions",
                "tax_amount", "DOUBLE NOT NULL DEFAULT 0");
    }


    // Ensure vehicle_type column has sufficient size
    private static void ensureVehicleTypeSize(Connection connection)
            throws SQLException {

        try (var columns = connection.getMetaData().getColumns(
                connection.getCatalog(), null, "vehicles", "vehicle_type")) {

            if (columns.next() && columns.getInt("COLUMN_SIZE") >= 80) {
                return;
            }
        }

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "ALTER TABLE vehicles " +
                    "MODIFY COLUMN vehicle_type VARCHAR(80) NOT NULL"
            );
        }
    }


    // Add a column only if it does not already exist
    private static void ensureColumn(
            Connection connection,
            String table,
            String column,
            String definition) throws SQLException {

        try (var columns = connection.getMetaData().getColumns(
                connection.getCatalog(), null, table, column)) {

            if (columns.next()) {
                return;
            }
        }

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "ALTER TABLE " + table +
                    " ADD COLUMN " + column + " " + definition
            );
        }
    }


    // Check whether a successful connection has been established
    public static boolean hasSuccessfulConnection() {
        return hasSuccessfulConnection;
    }


    // Execute an SQL statement
    public static void execute(String sql) throws SQLException {

        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {

            statement.execute(sql);
        }
    }
}