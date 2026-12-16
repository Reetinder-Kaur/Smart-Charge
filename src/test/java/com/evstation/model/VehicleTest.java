package com.evstation.model;

import com.evstation.enums.ConnectorType;

public class VehicleTest {
    public static int run() {
        Vehicle vehicle = new PersonalEV(
                "1HGCR2F83HA000101", "EV-TEST-01", "Test EV",
                ConnectorType.CCS2, 60.0, 150.0);
        check(vehicle.getCurrentSocPercent() == 100.0,
                "Battery percentage should be capped at 100");

        Vehicle first = new PersonalEV(
                "1HGCR2F83HA000101", "EV-1", "Test One",
                ConnectorType.CCS2, 60.0, 50.0);
        Vehicle second = new PersonalEV(
                "1HGCR2F83HA000101", "EV-2", "Test Two",
                ConnectorType.CCS2, 70.0, 40.0);
        check(first.equals(second), "Vehicles with the same VIN should be equal");
        return 2;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
