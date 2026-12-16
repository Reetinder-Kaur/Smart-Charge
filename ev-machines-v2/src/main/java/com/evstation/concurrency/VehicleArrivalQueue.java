package com.evstation.concurrency;

import com.evstation.model.Vehicle;
import java.util.LinkedList;
import java.util.Queue;

public class VehicleArrivalQueue {
    private final Queue<Vehicle> queue = new LinkedList<>();
    private final int limit;

    public VehicleArrivalQueue(int limit) {
        this.limit = limit;
    }

    public synchronized void produce(Vehicle vehicle) throws InterruptedException {
        while (queue.size() >= limit) {
            wait();
        }
        queue.offer(vehicle);
        notifyAll();
    }

    public synchronized Vehicle consume() throws InterruptedException {
        while (queue.isEmpty()) {
            wait();
        }
        Vehicle vehicle = queue.poll();
        notifyAll();
        return vehicle;
    }
}
