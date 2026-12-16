package com.evstation.concurrency;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class ChargingTaskExecutor {
    private final ThreadPoolExecutor executor;

    public ChargingTaskExecutor(int workerCount, int queueCapacity) {
        if (workerCount <= 0) {
            throw new IllegalArgumentException("Charging worker count must be greater than zero.");
        }
        if (queueCapacity <= 0) {
            throw new IllegalArgumentException("Charging queue capacity must be greater than zero.");
        }

        AtomicInteger workerNumber = new AtomicInteger();
        ThreadFactory threadFactory = task ->
                new Thread(task, "ChargeWorker-" + workerNumber.incrementAndGet());
        executor = new ThreadPoolExecutor(workerCount, workerCount, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), threadFactory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    public static ChargingTaskExecutor fromEnvironment() {
        int availableProcessors = Runtime.getRuntime().availableProcessors();
        int defaultWorkers = Math.min(8, Math.max(2, availableProcessors));
        int workerCount = readPositiveInteger("VOLTGRID_CHARGING_THREADS", defaultWorkers);
        int queueCapacity = readPositiveInteger("VOLTGRID_CHARGING_QUEUE_CAPACITY", 32);
        return new ChargingTaskExecutor(workerCount, queueCapacity);
    }

    public Future<?> submit(Runnable task) {
        return executor.submit(task);
    }

    public void shutdown() {
        executor.shutdown();
    }

    private static int readPositiveInteger(String name, int defaultValue) {
        String configuredValue = System.getenv(name);
        if (configuredValue == null || configuredValue.isBlank()) return defaultValue;

        try {
            int value = Integer.parseInt(configuredValue.trim());
            if (value > 0) return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be a positive integer.", e);
        }
        throw new IllegalArgumentException(name + " must be a positive integer.");
    }
}
