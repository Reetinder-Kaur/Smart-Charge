package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import com.evstation.model.Driver;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import com.evstation.enums.MembershipTier;

public class DriverDAO {
    public Map<String, Driver> findAll() throws SQLException {
        Map<String, Driver> result = new LinkedHashMap<>();
        try (Connection connection = DatabaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT driver_id,name,phone,membership_tier,wallet_balance FROM drivers");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                Driver driver = new Driver(rows.getString("driver_id"), rows.getString("name"),
                        rows.getString("phone"), MembershipTier.valueOf(rows.getString("membership_tier")),
                        rows.getDouble("wallet_balance"));
                result.put(driver.getDriverId(), driver);
            }
        }
        return result;
    }

    public boolean upsert(Connection connection, Driver driver) throws SQLException {
        String sql = "INSERT INTO drivers (driver_id,name,phone,membership_tier,wallet_balance) " +
                "VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE name=VALUES(name), phone=VALUES(phone), " +
                "membership_tier=VALUES(membership_tier), wallet_balance=VALUES(wallet_balance)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, driver.getDriverId());
            statement.setString(2, driver.getName());
            statement.setString(3, driver.getPhone());
            statement.setString(4, driver.getMembershipTier().name());
            statement.setDouble(5, driver.getWalletBalance());
            statement.executeUpdate();
            return true;
        }
    }

    public boolean insert(Driver driver) {
        try (Connection connection = DatabaseManager.getConnection()) {
            return upsert(connection, driver);
        } catch (SQLException e) {
            System.err.println("Driver persistence failed: " + e.getMessage());
            return false;
        }
    }
}
