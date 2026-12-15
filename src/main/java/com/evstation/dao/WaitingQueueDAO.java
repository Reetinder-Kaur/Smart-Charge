package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Collection;

public class WaitingQueueDAO {
    public void bootstrapDefaultQueueOnce(Collection<String> defaultVins) {
        try (Connection c = DatabaseManager.getConnection()) {
            c.setAutoCommit(false);
            try {
                int firstRun;
                try (PreparedStatement marker = c.prepareStatement(
                        "INSERT IGNORE INTO system_state(state_key,state_value) VALUES ('default_queue_bootstrapped','true')")) {
                    firstRun = marker.executeUpdate();
                }
                if (firstRun == 0) {
                    c.commit();
                    return;
                }
                long queueSize;
                try (PreparedStatement count = c.prepareStatement("SELECT COUNT(*) FROM waiting_queue");
                     ResultSet rows = count.executeQuery()) {
                    rows.next();
                    queueSize = rows.getLong(1);
                }
                if (queueSize == 0) {
                    try (PreparedStatement seed = c.prepareStatement(
                            "INSERT IGNORE INTO waiting_queue(vin,queued_at) " +
                                    "SELECT vin,CURRENT_TIMESTAMP FROM vehicles WHERE vin=?")) {
                        for (String vin : defaultVins) {
                            seed.setString(1, vin);
                            seed.addBatch();
                        }
                        seed.executeBatch();
                    }
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Queue migration failed: " + e.getMessage());
        }
    }

    public boolean enqueue(String vin) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT IGNORE INTO waiting_queue(vin,queued_at) VALUES (?,CURRENT_TIMESTAMP)")) {
            ps.setString(1, vin);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Queue save failed: " + e.getMessage());
            return false;
        }
    }

    public boolean remove(String vin) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM waiting_queue WHERE vin=?")) {
            ps.setString(1, vin);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Queue update failed: " + e.getMessage());
            return false;
        }
    }

    public List<String> loadVins() {
        List<String> vins = new ArrayList<>();
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT vin FROM waiting_queue ORDER BY queued_at");
             ResultSet rows = ps.executeQuery()) {
            while (rows.next()) vins.add(rows.getString(1));
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Queue load failed: " + e.getMessage());
        }
        return vins;
    }
}
