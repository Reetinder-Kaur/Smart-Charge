package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import java.sql.*;
import com.evstation.layout.StationGridManager;
import com.evstation.model.Vehicle;
import java.util.Map;

public class ChargingBayDAO {
    public boolean upsert(String bayId, int row, int col, String connector,
                          double power, String status) {
        return upsert(bayId, row, col, connector, power, status, null);
    }

    public boolean upsert(String bayId, int row, int col, String connector,
                          double power, String status, String currentVin) {
        String sql = "INSERT INTO charging_bays " +
                "(bay_id,bay_row,bay_col,connector,max_power_kw,status,current_vin) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE status=VALUES(status), " +
                "current_vin=VALUES(current_vin)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bayId);
            ps.setInt(2, row);
            ps.setInt(3, col);
            ps.setString(4, connector);
            ps.setDouble(5, power);
            ps.setString(6, status);
            ps.setString(7, currentVin);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Bay DAO: " + e.getMessage());
            }
            return false;
        }
    }

    public boolean ensureExists(String bayId, int row, int col, String connector, double power) {
        String sql = "INSERT IGNORE INTO charging_bays " +
                "(bay_id,bay_row,bay_col,connector,max_power_kw,status,current_vin) " +
                "VALUES (?, ?, ?, ?, ?, 'AVAILABLE', NULL)";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bayId);
            ps.setInt(2, row);
            ps.setInt(3, col);
            ps.setString(4, connector);
            ps.setDouble(5, power);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            System.err.println("Bay initialization failed: " + e.getMessage());
            return false;
        }
    }

    public void restoreState(StationGridManager grid, Map<String, Vehicle> vehicles) {
        String sql = "SELECT bay_id,status,current_vin FROM charging_bays";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql); 
             ResultSet rows = ps.executeQuery()) {
            while (rows.next()) {
                var bay = grid.getBayById(rows.getString("bay_id"));
                if (bay == null) continue;
                String vin = rows.getString("current_vin");
                Vehicle vehicle = vin == null ? null : vehicles.get(vin);
                String status = rows.getString("status");
                if (vehicle != null && !"AVAILABLE".equals(status)) {
                    bay.dockVehicle(vehicle);
                    if ("CHARGING".equals(status)) {
                        bay.setStatus(com.evstation.enums.BayStatus.OCCUPIED);
                        try (PreparedStatement repair = c.prepareStatement(
                                "UPDATE charging_bays SET status='OCCUPIED' WHERE bay_id=?")) {
                            repair.setString(1, bay.getBayId());
                            repair.executeUpdate();
                        }
                    }
                } else if (vehicle == null && !"AVAILABLE".equals(status)) {
                    bay.releaseBay();
                    try (PreparedStatement repair = c.prepareStatement(
                            "UPDATE charging_bays SET status='AVAILABLE',current_vin=NULL WHERE bay_id=?")) {
                        repair.setString(1, bay.getBayId());
                        repair.executeUpdate();
                    }
                } else {
                    bay.setStatus(com.evstation.enums.BayStatus.valueOf(status));
                }
            }
        } catch (SQLException | IllegalArgumentException e) {
            System.err.println("Bay state load failed: " + e.getMessage());
        }
    }

    public boolean delete(String bayId) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "DELETE FROM charging_bays WHERE bay_id=?")) {
            ps.setString(1, bayId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }
}
