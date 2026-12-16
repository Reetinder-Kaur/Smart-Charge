package com.evstation.analytics;

import com.evstation.enums.ConnectorType;
import com.evstation.enums.PaymentMode;
import com.evstation.model.Bill;
import com.evstation.model.PersonalEV;
import com.evstation.model.Vehicle;

import java.util.List;

public class StationAnalyticsTest {
    public static int run() {
        StationAnalytics analytics = new StationAnalytics();
        Vehicle lowest = new PersonalEV(
                "1HGCR2F83HA000101", "EV-LOW-01", "Low", ConnectorType.CCS2, 60.0, 5.0);
        Vehicle mid = new PersonalEV(
                "1HGCR2F83HA000102", "EV-MID-01", "Mid", ConnectorType.CCS2, 60.0, 20.0);
        Vehicle high = new PersonalEV(
                "1HGCR2F83HA000103", "EV-HIGH-01", "High", ConnectorType.CCS2, 60.0, 80.0);
        List<Vehicle> lowBattery = analytics.lowBattery(List.of(lowest, mid, high), 30.0);
        check(lowBattery.size() == 2, "Low-battery filter should select vehicles below the limit");
        check(lowBattery.get(0).equals(lowest), "Low-battery results should be sorted by SoC");

        Bill smallerBill = bill("INV-SMALL", 5.0, 10.0);
        Bill largerBill = bill("INV-LARGE", 15.0, 25.0);
        List<Bill> bills = List.of(smallerBill, largerBill);
        check(analytics.revenue(bills) == 35.0, "Revenue should sum bill amounts");
        check(analytics.highestEnergy(bills) == 15.0, "Highest-energy report should return the maximum");
        check(analytics.topBills(bills, 1).get(0) == largerBill,
                "Top-bill report should sort by amount descending");
        return 5;
    }

    private static Bill bill(String invoice, double energy, double total) {
        return new Bill(invoice, null, 0.25, energy, total, 0.0, 0.0,
                total, PaymentMode.WALLET);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
