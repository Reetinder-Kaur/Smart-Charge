package com.evstation.app;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class MenuControllerConcurrencyTest {
    public static int run() {
        ThreadPoolExecutor executor = MenuController.createChargingExecutor(1, 1);
        CountDownLatch firstTaskStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstTask = new CountDownLatch(1);
        Future<?> firstTask = null;
        Future<?> queuedTask = null;

        try {
            firstTask = executor.submit(() -> {
                firstTaskStarted.countDown();
                try {
                    releaseFirstTask.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Test task was interrupted.", e);
                }
            });
            check(firstTaskStarted.await(2, TimeUnit.SECONDS),
                    "The first task should start on the worker");

            queuedTask = executor.submit(() -> { });
            boolean rejected = false;
            try {
                executor.submit(() -> { });
            } catch (RejectedExecutionException expected) {
                rejected = true;
            }
            check(rejected, "The executor should reject work when workers and queue are full");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Executor test was interrupted.", e);
        } finally {
            releaseFirstTask.countDown();
            executor.shutdown();
        }

        await(firstTask);
        await(queuedTask);
        return 2;
    }

    private static void await(Future<?> task) {
        if (task == null) return;
        try {
            task.get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("Accepted executor task should complete.", e);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
