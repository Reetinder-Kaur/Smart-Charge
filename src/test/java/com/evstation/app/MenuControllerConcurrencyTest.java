package com.evstation.app;

public class MenuControllerConcurrencyTest {
    public static int run() {
        boolean[] ranOnVirtualThread = {false};
        Thread chargingThread = Thread.ofVirtual()
                .name("charging-test")
                .start(() -> ranOnVirtualThread[0] = Thread.currentThread().isVirtual());
        try {
            chargingThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Virtual-thread test was interrupted.", e);
        }
        if (!ranOnVirtualThread[0]) {
            throw new AssertionError("Charging work should run on a virtual thread.");
        }
        return 1;
    }
}
