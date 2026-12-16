package com.evstation.app;

import com.evstation.dao.ReservationDAO;
import com.evstation.dao.ChargingBayDAO;
import com.evstation.enums.MembershipTier;
import com.evstation.exception.BayUnavailableException;
import com.evstation.exception.ReservationConflictException;
import com.evstation.filehandling.StationFileWriter;
import com.evstation.model.*;
import com.evstation.repository.ReservationRepository;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.ReservationService;
import com.evstation.validation.InputValidator;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Scanner;

public class ReservationOperationsController {
    private final Scanner scanner;
    private final VehicleRegistry vehicleRegistry;
    private final ReservationRepository reservationRepository;
    private final ReservationService reservationService;
    private final ReservationDAO reservationDAO;
    private final ChargingBayDAO bayDAO;
    private final StationFileWriter fileWriter;

    public ReservationOperationsController(Scanner scanner, VehicleRegistry vehicleRegistry,
                                           ReservationRepository reservationRepository,
                                           ReservationService reservationService,
                                           ReservationDAO reservationDAO, ChargingBayDAO bayDAO,
                                           StationFileWriter fileWriter) {
        this.scanner = scanner;
        this.vehicleRegistry = vehicleRegistry;
        this.reservationRepository = reservationRepository;
        this.reservationService = reservationService;
        this.reservationDAO = reservationDAO;
        this.bayDAO = bayDAO;
        this.fileWriter = fileWriter;
    }

    public void bookTimeSlotReservation() {
        System.out.println("\n--- BOOK ADVANCE TIME-SLOT RESERVATION ---");
        System.out.print("Enter Vehicle VIN: ");
        String vin = scanner.nextLine().trim();
        Vehicle vehicle = vehicleRegistry.findByVin(vin);
        if (vehicle == null) {
            System.out.println("Error: Vehicle not registered. Use Option 2 first.");
            return;
        }

        Driver driver = vehicleRegistry.findDriverByVin(vin);
        if (driver == null) {
            driver = new Driver("DRV-" + vehicle.getLicensePlate(), "Driver", "555-0000",
                    MembershipTier.STANDARD, 50.0);
        }

        System.out.print("Enter Bay ID to reserve (e.g. BAY-01, BAY-02): ");
        String bayId = scanner.nextLine().trim().toUpperCase();
        System.out.print("Reservation starts in how many hours from now? [e.g. 2]: ");
        int hoursAhead = InputValidator.parseIntSafe(scanner.nextLine(), 1);
        System.out.print("Duration of slot in minutes [e.g. 60]: ");
        int durationMinutes = InputValidator.parseIntSafe(scanner.nextLine(), 60);

        LocalDateTime start = LocalDateTime.now().plusHours(hoursAhead);
        TimeSlot slot = new TimeSlot(start, start.plusMinutes(durationMinutes));
        try {
            Reservation reservation = reservationService.createReservation(driver, vehicle, bayId, slot);
            boolean persisted = reservationDAO.insert(reservation.getReservationId(), reservation.getDriver(),
                    reservation.getVehicle().getVin(),
                    reservation.getBay().getBayId(),
                    Timestamp.valueOf(reservation.getTimeSlot().getStartTime()),
                    Timestamp.valueOf(reservation.getTimeSlot().getEndTime()),
                    reservation.getStatus().name());
            if (!persisted) {
                reservationService.cancelReservation(reservation.getReservationId());
                System.err.println("Booking rejected: reservation could not be saved to the database.");
                return;
            }
            fileWriter.appendActivity("Reservation " + reservation.getReservationId()
                    + " created for " + vehicle.getLicensePlate());
            System.out.println("\n>>> RESERVATION CONFIRMED! <<<");
            System.out.println("Reservation ID : " + reservation.getReservationId());
            System.out.println("Bay Reserved   : " + reservation.getBay().getBayId());
            System.out.println("Vehicle        : " + reservation.getVehicle().getLicensePlate());
            System.out.println("Scheduled Slot : " + reservation.getTimeSlot());
        } catch (ReservationConflictException e) {
            System.err.println("\n>>> BOOKING REJECTED (CONFLICT DETECTED) <<<");
            System.err.println(e.getMessage());
            System.err.println("Colliding Slot: " + e.getConflictingSlot());
        } catch (BayUnavailableException e) {
            System.err.println("\n>>> BOOKING REJECTED: " + e.getMessage());
        }
    }

    public void viewAndCancelReservations() {
        System.out.println("\n--- ADVANCE RESERVATIONS ---");
        Collection<Reservation> reservations = reservationRepository.getAllReservations();
        if (reservations.isEmpty()) {
            System.out.println("No reservations on record.");
            return;
        }

        for (Reservation reservation : reservations) {
            System.out.println("  " + reservation);
        }

        System.out.print("\nEnter Reservation ID to cancel (or press Enter to skip): ");
        String reservationId = scanner.nextLine().trim();
        if (!reservationId.isEmpty()) {
            boolean success = reservationService.cancelReservation(reservationId);
            if (success) {
                if (!reservationDAO.updateStatus(reservationId, "CANCELLED"))
                    System.err.println("WARNING: Cancellation was applied in memory but not saved to the database.");
                fileWriter.appendActivity("Reservation " + reservationId + " cancelled");
                System.out.println("Reservation " + reservationId + " cancelled successfully. Slot freed.");
            } else {
                System.out.println("Reservation not found or already inactive.");
            }
        }
    }

    public void checkInReservation() {
        System.out.print("Enter Reservation ID to check in: ");
        String reservationId = scanner.nextLine().trim();
        boolean success = reservationService.checkInReservation(reservationId);
        if (success) {
            if (!reservationDAO.updateStatus(reservationId, "CHECKED_IN"))
                System.err.println("WARNING: Check-in was applied in memory but not saved to the database.");
            Reservation reservation = reservationRepository.findById(reservationId);
            if (reservation != null) {
                var bay = reservation.getBay();
                if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(),
                        bay.getConnectorType().name(), bay.getChargerUnit().getMaxPowerKw(),
                        bay.getStatus().name(), reservation.getVehicle().getVin())) {
                    System.err.println("WARNING: Checked-in bay status was not saved to the database.");
                }
            }
            fileWriter.appendActivity("Reservation " + reservationId + " checked in");
            System.out.println("Check-in successful! Vehicle docked in its reserved bay. Proceed to Option 6 to start charging.");
        } else {
            System.out.println("Check-in failed. Verify reservation ID and that the bay is currently free.");
        }
    }
}
