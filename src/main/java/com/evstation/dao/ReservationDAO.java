package com.evstation.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.evstation.database.DatabaseManager;
import com.evstation.enums.MembershipTier;
import com.evstation.enums.ReservationStatus;
import com.evstation.layout.StationGridManager;
import com.evstation.model.Driver;
import com.evstation.model.Reservation;
import com.evstation.model.TimeSlot;
import com.evstation.model.Vehicle;

public class ReservationDAO {
    public List<Reservation> findAll(Map<String, Vehicle> vehicles, StationGridManager grid) {
        List<Reservation> result = new ArrayList<>();
        String sql = "SELECT r.reservation_id,r.vin,r.bay_id,r.start_time,r.end_time,r.status, " +
                "d.driver_id,d.name,d.phone,d.membership_tier,d.wallet_balance " +
                "FROM reservations r LEFT JOIN drivers d ON r.driver_id=d.driver_id ORDER BY r.start_time";
        try (Connection c = DatabaseManager.getConnection();
                PreparedStatement ps = c.prepareStatement(sql);
                ResultSet rows = ps.executeQuery()) {
            while (rows.next()) {
                Vehicle vehicle = vehicles.get(rows.getString("vin"));
                var bay = grid.getBayById(rows.getString("bay_id"));
                if (vehicle == null || bay == null)
                    continue;
                String driverId = rows.getString("driver_id");
                Driver driver = driverId == null
                        ? new Driver("DRV-" + vehicle.getLicensePlate(), "Driver", "555-0000",
                                MembershipTier.STANDARD, 50.0)
                        : new Driver(driverId, rows.getString("name"), rows.getString("phone"),
                                MembershipTier.valueOf(rows.getString("membership_tier")),
                                rows.getDouble("wallet_balance"));
                var slot = new TimeSlot(rows.getTimestamp("start_time").toLocalDateTime(),
                        rows.getTimestamp("end_time").toLocalDateTime());
                result.add(new Reservation(rows.getString("reservation_id"), driver, vehicle, bay,
                        slot, ReservationStatus.valueOf(rows.getString("status"))));
            }
        } catch (SQLException | IllegalArgumentException e) {
            System.err.println("Reservation load failed: " + e.getMessage());
        }
        return result;
    }

    public boolean insert(String reservationId, Driver driver, String vin, String bayId,
            Timestamp start, Timestamp end, String status) {
        String sql = "INSERT INTO reservations " +
                "(reservation_id,driver_id,vin,bay_id,start_time,end_time,status) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection();
                PreparedStatement ps = c.prepareStatement(sql)) {
            new DriverDAO().upsert(c, driver);
            ps.setString(1, reservationId);
            ps.setString(2, driver.getDriverId());
            ps.setString(3, vin);
            ps.setString(4, bayId);
            ps.setTimestamp(5, start);
            ps.setTimestamp(6, end);
            ps.setString(7, status);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Reservation DAO: " + e.getMessage());
            }
            return false;
        }
    }

    public boolean updateStatus(String reservationId, String status) {
        try (Connection c = DatabaseManager.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "UPDATE reservations SET status=? WHERE reservation_id=?")) {
            ps.setString(1, status);
            ps.setString(2, reservationId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean delete(String reservationId) {
        try (Connection c = DatabaseManager.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "DELETE FROM reservations WHERE reservation_id=?")) {
            ps.setString(1, reservationId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }
}
