package com.evstation.dao;

import com.evstation.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class StationActivityDAO {
    public List<String> findAll() {
        List<String> entries = new ArrayList<>();
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT message,logged_at FROM station_activity ORDER BY activity_id");
             ResultSet rows = ps.executeQuery()) {
            while (rows.next()) entries.add(rows.getTimestamp("logged_at") + " " + rows.getString("message"));
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Activity database read failed: " + e.getMessage());
        }
        return entries;
    }

    public void insert(String message, LocalDateTime loggedAt) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO station_activity(message,logged_at) VALUES (?,?)")) {
            ps.setString(1, message);
            ps.setTimestamp(2, Timestamp.valueOf(loggedAt));
            ps.executeUpdate();
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Activity database write failed: " + e.getMessage());
        }
    }
}
