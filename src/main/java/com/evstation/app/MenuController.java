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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public class MenuController {
    private final Scanner scanner;
    private final VehicleOperationsController vehicleOperations;
    private final ChargingOperationsController chargingOperations;
    private final ReservationOperationsController reservationOperations;
    private final StationReportController reportController;
    private final VehicleArrivalDemo arrivalDemo;
    private final ExecutorService chargingExecutor;
    private final Semaphore activeChargingSlots;
    private final Semaphore queuedChargingSlots;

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
        Map<String, Future<?>> activeFuturesByBay = new HashMap<>();
        int availableProcessors = Runtime.getRuntime().availableProcessors();
        int defaultActiveTasks = Math.min(8, Math.max(2, availableProcessors));
        int activeTaskLimit = readPositiveInteger("VOLTGRID_CHARGING_THREADS", defaultActiveTasks);
        int queueCapacity = readPositiveInteger("VOLTGRID_CHARGING_QUEUE_CAPACITY", 32);
        chargingExecutor = createChargingExecutor();
        activeChargingSlots = new Semaphore(activeTaskLimit, true);
        queuedChargingSlots = new Semaphore(queueCapacity, true);
        List<Bill> billingLedger = new ArrayList<>();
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
                activeFuturesByBay, this::submitChargingTask, billingLedger);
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
            shutdownChargingExecutor();
        }
    }

    static ExecutorService createChargingExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    static boolean reserveChargingSlot(Semaphore activeSlots, Semaphore queuedSlots) {
        try {
            if (activeSlots.tryAcquire(0, TimeUnit.NANOSECONDS)) return true;
            if (queuedSlots.tryAcquire(0, TimeUnit.NANOSECONDS)) return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("Interrupted while checking charging capacity.", e);
        }
        throw new RejectedExecutionException("Charging capacity and pending queue are full.");
    }

    private static int readPositiveInteger(String name, int defaultValue) {
        String configuredValue = System.getenv(name);
        if (configuredValue == null || configuredValue.isBlank()) return defaultValue;

        try {
            int value = Integer.parseInt(configuredValue.trim());
            if (value > 0) return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be a positive integer.", e);
        }
        throw new IllegalArgumentException(name + " must be a positive integer.");
    }

    private Future<?> submitChargingTask(ChargingSimulationTask task) {
        boolean activeSlotReserved = reserveChargingSlot(activeChargingSlots, queuedChargingSlots);
        boolean queuedSlotReserved = !activeSlotReserved;
        try {
            return chargingExecutor.submit(() ->
                    runChargingTask(task, activeSlotReserved, queuedSlotReserved));
        } catch (RejectedExecutionException e) {
            if (activeSlotReserved) activeChargingSlots.release();
            if (queuedSlotReserved) queuedChargingSlots.release();
            throw e;
        }
    }

    private void runChargingTask(ChargingSimulationTask task,
                                 boolean activeSlotReserved, boolean queuedSlotReserved) {
        boolean activeSlotHeld = activeSlotReserved;
        boolean queuedSlotHeld = queuedSlotReserved;
        try {
            if (queuedSlotHeld) {
                activeChargingSlots.acquire();
                activeSlotHeld = true;
                queuedChargingSlots.release();
                queuedSlotHeld = false;
            }
            task.run();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for charging capacity.", e);
        } finally {
            if (activeSlotHeld) activeChargingSlots.release();
            if (queuedSlotHeld) queuedChargingSlots.release();
        }
    }

    private void shutdownChargingExecutor() {
        chargingExecutor.close();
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
