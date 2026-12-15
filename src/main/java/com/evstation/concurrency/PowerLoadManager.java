package com.evstation.concurrency;

public class PowerLoadManager {
    private final double maximumKw;
    private double usedKw;

    public PowerLoadManager(double maximumKw) {
        this.maximumKw = maximumKw;
        this.usedKw = 0.0;
    }

    public synchronized boolean allocate(String bayId, double powerKw) {
        while (usedKw + powerKw > maximumKw) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        usedKw += powerKw;
        System.out.println("Power allocated " + powerKw + " kW to " + bayId
                + " | Used: " + usedKw + " kW");
        return true;
    }

    public synchronized void release(String bayId, double powerKw) {
        usedKw = Math.max(0.0, usedKw - powerKw);
        System.out.println("Power released " + powerKw + " kW from " + bayId
                + " | Used: " + usedKw + " kW");
        notifyAll();
    }

    public synchronized double getUsedKw() {
        return usedKw;
    }

    public double getMaximumKw() {
        return maximumKw;
    }
}
