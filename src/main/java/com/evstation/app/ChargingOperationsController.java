package com.evstation.app;

import com.evstation.concurrency.ChargingSimulationTask;
import com.evstation.concurrency.PowerLoadManager;
import com.evstation.dao.ChargingBayDAO;
import com.evstation.dao.TransactionDAO;
import com.evstation.dao.ChargingSessionDAO;
import com.evstation.enums.BayStatus;
import com.evstation.enums.MembershipTier;
import com.evstation.enums.PaymentMode;
import com.evstation.generics.RecordManager;
import com.evstation.layout.StationGridManager;
import com.evstation.model.*;
import com.evstation.repository.SessionHistory;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.BayAllocationService;
import com.evstation.service.BillingService;
import com.evstation.filehandling.StationFileWriter;
import com.evstation.validation.InputValidator;
import com.evstation.validation.ReceiptFormatter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class ChargingOperationsController {
    private final Scanner scanner;
    private final StationGridManager gridManager;
    private final VehicleRegistry vehicleRegistry;
    private final SessionHistory sessionHistory;
    private final BayAllocationService allocationService;
    private final BillingService billingService;
    private final ReceiptFormatter receiptFormatter;
    private final ChargingBayDAO bayDAO;
    private final TransactionDAO transactionDAO;
    private final StationFileWriter fileWriter;
    private final PowerLoadManager powerLoadManager;
    private final Map<String, ChargingSimulationTask> activeTasksByBay;
    private final Map<String, Thread> activeThreadsByBay;
    private final RecordManager<Bill> billingLedger;

    public ChargingOperationsController(Scanner scanner, StationGridManager gridManager,
                                        VehicleRegistry vehicleRegistry, SessionHistory sessionHistory,
                                        BayAllocationService allocationService, BillingService billingService,
                                        ReceiptFormatter receiptFormatter, ChargingBayDAO bayDAO,
                                        TransactionDAO transactionDAO, StationFileWriter fileWriter,
                                        PowerLoadManager powerLoadManager,
                                        Map<String, ChargingSimulationTask> activeTasksByBay,
                                        Map<String, Thread> activeThreadsByBay,
                                        RecordManager<Bill> billingLedger) {
        this.scanner = scanner;
        this.gridManager = gridManager;
        this.vehicleRegistry = vehicleRegistry;
        this.sessionHistory = sessionHistory;
        this.allocationService = allocationService;
        this.billingService = billingService;
        this.receiptFormatter = receiptFormatter;
        this.bayDAO = bayDAO;
        this.transactionDAO = transactionDAO;
        this.fileWriter = fileWriter;
        this.powerLoadManager = powerLoadManager;
        this.activeTasksByBay = activeTasksByBay;
        this.activeThreadsByBay = activeThreadsByBay;
        this.billingLedger = billingLedger;
    }

    public void startChargingAtDockedBay() {
        System.out.println("\n--- START CHARGING AT A DOCKED BAY ---");
        List<ChargingBay> dockedBays = new ArrayList<>();
        for (ChargingBay[] row : gridManager.getBayGrid()) {
            for (ChargingBay bay : row) {
                if (bay.getDockedVehicle() != null && bay.getStatus() == BayStatus.OCCUPIED
                        && !activeTasksByBay.containsKey(bay.getBayId())) {
                    dockedBays.add(bay);
                }
            }
        }

        if (dockedBays.isEmpty()) {
            System.out.println("No docked vehicles ready to start charging.");
            System.out.println("(Tip: Use Option 5 to dock a vehicle from the queue into a bay first!)");
            return;
        }

        System.out.println("Bays currently ready to begin charging:");
        for (ChargingBay bay : dockedBays) {
            System.out.printf("  - %s: %s (Current SoC: %.1f%%)\n", bay.getBayId(),
                    bay.getDockedVehicle().getLicensePlate(),
                    bay.getDockedVehicle().getCurrentSocPercent());
        }

        System.out.print("Enter Bay ID to start (e.g. " + dockedBays.get(0).getBayId() + "): ");
        String bayId = scanner.nextLine().trim().toUpperCase();
        ChargingBay targetBay = gridManager.getBayById(bayId);
        if (targetBay == null || targetBay.getDockedVehicle() == null
                || targetBay.getStatus() != BayStatus.OCCUPIED) {
            System.out.println("Invalid selection or bay is not currently ready to start.");
            return;
        }

        Vehicle vehicle = targetBay.getDockedVehicle();
        Driver driver = vehicleRegistry.findDriverByVin(vehicle.getVin());
        if (driver == null) {
            driver = new Driver("WALK-IN", "Guest Driver", "0000000000",
                    MembershipTier.STANDARD, 100.0);
        }

        ChargingSession session = new ChargingSession(vehicle, driver, targetBay);
        System.out.print("Enter target battery % [e.g. 80.0]: ");
        double target = InputValidator.parseDoubleSafe(scanner.nextLine(), 80.0);
        if (!Double.isFinite(target)) {
            System.out.println("Error: Target battery percentage must be a finite value.");
            return;
        }
        ChargingSessionDAO sessionDAO = new ChargingSessionDAO();
        if (!sessionDAO.insert(session)) {
            System.err.println("Charging start rejected: the session could not be saved to the database.");
            return;
        }

        ChargingSimulationTask task = new ChargingSimulationTask(session, target, powerLoadManager);
        Thread chargeThread = Thread.ofVirtual()
                .name("charging-" + targetBay.getBayId())
                .start(task);

        sessionHistory.recordNewSession(session);
        activeTasksByBay.put(targetBay.getBayId(), task);
        activeThreadsByBay.put(targetBay.getBayId(), chargeThread);

        System.out.printf(">>> [SUCCESS] %s at %s was submitted for background charging.\n",
                vehicle.getLicensePlate(), targetBay.getBayId());
        System.out.println("You can continue using the menu while the charging task runs.");
    }

    public void settleBillAndReleaseBay() {
        System.out.println("\n--- SETTLE BILL & RELEASE BAY ---");
        if (activeTasksByBay.isEmpty()) {
            System.out.println("No active charging sessions to settle.");
            return;
        }

        System.out.println("Active bays:");
        for (Map.Entry<String, ChargingSimulationTask> entry : activeTasksByBay.entrySet()) {
            ChargingSimulationTask task = entry.getValue();
            Vehicle vehicle = task.getSession().getVehicle();
            String status = task.isFinished() ? "FINISHED"
                    : task.isStarted() ? "CHARGING IN PROGRESS" : "QUEUED";
            System.out.printf("  - %s: %s (SoC: %.1f%%) | %s\n", entry.getKey(),
                    vehicle.getLicensePlate(), vehicle.getCurrentSocPercent(), status);
        }

        System.out.print("Enter Bay ID to settle and checkout: ");
        String bayId = scanner.nextLine().trim().toUpperCase();
        ChargingSimulationTask task = activeTasksByBay.get(bayId);
        Thread chargingThread = activeThreadsByBay.get(bayId);
        if (task == null || chargingThread == null) {
            System.out.println("No active charging session found on bay: " + bayId);
            return;
        }

        if (!task.isFinished()) {
            String status = task.isStarted() ? "charging" : "queued";
            System.out.printf("This task is %s. Wait for it to complete? (y/n): ", status);
            String answer = scanner.nextLine().trim().toLowerCase();
            if (answer.startsWith("y")) {
                System.out.println("Waiting for charging task to finish...");
            } else {
                System.out.println("Session remains charging in the background.");
                return;
            }
        }

        try {
            chargingThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Wait interrupted; checkout was cancelled.");
            return;
        }
        if (!task.isFinished()) {
            System.err.println("Checkout stopped: charging did not complete successfully.");
            return;
        }

        ChargingSession session = task.getSession();
        Bill bill = billingService.generateBill(session, PaymentMode.WALLET);
        if (!transactionDAO.insert(bill)) {
            System.err.println("Checkout stopped: bill was not saved to the database. Please retry checkout after fixing the database connection.");
            return;
        }
        if (bill.getPaymentMode() == PaymentMode.WALLET
                && !session.getDriver().debitWallet(bill.getTotalPayable())) {
            System.err.println("WARNING: Database wallet was charged, but the in-memory wallet balance was inconsistent.");
        }
        sessionHistory.completeSession(session);
        billingLedger.add(bill);
        String invoicePath = null;
        try {
            invoicePath = fileWriter.writeInvoice(bill);
        } catch (IOException e) {
            System.err.println("Invoice file error: " + e.getMessage());
        }
        fileWriter.appendActivity("Settled " + session.getVehicle().getLicensePlate()
                + " for $" + String.format("%.2f", bill.getTotalPayable()));
        System.out.println("\n" + receiptFormatter.formatReceipt(bill));
        if (invoicePath != null) {
            System.out.println("Invoice saved to: " + invoicePath);
        } else {
            System.out.println("Invoice was not saved.");
        }

        allocationService.releaseBay(session.getBay());
        bayDAO.upsert(session.getBay().getBayId(), session.getBay().getRow(),
                session.getBay().getCol(), session.getBay().getConnectorType().name(),
                session.getBay().getChargerUnit().getMaxPowerKw(),
                session.getBay().getStatus().name());
        activeTasksByBay.remove(bayId);
        activeThreadsByBay.remove(bayId);
        System.out.printf("Bay %s has been settled and is now set back to AVAILABLE!\n", bayId);
    }
}
