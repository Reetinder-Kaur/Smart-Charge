package com.evstation.app;

import com.evstation.concurrency.ChargingSimulationTask;
import com.evstation.dao.ChargingBayDAO;
import com.evstation.dao.VehicleDAO;
import com.evstation.enums.BayStatus;
import com.evstation.enums.ConnectorType;
import com.evstation.enums.MembershipTier;
import com.evstation.exception.BayUnavailableException;
import com.evstation.exception.DuplicateVehicleException;
import com.evstation.exception.InvalidBatteryLevelException;
import com.evstation.layout.StationGridManager;
import com.evstation.model.ChargingBay;
import com.evstation.model.CommercialEV;
import com.evstation.model.Driver;
import com.evstation.model.EmergencyEV;
import com.evstation.model.PersonalEV;
import com.evstation.model.Vehicle;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.BayAllocationService;
import com.evstation.service.QueueManagerService;
import com.evstation.strategy.priority.UnifiedPriorityStrategy;
import com.evstation.validation.InputValidator;
import com.evstation.filehandling.StationFileWriter;

import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class VehicleOperationsController {
    private final Scanner scanner;
    private final StationGridManager gridManager;
    private final VehicleRegistry vehicleRegistry;
    private final QueueManagerService queueService;
    private final BayAllocationService allocationService;
    private final VehicleDAO vehicleDAO;
    private final ChargingBayDAO bayDAO;
    private final StationFileWriter fileWriter;
    private final Map<String, ChargingSimulationTask> activeTasksByBay;

    public VehicleOperationsController(Scanner scanner, StationGridManager gridManager,
                                       VehicleRegistry vehicleRegistry, QueueManagerService queueService,
                                       BayAllocationService allocationService, VehicleDAO vehicleDAO,
                                       ChargingBayDAO bayDAO, StationFileWriter fileWriter,
                                       Map<String, ChargingSimulationTask> activeTasksByBay) {
        this.scanner = scanner;
        this.gridManager = gridManager;
        this.vehicleRegistry = vehicleRegistry;
        this.queueService = queueService;
        this.allocationService = allocationService;
        this.vehicleDAO = vehicleDAO;
        this.bayDAO = bayDAO;
        this.fileWriter = fileWriter;
        this.activeTasksByBay = activeTasksByBay;
    }

    public void viewGridMap() {
        System.out.println(gridManager.renderAsciiGridMap());
        System.out.printf("Total Lot Occupancy: %.1f%%\n", gridManager.calculateOccupancyPercentage());

        if (!activeTasksByBay.isEmpty()) {
            System.out.println("--- LIVE ACTIVE CHARGING BAYS ---");
            for (Map.Entry<String, ChargingSimulationTask> entry : activeTasksByBay.entrySet()) {
                ChargingSimulationTask task = entry.getValue();
                Vehicle vehicle = task.getSession().getVehicle();
                String status = task.isFinished() ? "FINISHED (Ready for Checkout)"
                        : task.isStarted() ? "CHARGING IN PROGRESS" : "QUEUED";
                System.out.printf("  %s: %s | Battery: %.1f%% / %.1f%% | %s\n",
                        entry.getKey(), vehicle.getLicensePlate(), vehicle.getCurrentSocPercent(),
                        task.getTargetSoc(), status);
            }
        }
    }

    public void registerVehicleAndDriver() {
        System.out.println("\n--- REGISTER NEW VEHICLE & DRIVER ---");
        System.out.print("Enter 17-char VIN (or press Enter for auto-gen): ");
        String vin = scanner.nextLine().trim();
        if (vin.isEmpty()) {
            vin = "1FA6P8CF4H5" + (System.currentTimeMillis() % 1000000);
            while (vin.length() < 17) vin += "0";
            System.out.println("Generated VIN: " + vin);
        }

        if (!InputValidator.isValidVin(vin)) {
            System.out.println("Error: Invalid VIN format. Must be 17 alphanumeric characters.");
            return;
        }

        System.out.print("Enter License Plate (e.g. EV-CAR-55): ");
        String plate = scanner.nextLine().trim();
        if (!InputValidator.isValidPlate(plate)) {
            System.out.println("Error: Invalid license plate.");
            return;
        }

        System.out.print("Enter Driver Name: ");
        String driverName = scanner.nextLine().trim();
        if (driverName.isEmpty() || driverName.length() > 100) {
            System.out.println("Error: Driver name must be between 1 and 100 characters.");
            return;
        }

        System.out.print("Enter Model Name: ");
        String model = scanner.nextLine().trim();
        System.out.print("Select Plug [1. CCS2, 2. TYPE_2, 3. CHADEMO, 4. GB_T]: ");
        int plugChoice = InputValidator.parseIntSafe(scanner.nextLine(), 1);
        ConnectorType connector = switch (plugChoice) {
            case 2 -> ConnectorType.TYPE_2;
            case 3 -> ConnectorType.CHADEMO;
            case 4 -> ConnectorType.GB_T;
            default -> ConnectorType.CCS2;
        };

        System.out.print("Enter Battery Capacity in kWh [e.g. 60.0]: ");
        double capacity = InputValidator.parseDoubleSafe(scanner.nextLine(), 60.0);
        if (!InputValidator.isValidBatteryCapacity(capacity)) {
            System.out.println("Error: Battery capacity must be a finite value greater than zero.");
            return;
        }
        System.out.print("Enter Current Battery SoC % [0 - 100]: ");
        double soc = InputValidator.parseDoubleSafe(scanner.nextLine(), 25.0);

        try {
            InputValidator.validateBatterySoc(soc);
            System.out.print("Type [1. Personal, 2. Fleet, 3. Emergency]: ");
            int type = InputValidator.parseIntSafe(scanner.nextLine(), 1);
            Vehicle vehicle = switch (type) {
                case 2 -> new CommercialEV(vin, plate, model, connector, capacity, soc, "MetroLogistics");
                case 3 -> new EmergencyEV(vin, plate, model, connector, capacity, soc, "Metro Ambulance");
                default -> new PersonalEV(vin, plate, model, connector, capacity, soc);
            };

            Driver driver = new Driver("DRV-" + plate, driverName, "555-0199",
                    MembershipTier.STANDARD, 50.0);
            if (!vehicleDAO.register(vehicle, driver)) {
                System.err.println("Registration rejected: vehicle and driver could not be saved to the database.");
                return;
            }
            vehicleRegistry.registerVehicle(vehicle, driver);
            fileWriter.appendActivity("Registered vehicle " + vehicle.getLicensePlate());
            System.out.println("Successfully registered: " + vehicle);
        } catch (InvalidBatteryLevelException | DuplicateVehicleException e) {
            System.err.println("Registration Rejected: " + e.getMessage());
        }
    }

    public void viewWaitingQueue() {
        System.out.println("\n--- PRIORITIZED WAITING LINE ---");
        List<Vehicle> queue = queueService.getQueueSnapshot();
        if (queue.isEmpty()) {
            System.out.println("Waiting line is empty.");
            return;
        }

        int rank = 1;
        UnifiedPriorityStrategy strategy = new UnifiedPriorityStrategy();
        for (Vehicle vehicle : queue) {
            Driver driver = vehicleRegistry.findDriverByVin(vehicle.getVin());
            double score = strategy.computeScore(vehicle, driver, 0);
            System.out.printf("  Rank %d: %s | Priority Score: %.1f\n", rank++, vehicle, score);
        }
    }

    public void enqueueVehicle() {
        System.out.print("Enter VIN to enqueue: ");
        String vin = scanner.nextLine().trim();
        Vehicle vehicle = vehicleRegistry.findByVin(vin);
        if (vehicle == null) {
            System.out.println("Error: Vehicle not found in registry. Register it first (Option 2).");
            return;
        }
        boolean persisted = queueService.enqueue(vehicle);
        System.out.println("Vehicle added to prioritized waiting line.");
        if (!persisted) System.err.println("WARNING: Queue entry is in memory but was not saved to the database.");
    }

    public void allocateBayAndDock() {
        Vehicle vehicle = queueService.dequeue();
        if (vehicle == null) {
            System.out.println("No vehicles waiting in queue.");
            return;
        }

        try {
            ChargingBay bay = allocationService.allocateBayForVehicle(vehicle);
            if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(),
                    bay.getConnectorType().name(), bay.getChargerUnit().getMaxPowerKw(),
                    bay.getStatus().name(), vehicle.getVin())) {
                allocationService.releaseBay(bay);
                if (!queueService.enqueue(vehicle))
                    System.err.println("WARNING: Vehicle was returned to the in-memory queue only.");
                System.err.println("Allocation cancelled: bay assignment could not be saved to the database.");
                return;
            }
            fileWriter.appendActivity("Docked " + vehicle.getLicensePlate() + " at " + bay.getBayId());
            System.out.printf("SUCCESS: Docked %s into %s (%s, %.1f kW)\n",
                    vehicle.getLicensePlate(), bay.getBayId(), bay.getConnectorType(),
                    bay.getChargerUnit().getMaxPowerKw());
        } catch (BayUnavailableException e) {
            System.err.printf("Allocation Failed: %s\n", e.getMessage());
            System.out.println("Returning vehicle back to queue...");
            if (!queueService.enqueue(vehicle))
                System.err.println("WARNING: Requeued vehicle is in memory but was not saved to the database.");
        }
    }
}
