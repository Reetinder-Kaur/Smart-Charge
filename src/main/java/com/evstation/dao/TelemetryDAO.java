package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import java.sql.*;

public class TelemetryDAO {
    public boolean insert(String vin, String bayId, double soc) {
        String sql = "INSERT INTO battery_telemetry(vin,bay_id,soc,recorded_at) "
                + "VALUES (?, ?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, vin);
            ps.setString(2, bayId);
            ps.setDouble(3, soc);
            ps.setTimestamp(4, Timestamp.valueOf(java.time.LocalDateTime.now()));
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Telemetry write failed: " + e.getMessage());
            return false;
        }
    }

    public boolean log(String sessionId, String message) {
        String sql = "INSERT INTO charging_logs(session_id,message,logged_at) VALUES (?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sessionId);
            ps.setString(2, message);
            ps.setTimestamp(3, Timestamp.valueOf(java.time.LocalDateTime.now()));
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Charging log write failed: " + e.getMessage());
            return false;
        }
    }
}
