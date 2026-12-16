package com.evstation.analytics;

import com.evstation.model.Bill;
import com.evstation.model.Vehicle;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public class StationAnalytics {
    public List<Vehicle> lowBattery(List<Vehicle> vehicles, double limit) {
        return vehicles.stream()
                .filter(v -> v.getCurrentSocPercent() < limit)
                .sorted(Comparator.comparingDouble(Vehicle::getCurrentSocPercent))
                .collect(Collectors.toList());
    }

    public double revenue(List<Bill> bills) {
        return bills.stream().mapToDouble(Bill::getTotalPayable).sum();
    }

    public List<Bill> topBills(List<Bill> bills, int limit) {
        return bills.stream()
                .sorted(Comparator.comparingDouble(Bill::getTotalPayable).reversed())
                .distinct()
                .limit(limit)
                .collect(Collectors.toList());
    }

    public double highestEnergy(List<Bill> bills) {
        return bills.stream()
                .mapToDouble(Bill::getEnergyKwh)
                .max()
                .orElse(0.0);
    }

    public List<Bill> skipBills(List<Bill> bills, int count) {
        return bills.stream()
                .skip(count)
                .collect(Collectors.toList());
    }
}
