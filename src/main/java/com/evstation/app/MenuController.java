package com.evstation.app;

import com.evstation.analytics.StationAnalytics;
import com.evstation.concurrency.ChargingSimulationTask;
import com.evstation.concurrency.PowerLoadManager;
import com.evstation.concurrency.VehicleArrivalQueue;
import com.evstation.dao.ChargingBayDAO;
import com.evstation.dao.ReservationDAO;
import com.evstation.dao.TransactionDAO;
import com.evstation.dao.VehicleDAO;
import com.evstation.dao.WaitingQueueDAO;
import com.evstation.filehandling.StationFileWriter;
import com.evstation.generics.RecordManager;
import com.evstation.layout.StationGridManager;
import com.evstation.model.Bill;
import com.evstation.repository.ReservationRepository;
import com.evstation.repository.SessionHistory;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.BayAllocationService;
import com.evstation.service.BillingService;
import com.evstation.service.QueueManagerService;
import com.evstation.service.ReservationService;
import com.evstation.strategy.pricing.DynamicTariffStrategy;
import com.evstation.strategy.priority.UnifiedPriorityStrategy;
import com.evstation.validation.InputValidator;
import com.evstation.validation.ReceiptFormatter;

import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;

public class MenuController {
    private final Scanner scanner;
    private final VehicleOperationsController vehicleOperations;
    private final ChargingOperationsController chargingOperations;
    private final ReservationOperationsController reservationOperations;
    private final StationReportController reportController;
    private final VehicleArrivalDemo arrivalDemo;
    private final Map<String, Thread> activeThreadsByBay;

    public MenuController() {
        scanner = new Scanner(System.in);

        StationGridManager gridManager = new StationGridManager();
        VehicleRegistry vehicleRegistry = new VehicleRegistry();
        SessionHistory sessionHistory = new SessionHistory();
        ReservationRepository reservationRepository = new ReservationRepository();
        WaitingQueueDAO waitingQueueDAO = new WaitingQueueDAO();
        QueueManagerService queueService = new QueueManagerService(
                new UnifiedPriorityStrategy(), vehicleRegistry.getDriverMap(), waitingQueueDAO);
        BayAllocationService allocationService = new BayAllocationService(gridManager);
        ReservationService reservationService =
                new ReservationService(reservationRepository, gridManager);
        BillingService billingService = new BillingService(new DynamicTariffStrategy());
        ReceiptFormatter receiptFormatter = new ReceiptFormatter();

        Map<String, ChargingSimulationTask> activeTasksByBay = new HashMap<>();
        activeThreadsByBay = new HashMap<>();
        RecordManager<Bill> billingLedger = new RecordManager<>();
        VehicleDAO vehicleDAO = new VehicleDAO();
        ChargingBayDAO bayDAO = new ChargingBayDAO();
        ReservationDAO reservationDAO = new ReservationDAO();
        TransactionDAO transactionDAO = new TransactionDAO();
        StationFileWriter fileWriter = new StationFileWriter();
        PowerLoadManager powerLoadManager = new PowerLoadManager(150.0);

        StationInitializer.initialize(gridManager, vehicleRegistry, queueService,
                reservationService, vehicleDAO, bayDAO, reservationDAO, waitingQueueDAO);
        vehicleOperations = new VehicleOperationsController(scanner, gridManager, vehicleRegistry,
                queueService, allocationService, vehicleDAO, bayDAO, fileWriter, activeTasksByBay);
        chargingOperations = new ChargingOperationsController(scanner, gridManager, vehicleRegistry,
                sessionHistory, allocationService, billingService, receiptFormatter, bayDAO,
                transactionDAO, fileWriter, powerLoadManager, activeTasksByBay,
                activeThreadsByBay, billingLedger);
        reservationOperations = new ReservationOperationsController(scanner, vehicleRegistry,
                reservationRepository, reservationService, reservationDAO, bayDAO, fileWriter);
        reportController = new StationReportController(
                billingLedger, new StationAnalytics(), fileWriter, vehicleRegistry, transactionDAO);
        arrivalDemo = new VehicleArrivalDemo(
                vehicleRegistry, queueService, new VehicleArrivalQueue(5));
    }

    public void run() {
        boolean running = true;
        try {
            while (running) {
                printMenu();
                System.out.print("Select an option [0-13]: ");
                int choice = InputValidator.parseIntSafe(scanner.nextLine(), -1);
                switch (choice) {
                    case 1 -> vehicleOperations.viewGridMap();
                    case 2 -> vehicleOperations.registerVehicleAndDriver();
                    case 3 -> vehicleOperations.viewWaitingQueue();
                    case 4 -> vehicleOperations.enqueueVehicle();
                    case 5 -> vehicleOperations.allocateBayAndDock();
                    case 6 -> chargingOperations.startChargingAtDockedBay();
                    case 7 -> chargingOperations.settleBillAndReleaseBay();
                    case 8 -> reservationOperations.bookTimeSlotReservation();
                    case 9 -> reservationOperations.viewAndCancelReservations();
                    case 10 -> reservationOperations.checkInReservation();
                    case 11 -> reportController.viewLedgerAndAnalytics();
                    case 12 -> reportController.exportReports();
                    case 13 -> arrivalDemo.run();
                    case 0 -> {
                        System.out.println("Shutting down VoltGrid Hub. Drive safe!");
                        running = false;
                    }
                    default -> System.out.println("Invalid selection. Enter a number 0 to 13.");
                }
            }
        } finally {
            waitForChargingThreads();
        }
    }

    private void waitForChargingThreads() {
        boolean interrupted = false;
        for (Thread thread : activeThreadsByBay.values()) {
            while (thread.isAlive()) {
                try {
                    thread.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    private void printMenu() {
        System.out.println("\n=======================================================");
        System.out.println("     VOLTGRID V2 - CONCURRENT EV CHARGING & BOOKING    ");
        System.out.println("=======================================================");
        System.out.println("1.  View Physical Lot 2D Grid & Bay Status");
        System.out.println("2.  Register New Vehicle & Driver");
        System.out.println("3.  View Prioritized Waiting Line (Unified Engine)");
        System.out.println("4.  Enqueue Vehicle into Waiting Line");
        System.out.println("5.  Allocate Bay to Next Queued Vehicle");
        System.out.println("6.  Start Charging at a Docked Bay (Runs in Background)");
        System.out.println("7.  Settle Bill & Release Bay (Checkout)");
        System.out.println("8.  Book Advance Time-Slot Reservation (Conflict Guard)");
        System.out.println("9.  View & Cancel Active Reservations");
        System.out.println("10. Check-in Reserved Vehicle to its Bay");
        System.out.println("11. View Station Financials & Revenue Ledger");
        System.out.println("12. Export Vehicle CSV and View Activity Log");
        System.out.println("13. Run Vehicle Arrival Producer-Consumer Demo");
        System.out.println("0.  Exit System");
        System.out.println("=======================================================");
    }
}
