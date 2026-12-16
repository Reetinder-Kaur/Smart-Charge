package com.evstation.layout;

public class StationGridManagerTest {
    public static int run() {
        StationGridManager grid = new StationGridManager();
        check(grid.getBayGrid().length * grid.getBayGrid()[0].length == 8,
                "Grid should contain eight bays");
        check(grid.getBayById("BAY-01").isAvailable(),
                "First bay should be available initially");
        return 2;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
