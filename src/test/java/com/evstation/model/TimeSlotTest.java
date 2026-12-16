package com.evstation.model;

import java.time.LocalDateTime;

public class TimeSlotTest {
    public static int run() {
        LocalDateTime start = LocalDateTime.now();
        TimeSlot first = new TimeSlot(start, start.plusHours(2));
        TimeSlot second = new TimeSlot(start.plusHours(1), start.plusHours(3));
        check(first.overlapsWith(second), "Overlapping slots should be detected");

        boolean rejected = false;
        try {
            new TimeSlot(start, start.minusMinutes(1));
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        check(rejected, "End time before start should be rejected");
        return 2;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
