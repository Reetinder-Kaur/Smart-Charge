package com.evstation.validation;

import com.evstation.exception.InvalidBatteryLevelException;

public class InputValidatorTest {
    public static int run() {
        check(InputValidator.isValidVin("1hgcr2f83ha000101"),
                "VIN validation should accept lowercase input");
        check(!InputValidator.isValidVin("1HGCR2F83HA00010I"),
                "VIN validation should reject forbidden letters");
        check(InputValidator.isValidPlate("ev-car-55"),
                "Plate validation should accept lowercase input");
        check(!InputValidator.isValidPlate("EV@CAR"),
                "Plate validation should reject unsupported characters");

        check(InputValidator.isValidBatteryCapacity(60.0),
                "Positive finite battery capacity should be valid");
        check(!InputValidator.isValidBatteryCapacity(0.0),
                "Zero battery capacity should be invalid");
        check(!InputValidator.isValidBatteryCapacity(Double.NaN),
                "NaN battery capacity should be invalid");

        rejectsSoc(Double.NaN);
        rejectsSoc(Double.POSITIVE_INFINITY);
        rejectsSoc(-1.0);
        rejectsSoc(101.0);
        return 11;
    }

    private static void rejectsSoc(double soc) {
        try {
            InputValidator.validateBatterySoc(soc);
            throw new AssertionError("Invalid battery percentage should be rejected: " + soc);
        } catch (InvalidBatteryLevelException expected) {
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
