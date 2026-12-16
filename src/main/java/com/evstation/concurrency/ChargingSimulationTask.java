package com.evstation.concurrency;

import com.evstation.config.StationConfig;
import com.evstation.enums.BayStatus;
import com.evstation.model.ChargingBay;
import com.evstation.model.ChargingSession;
import com.evstation.model.Vehicle;
import com.evstation.dao.VehicleDAO;
import com.evstation.dao.ChargingSessionDAO;
import com.evstation.dao.TelemetryDAO;
import com.evstation.dao.ChargingBayDAO;

/**
 * Concurrent task simulating real-time EV charging on an independent background thread.
 * Enables multiple bays to charge simultaneously in parallel without blocking the main application.
 */

public class ChargingSimulationTask implements Runnable {

    private final ChargingSession session;
    private final double targetSoc;
    private volatile boolean started;
    private volatile boolean finished;
    private final PowerLoadManager powerManager;
    private final double allocatedPowerKw;
    private final VehicleDAO vehicleDAO = new VehicleDAO();
    private final ChargingSessionDAO sessionDAO = new ChargingSessionDAO();
    private final TelemetryDAO telemetryDAO = new TelemetryDAO();
    private final ChargingBayDAO bayDAO = new ChargingBayDAO();

    public ChargingSimulationTask(ChargingSession session, double targetSoc) {
        this(session, targetSoc, null);
    }

    public ChargingSimulationTask(ChargingSession session, double targetSoc,
                                  PowerLoadManager powerManager) {
        this.session = session;
        this.targetSoc = Math.min(100.0, Math.max(session.getInitialSoc(), targetSoc));
        this.started = false;
        this.finished = false;
        this.powerManager = powerManager;
        this.allocatedPowerKw = Math.min(session.getBay().getChargerUnit().getMaxPowerKw(), 60.0);
    }

    @Override
    public void run() {
        started = true;
        Vehicle vehicle = session.getVehicle();
        ChargingBay bay = session.getBay();
        boolean powerAllocated = false;
        try {
            if (powerManager != null) {
                powerAllocated = powerManager.allocate(bay.getBayId(), allocatedPowerKw);
                if (!powerAllocated) {
                    System.out.println("Charging cancelled for " + vehicle.getLicensePlate()
                            + " because power was interrupted.");
                    bay.setStatus(BayStatus.OCCUPIED);
                    return;
                }
            }

            bay.setStatus(BayStatus.CHARGING);
            if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                    bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin())) {
                bay.setStatus(BayStatus.OCCUPIED);
                System.err.println("Charging stopped: the charging bay could not be saved to the database.");
                sessionDAO.fail(session.getSessionId());
                bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                        bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin());
                return;
            }

            double currentSoc = vehicle.getCurrentSocPercent();
            double capacity = vehicle.getBatteryCapacityKwh();

            System.out.printf("\n>>> [STARTED IN BACKGROUND] %s is now charging at %s (Target: %.1f%%)\n",
                    vehicle.getLicensePlate(), bay.getBayId(), targetSoc);
            telemetryDAO.log(session.getSessionId(), "Charging started at " + bay.getBayId());

            while (currentSoc < targetSoc) {
                Thread.sleep(StationConfig.CHARGE_STEP_DELAY_MS);
                currentSoc = Math.min(targetSoc, currentSoc + 5.0);
                vehicle.setCurrentSocPercent(currentSoc);
                if (!vehicleDAO.updateSoc(vehicle.getVin(), currentSoc))
                    System.err.println("WARNING: Vehicle SoC update was not saved to the database.");
                if (!telemetryDAO.insert(vehicle.getVin(), bay.getBayId(), currentSoc))
                    System.err.println("WARNING: Battery telemetry was not saved to the database.");
            }

            double energyDelivered = ((currentSoc - session.getInitialSoc()) / 100.0) * capacity;
            session.complete(currentSoc, energyDelivered);
            bay.setStatus(BayStatus.OCCUPIED); // Reverts from CHARGING to OCCUPIED when complete
            this.finished = true;
            if (!sessionDAO.complete(session))
                System.err.println("WARNING: Completed charging session was not updated in the database.");
            telemetryDAO.log(session.getSessionId(), "Charging completed at " + bay.getBayId());
            bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                    bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin());

            System.out.printf("\n>>> [CHARGING FINISHED] %s at %s has reached %.1f%%! (Ready for checkout/billing)\n",
                    vehicle.getLicensePlate(), bay.getBayId(), currentSoc);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            bay.setStatus(BayStatus.OCCUPIED);
            System.out.println("Charging interrupted for " + vehicle.getLicensePlate());
            telemetryDAO.log(session.getSessionId(), "Charging interrupted at " + bay.getBayId());
        } finally {
            if (powerAllocated) {
                powerManager.release(bay.getBayId(), allocatedPowerKw);
            }
        }
    }

    public boolean isFinished() {
        return finished;
    }

    public boolean isStarted() {
        return started;
    }

    public ChargingSession getSession() {
        return session;
    }

    public double getTargetSoc() {
        return targetSoc;
    }
}
