package com.evstation.app;

import com.evstation.dao.ChargingBayDAO;
import com.evstation.dao.ReservationDAO;
import com.evstation.dao.VehicleDAO;
import com.evstation.dao.DriverDAO;
import com.evstation.dao.WaitingQueueDAO;
import com.evstation.dao.ChargingSessionDAO;
import com.evstation.database.DatabaseManager;
import com.evstation.enums.ConnectorType;
import com.evstation.enums.MembershipTier;
import com.evstation.layout.StationGridManager;
import com.evstation.model.*;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.QueueManagerService;
import com.evstation.service.ReservationService;

import java.time.LocalDateTime;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class StationInitializer {
    private StationInitializer() {
    }

    public static void initialize(StationGridManager gridManager, VehicleRegistry vehicleRegistry,
                                  QueueManagerService queueService, ReservationService reservationService,
                                  VehicleDAO vehicleDAO, ChargingBayDAO bayDAO, ReservationDAO reservationDAO,
                                  WaitingQueueDAO waitingQueueDAO) {
        boolean databaseAvailable = DatabaseManager.isAvailable();
        if (!databaseAvailable) {
            System.err.println("WARNING: VoltGrid database is unavailable or its schema migration failed; persistence may fail.");
        } else {
            waitingQueueDAO.bootstrapDefaultQueueOnce(List.of(
                    "1HGCR2F83HA000101", "2C4RC1CG5ER000102", "3VW2B7AJ4FM000103"));
            for (ChargingBay[] row : gridManager.getBayGrid()) {
                for (ChargingBay bay : row) {
                    bayDAO.ensureExists(bay.getBayId(), bay.getRow(), bay.getCol(),
                            bay.getConnectorType().name(), bay.getChargerUnit().getMaxPowerKw());
                }
            }

            for (VehicleDAO.LoadedVehicle loaded : vehicleDAO.loadVehicles()) {
                vehicleRegistry.restoreVehicle(loaded.vehicle(), loaded.driver());
            }
            attachLegacySampleDrivers(vehicleRegistry, vehicleDAO);
            for (String vin : waitingQueueDAO.loadVins()) {
                Vehicle queuedVehicle = vehicleRegistry.findByVin(vin);
                if (queuedVehicle != null) queueService.enqueue(queuedVehicle);
            }

            Map<String, Vehicle> vehiclesByVin = new HashMap<>();
            for (Vehicle vehicle : vehicleRegistry.getAllVehicles()) vehiclesByVin.put(vehicle.getVin(), vehicle);
            bayDAO.restoreState(gridManager, vehiclesByVin);
            new ChargingSessionDAO().failOpenSessions();

            List<Reservation> reservations = reservationDAO.findAll(vehiclesByVin, gridManager);
            reservations.forEach(reservationService::restoreReservation);
            if (reservations.isEmpty() && vehicleRegistry.getVehicleCount() > 0) {
                seedDefaultReservation(vehicleRegistry, reservationService, reservationDAO);
            }
        }
        if (vehicleRegistry.getVehicleCount() == 0) {
            seedInitialData(vehicleRegistry, queueService, reservationService, vehicleDAO, reservationDAO);
        }
    }

    private static void attachLegacySampleDrivers(VehicleRegistry registry, VehicleDAO vehicleDAO) {
        for (Vehicle vehicle : registry.getAllVehicles()) {
            if (registry.findDriverByVin(vehicle.getVin()) != null) continue;
            Driver driver = switch (vehicle.getVin()) {
                case "1HGCR2F83HA000101" -> new Driver("DRV-01", "Alice Smith", "9876543210", MembershipTier.GOLD, 100.0);
                case "2C4RC1CG5ER000102" -> new Driver("DRV-02", "Bob Jones", "9876543211", MembershipTier.STANDARD, 50.0);
                case "3VW2B7AJ4FM000103" -> new Driver("DRV-03", "Officer Davis", "9110000000", MembershipTier.VIP, 300.0);
                default -> null;
            };
            if (driver != null && vehicleDAO.assignDriver(vehicle.getVin(), driver)) {
                registry.attachDriver(vehicle.getVin(), driver);
            }
        }
    }

    private static void seedDefaultReservation(VehicleRegistry registry, ReservationService service,
                                               ReservationDAO reservationDAO) {
        Vehicle vehicle = registry.findByVin("2C4RC1CG5ER000102");
        Driver driver = vehicle == null ? null : registry.findDriverByVin(vehicle.getVin());
        if (vehicle == null || driver == null) return;
        try {
            LocalDateTime start = LocalDateTime.now().plusHours(1);
            Reservation reservation = service.createReservation(driver, vehicle, "BAY-04",
                    new TimeSlot(start, start.plusHours(1)));
            if (!persistReservation(reservationDAO, reservation)) {
                service.cancelReservation(reservation.getReservationId());
            }
        } catch (Exception e) {
            System.err.println("Seed reservation: " + e.getMessage());
        }
    }

    private static boolean persistReservation(ReservationDAO dao, Reservation reservation) {
        return dao.insert(reservation.getReservationId(), reservation.getDriver(),
                reservation.getVehicle().getVin(), reservation.getBay().getBayId(),
                Timestamp.valueOf(reservation.getTimeSlot().getStartTime()),
                Timestamp.valueOf(reservation.getTimeSlot().getEndTime()), reservation.getStatus().name());
    }

    private static void seedInitialData(VehicleRegistry vehicleRegistry, QueueManagerService queueService,
                                        ReservationService reservationService, VehicleDAO vehicleDAO,
                                        ReservationDAO reservationDAO) {
        try {
            Driver firstDriver = new Driver("DRV-01", "Alice Smith", "9876543210",
                    MembershipTier.GOLD, 100.0);
            Driver secondDriver = new Driver("DRV-02", "Bob Jones", "9876543211",
                    MembershipTier.STANDARD, 50.0);
            Driver thirdDriver = new Driver("DRV-03", "Officer Davis", "9110000000",
                    MembershipTier.VIP, 300.0);

            Vehicle firstVehicle = new PersonalEV("1HGCR2F83HA000101", "EV-PASS-01",
                    "Tesla Model 3", ConnectorType.CCS2, 75.0, 20.0);
            Vehicle secondVehicle = new CommercialEV("2C4RC1CG5ER000102", "EV-TAXI-02",
                    "Nissan Leaf Fleet", ConnectorType.TYPE_2, 40.0, 15.0, "MetroCabs");
            Vehicle thirdVehicle = new EmergencyEV("3VW2B7AJ4FM000103", "EV-AMB-911",
                    "Police Patrol EV", ConnectorType.CCS2, 90.0, 10.0, "Metro Police");

            vehicleRegistry.registerVehicle(firstVehicle, firstDriver);
            vehicleRegistry.registerVehicle(secondVehicle, secondDriver);
            vehicleRegistry.registerVehicle(thirdVehicle, thirdDriver);
            registerVehicle(vehicleDAO, firstVehicle, firstDriver);
            registerVehicle(vehicleDAO, secondVehicle, secondDriver);
            registerVehicle(vehicleDAO, thirdVehicle, thirdDriver);

            queueService.enqueue(firstVehicle);
            queueService.enqueue(secondVehicle);
            queueService.enqueue(thirdVehicle);

            LocalDateTime reservationStart = LocalDateTime.now().plusHours(1);
            Reservation reservation = reservationService.createReservation(secondDriver, secondVehicle, "BAY-04",
                    new TimeSlot(reservationStart, reservationStart.plusHours(1)));
            if (!reservationDAO.insert(reservation.getReservationId(), secondDriver,
                    secondVehicle.getVin(), "BAY-04",
                    Timestamp.valueOf(reservation.getTimeSlot().getStartTime()),
                    Timestamp.valueOf(reservation.getTimeSlot().getEndTime()), reservation.getStatus().name())) {
                System.err.println("Seed reservation was created in memory but not saved to the database.");
            }
        } catch (Exception e) {
            System.err.println("Seed initialization: " + e.getMessage());
        }
    }

    private static void registerVehicle(VehicleDAO vehicleDAO, Vehicle vehicle, Driver driver) {
        if (!vehicleDAO.register(vehicle, driver)) {
            System.err.println("Seed driver/vehicle was initialized in memory but not saved to the database: "
                    + vehicle.getVin());
        }
    }
}
