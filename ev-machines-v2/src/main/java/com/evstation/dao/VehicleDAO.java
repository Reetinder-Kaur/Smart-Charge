package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import com.evstation.model.Driver;
import com.evstation.model.Vehicle;
import com.evstation.model.PersonalEV;
import com.evstation.model.CommercialEV;
import com.evstation.model.EmergencyEV;
import com.evstation.enums.MembershipTier;
import com.evstation.enums.ConnectorType;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class VehicleDAO {
    public record LoadedVehicle(Vehicle vehicle, Driver driver) { }
    public boolean insert(String vin, String plate, String model, String connector,
                          double capacity, double soc, String type) {
        return saveVehicle(vin, plate, model, connector, capacity, soc, type, null);
    }

    public boolean register(Vehicle vehicle, Driver driver) {
        try (Connection c = DatabaseManager.getConnection()) {
            c.setAutoCommit(false);
            try {
                new DriverDAO().upsert(c, driver);
                boolean saved = saveVehicle(c, vehicle.getVin(), vehicle.getLicensePlate(),
                        vehicle.getModel(), vehicle.getConnectorType().name(),
                        vehicle.getBatteryCapacityKwh(), vehicle.getCurrentSocPercent(),
                        vehicle.getClassification(), driver.getDriverId());
                if (!saved) throw new SQLException("Vehicle row was not saved");
                c.commit();
                return true;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Vehicle/driver registration persistence failed: " + e.getMessage());
            return false;
        }
    }

    public boolean assignDriver(String vin, Driver driver) {
        try (Connection c = DatabaseManager.getConnection()) {
            c.setAutoCommit(false);
            try {
                new DriverDAO().upsert(c, driver);
                try (PreparedStatement ps = c.prepareStatement("UPDATE vehicles SET driver_id=? WHERE vin=?")) {
                    ps.setString(1, driver.getDriverId());
                    ps.setString(2, vin);
                    if (ps.executeUpdate() == 0) throw new SQLException("Vehicle row not found: " + vin);
                }
                c.commit();
                return true;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Driver/vehicle association failed: " + e.getMessage());
            return false;
        }
    }

    private boolean saveVehicle(String vin, String plate, String model, String connector,
                                double capacity, double soc, String type, String driverId) {
        try (Connection c = DatabaseManager.getConnection()) {
            return saveVehicle(c, vin, plate, model, connector, capacity, soc, type, driverId);
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Vehicle DAO: " + e.getMessage());
            }
            return false;
        }
    }

    private boolean saveVehicle(Connection c, String vin, String plate, String model,
                                String connector, double capacity, double soc, String type,
                                String driverId) throws SQLException {
        String sql = "INSERT INTO vehicles (vin,license_plate,model,connector,battery_capacity,soc,vehicle_type,driver_id) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE license_plate=VALUES(license_plate), model=VALUES(model), " +
                "connector=VALUES(connector), battery_capacity=VALUES(battery_capacity), " +
                "soc=VALUES(soc), vehicle_type=VALUES(vehicle_type), driver_id=VALUES(driver_id)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, vin);
            ps.setString(2, plate);
            ps.setString(3, model);
            ps.setString(4, connector);
            ps.setDouble(5, capacity);
            ps.setDouble(6, soc);
            ps.setString(7, type);
            ps.setString(8, driverId);
            ps.executeUpdate();
            return true;
        }
    }

    public boolean updateSoc(String vin, double soc) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE vehicles SET soc=? WHERE vin=?")) {
            ps.setDouble(1, soc);
            ps.setString(2, vin);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Vehicle update: " + e.getMessage());
            }
            return false;
        }
    }

    public boolean delete(String vin) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM vehicles WHERE vin=?")) {
            ps.setString(1, vin);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Vehicle delete: " + e.getMessage());
            }
            return false;
        }
    }

    public List<String> findAll() {
        List<String> rows = new ArrayList<>();
        try (Connection c = DatabaseManager.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT vin, license_plate, soc FROM vehicles")) {
            while (rs.next()) {
                rows.add(rs.getString("vin") + " " + rs.getString("license_plate")
                        + " " + rs.getDouble("soc") + "%");
            }
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Vehicle query: " + e.getMessage());
            }
        }
        return rows;
    }

    public List<LoadedVehicle> loadVehicles() {
        List<LoadedVehicle> vehicles = new ArrayList<>();
        String sql = "SELECT v.vin,v.license_plate,v.model,v.connector,v.battery_capacity,v.soc,v.vehicle_type, " +
                "d.driver_id,d.name,d.phone,d.membership_tier,d.wallet_balance " +
                "FROM vehicles v LEFT JOIN drivers d ON v.driver_id=d.driver_id ORDER BY v.vin";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String classification = rs.getString("vehicle_type");
                ConnectorType connector = ConnectorType.valueOf(rs.getString("connector"));
                String vin = rs.getString("vin");
                String plate = rs.getString("license_plate");
                String model = rs.getString("model");
                double capacity = rs.getDouble("battery_capacity");
                double soc = rs.getDouble("soc");
                Vehicle vehicle;
                if (classification != null && classification.startsWith("EMERGENCY")) {
                    String agency = classification.startsWith("EMERGENCY (")
                            ? classification.substring(11, classification.length() - 1) : "Metro Police";
                    vehicle = new EmergencyEV(vin, plate, model, connector, capacity, soc, agency);
                } else if (classification != null &&
                        (classification.startsWith("Fleet (") || classification.equalsIgnoreCase("COMMERCIAL"))) {
                    String fleet = classification.startsWith("Fleet (")
                            ? classification.substring(7, classification.length() - 1) : "MetroCabs";
                    vehicle = new CommercialEV(vin, plate, model, connector, capacity, soc, fleet);
                } else {
                    vehicle = new PersonalEV(vin, plate, model, connector, capacity, soc);
                }
                Driver driver = null;
                String driverId = rs.getString("driver_id");
                if (driverId != null) {
                    driver = new Driver(driverId, rs.getString("name"), rs.getString("phone"),
                            MembershipTier.valueOf(rs.getString("membership_tier")),
                            rs.getDouble("wallet_balance"));
                }
                vehicles.add(new LoadedVehicle(vehicle, driver));
            }
        } catch (SQLException | IllegalArgumentException e) {
            System.err.println("Vehicle load failed: " + e.getMessage());
        }
        return vehicles;
    }
}
