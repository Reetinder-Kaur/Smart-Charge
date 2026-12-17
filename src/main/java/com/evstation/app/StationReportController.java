package com.evstation.app;

import com.evstation.analytics.StationAnalytics;
import com.evstation.comparator.BillAmountComparator;
import com.evstation.filehandling.StationFileWriter;
import com.evstation.generics.RecordManager;
import com.evstation.dao.TransactionDAO;
import com.evstation.database.DatabaseManager;
import com.evstation.model.Bill;
import com.evstation.model.Vehicle;
import com.evstation.repository.VehicleRegistry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class StationReportController {
    private final RecordManager<Bill> billingLedger;
    private final StationAnalytics analytics;
    private final StationFileWriter fileWriter;
    private final VehicleRegistry vehicleRegistry;
    private final TransactionDAO transactionDAO;

    public StationReportController(RecordManager<Bill> billingLedger, StationAnalytics analytics,
                                   StationFileWriter fileWriter, VehicleRegistry vehicleRegistry,
                                   TransactionDAO transactionDAO) {
        this.billingLedger = billingLedger;
        this.analytics = analytics;
        this.fileWriter = fileWriter;
        this.vehicleRegistry = vehicleRegistry;
        this.transactionDAO = transactionDAO;
    }

    public void viewLedgerAndAnalytics() {
        System.out.println("\n================ STATION REVENUE & INVOICE LEDGER ================");
        if (DatabaseManager.hasSuccessfulConnection()) {
            List<TransactionDAO.TransactionSummary> savedBills = transactionDAO.findAllSummaries();
            if (!savedBills.isEmpty()) {
                double revenue = 0.0;
                double energy = 0.0;
                for (var bill : savedBills) {
                    System.out.printf("  %s | Session %s | %.2f kWh | $%.2f%n",
                            bill.invoice(), bill.sessionId(), bill.energyKwh(), bill.amount());
                    revenue += bill.amount();
                    energy += bill.energyKwh();
                }
                System.out.printf("Total Bills: %d | Total Energy: %.2f kWh | Total Revenue: $%.2f%n",
                        savedBills.size(), energy, revenue);
                System.out.println("==================================================================");
                return;
            }
        }
        if (billingLedger.size() == 0) {
            System.out.println("No completed bills yet.");
            return;
        }

        List<Bill> sorted = new ArrayList<>(billingLedger.getRecords());
        sorted.sort(new BillAmountComparator());

        double totalRevenue = 0.0;
        double totalKwh = 0.0;
        for (Bill bill : sorted) {
            System.out.println("  " + bill);
            totalRevenue += bill.getTotalPayable();
            totalKwh += bill.getEnergyKwh();
        }

        System.out.println("------------------------------------------------------------------");
        double topBillAmount = sorted.get(0).getTotalPayable();
        System.out.printf("Total Sessions: %d | Total Energy: %.2f kWh | Total Revenue: $%.2f\n",
                sorted.size(), totalKwh, totalRevenue);
        System.out.printf("Highest Energy Session: %.2f kWh | Top Bill Revenue: $%.2f\n",
                analytics.highestEnergy(sorted),
                topBillAmount);
        System.out.println("==================================================================");
    }

    public void exportReports() {
        List<Vehicle> vehicles = new ArrayList<>(vehicleRegistry.getAllVehicles());
        try {
            String csvPath = fileWriter.writeVehicleCsv(vehicles);
            System.out.println("Vehicle CSV saved to: " + csvPath);
        } catch (IOException e) {
            System.err.println("CSV file error: " + e.getMessage());
        }

        List<Vehicle> lowBattery = analytics.lowBattery(vehicles, 30.0);
        System.out.println("\nLow battery vehicles (<30%):");
        if (lowBattery.isEmpty()) {
            System.out.println("None");
        } else {
            lowBattery.forEach(vehicle -> System.out.println("  " + vehicle));
        }

        System.out.println("\nStation activity:");
        System.out.println(fileWriter.readActivity());
    }
}
