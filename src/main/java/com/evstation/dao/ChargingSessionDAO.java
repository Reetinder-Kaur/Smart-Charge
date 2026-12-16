package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import com.evstation.model.ChargingSession;
import java.sql.*;

public class ChargingSessionDAO {
    public int failOpenSessions() {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE charging_sessions SET end_time=CURRENT_TIMESTAMP,status='FAILED' WHERE status='ACTIVE'")) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("Interrupted session recovery failed: " + e.getMessage());
            return -1;
        }
    }

    public boolean insert(ChargingSession session) {
        String sql = "INSERT INTO charging_sessions " +
                "(session_id,vin,bay_id,start_time,end_time,initial_soc,final_soc,energy_kwh,status,driver_id) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            new DriverDAO().upsert(c, session.getDriver());
            ps.setString(1, session.getSessionId());
            ps.setString(2, session.getVehicle().getVin());
            ps.setString(3, session.getBay().getBayId());
            ps.setTimestamp(4, Timestamp.valueOf(session.getStartTime()));
            ps.setTimestamp(5, session.getEndTime() == null ? null :
                    Timestamp.valueOf(session.getEndTime()));
            ps.setDouble(6, session.getInitialSoc());
            ps.setDouble(7, session.getFinalSoc());
            ps.setDouble(8, session.getEnergyDeliveredKwh());
            ps.setString(9, session.isActive() ? "ACTIVE" : "COMPLETED");
            ps.setString(10, session.getDriver().getDriverId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Session DAO: " + e.getMessage());
            }
            return false;
        }
    }

    public boolean complete(ChargingSession session) {
        String sql = "UPDATE charging_sessions SET end_time=?, final_soc=?, " +
                     "energy_kwh=?, status='COMPLETED' WHERE session_id=?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(session.getEndTime()));
            ps.setDouble(2, session.getFinalSoc());
            ps.setDouble(3, session.getEnergyDeliveredKwh());
            ps.setString(4, session.getSessionId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Session update: " + e.getMessage());
            }
            return false;
        }
    }

    public boolean fail(String sessionId) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE charging_sessions SET end_time=CURRENT_TIMESTAMP, status='FAILED' WHERE session_id=?")) {
            ps.setString(1, sessionId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("Session failure status update: " + e.getMessage());
            return false;
        }
    }

    public boolean delete(String sessionId) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "DELETE FROM charging_sessions WHERE session_id=?")) {
            ps.setString(1, sessionId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }
}
