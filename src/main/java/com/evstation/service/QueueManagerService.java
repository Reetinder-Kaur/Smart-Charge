package com.evstation.service;

import com.evstation.comparator.VehiclePriorityComparator;
import com.evstation.model.Driver;
import com.evstation.model.Vehicle;
import com.evstation.dao.WaitingQueueDAO;
import com.evstation.strategy.priority.IPriorityStrategy;
import java.util.*;

/**
 * Manages the unified charging wait line using a single PriorityQueue.
 * Prioritization and tie-breaking are handled by VehiclePriorityComparator.
 */
public class QueueManagerService {

    private final PriorityQueue<Vehicle> priorityQueue;
    private final WaitingQueueDAO queueDAO;

    public QueueManagerService(IPriorityStrategy strategy, Map<String, Driver> driverMap) {
        this(strategy, driverMap, null);
    }

    public QueueManagerService(IPriorityStrategy strategy, Map<String, Driver> driverMap,
                               WaitingQueueDAO queueDAO) {
        this.priorityQueue = new PriorityQueue<>(new VehiclePriorityComparator(strategy, driverMap));
        this.queueDAO = queueDAO;
    }

    public synchronized boolean enqueue(Vehicle vehicle) {
        if (vehicle == null) return false;
        if (priorityQueue.contains(vehicle)) return true;
        boolean persisted = queueDAO == null || queueDAO.enqueue(vehicle.getVin());
        priorityQueue.offer(vehicle);
        return persisted;
    }

    public synchronized Vehicle dequeue() {
        Vehicle vehicle = priorityQueue.poll();
        if (vehicle != null && queueDAO != null && !queueDAO.remove(vehicle.getVin()))
            System.err.println("WARNING: Queue removal is only reflected in memory.");
        return vehicle;
    }

    public synchronized Vehicle peek() {
        return priorityQueue.peek();
    }

    public synchronized boolean cancelSpot(String licensePlate) {
        if (licensePlate == null) return false;
        Iterator<Vehicle> it = priorityQueue.iterator();
        while (it.hasNext()) {
            Vehicle v = it.next();
            if (v.getLicensePlate().equalsIgnoreCase(licensePlate.trim())) {
                it.remove();
                if (queueDAO != null && !queueDAO.remove(v.getVin()))
                    System.err.println("WARNING: Queue cancellation is only reflected in memory.");
                return true;
            }
        }
        return false;
    }

    public synchronized int size() {
        return priorityQueue.size();
    }

    public synchronized List<Vehicle> getQueueSnapshot() {
        List<Vehicle> copy = new ArrayList<>(priorityQueue);
        // Sort snapshot to reflect true priority order
        copy.sort(priorityQueue.comparator());
        return Collections.unmodifiableList(copy);
    }
}
