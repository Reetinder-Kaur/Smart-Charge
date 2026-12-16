package com.evstation.app;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class MenuControllerConcurrencyTest {
    public static int run() {
        ExecutorService executor = MenuController.createChargingExecutor();

        try {
            Future<Boolean> virtualThreadCheck = executor.submit(
                    () -> Thread.currentThread().isVirtual());
            try {
                check(virtualThreadCheck.get(2, TimeUnit.SECONDS),
                        "Charging executor should run work on a virtual thread");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Virtual-thread test was interrupted.", e);
            } catch (ExecutionException | TimeoutException e) {
                throw new AssertionError("Virtual-thread task did not complete successfully.", e);
            }
        } finally {
            executor.shutdown();
        }

        Semaphore activeSlots = new Semaphore(1);
        Semaphore queuedSlots = new Semaphore(1);
        check(MenuController.reserveChargingSlot(activeSlots, queuedSlots),
                "First task should reserve an active slot");
        check(!MenuController.reserveChargingSlot(activeSlots, queuedSlots),
                "Next task should reserve a pending slot when active capacity is full");
        boolean rejected = false;
        try {
            MenuController.reserveChargingSlot(activeSlots, queuedSlots);
        } catch (RejectedExecutionException expected) {
            rejected = true;
        }
        check(rejected, "Submissions should be rejected when active and pending slots are full");
        return 4;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
