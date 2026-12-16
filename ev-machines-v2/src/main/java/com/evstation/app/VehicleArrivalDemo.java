package com.evstation.app;

import com.evstation.concurrency.VehicleArrivalQueue;
import com.evstation.model.Vehicle;
import com.evstation.repository.VehicleRegistry;
import com.evstation.service.QueueManagerService;

import java.util.ArrayList;
import java.util.List;

public class VehicleArrivalDemo {
    private final VehicleRegistry vehicleRegistry;
    private final QueueManagerService queueService;
    private final VehicleArrivalQueue arrivalQueue;

    public VehicleArrivalDemo(VehicleRegistry vehicleRegistry, QueueManagerService queueService,
                              VehicleArrivalQueue arrivalQueue) {
        this.vehicleRegistry = vehicleRegistry;
        this.queueService = queueService;
        this.arrivalQueue = arrivalQueue;
    }

    public void run() {
        List<Vehicle> arrivals = new ArrayList<>(vehicleRegistry.getAllVehicles());
        if (arrivals.isEmpty()) {
            System.out.println("No vehicles available for the producer-consumer demo.");
            return;
        }

        Thread producer = new Thread(() -> {
            for (Vehicle vehicle : arrivals) {
                try {
                    arrivalQueue.produce(vehicle);
                    System.out.println("[PRODUCER] Added arrival " + vehicle.getLicensePlate());
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "Vehicle-Arrival-Producer");

        Thread consumer = new Thread(() -> {
            for (int i = 0; i < arrivals.size(); i++) {
                try {
                    Vehicle vehicle = arrivalQueue.consume();
                    if (!queueService.enqueue(vehicle))
                        System.err.println("WARNING: Arrival is queued in memory but was not saved to the database.");
                    System.out.println("[CONSUMER] Moved " + vehicle.getLicensePlate()
                            + " to the priority queue");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "Vehicle-Queue-Consumer");

        producer.setPriority(Thread.NORM_PRIORITY);
        consumer.setPriority(Thread.NORM_PRIORITY);
        producer.start();
        consumer.start();

        try {
            producer.join();
            consumer.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            producer.interrupt();
            consumer.interrupt();
        }
    }
}
