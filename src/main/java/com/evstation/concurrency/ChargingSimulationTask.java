package com.evstation.concurrency;

import com.evstation.config.StationConfig;
import com.evstation.enums.BayStatus;
import com.evstation.model.ChargingBay;
import com.evstation.model.ChargingSession;
import com.evstation.model.Vehicle;
import com.evstation.dao.ChargingSessionDAO;
import com.evstation.dao.TelemetryDAO;
import com.evstation.dao.ChargingBayDAO;
import com.evstation.filehandling.StationFileWriter;
import java.io.IOException;
import java.time.LocalDateTime;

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
    private final ChargingSessionDAO sessionDAO = new ChargingSessionDAO();
    private final TelemetryDAO telemetryDAO = new TelemetryDAO();
    private final ChargingBayDAO bayDAO = new ChargingBayDAO();
    private final StationFileWriter fileWriter = new StationFileWriter();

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
        boolean interrupted = false;
        try {
            if (powerManager != null) {
                powerAllocated = powerManager.allocate(bay.getBayId(), allocatedPowerKw);
                if (!powerAllocated) {
                    System.out.println("Charging cancelled for " + vehicle.getLicensePlate()
                            + " because power was interrupted.");
                    bay.setStatus(BayStatus.OCCUPIED);
                    if (!sessionDAO.fail(session.getSessionId())) {
                        System.err.println("WARNING: Failed to mark the interrupted session as failed.");
                    }
                    return;
                }
            }

            bay.setStatus(BayStatus.CHARGING);
            if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                    bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin())) {
                bay.setStatus(BayStatus.OCCUPIED);
                System.err.println("Charging stopped: the charging bay could not be saved to the database.");
                if (!sessionDAO.fail(session.getSessionId())) {
                    System.err.println("WARNING: Failed to mark the interrupted session as failed.");
                }
                if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                        bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin())) {
                    System.err.println("WARNING: The charging bay status could not be restored in the database.");
                }
                return;
            }

            double currentSoc = vehicle.getCurrentSocPercent();
            double capacity = vehicle.getBatteryCapacityKwh();
            String sessionLogPath = fileWriter.startSessionLog(session);

            System.out.printf("\n>>> [STARTED IN BACKGROUND] %s is now charging at %s (Target: %.1f%%)\n",
                    vehicle.getLicensePlate(), bay.getBayId(), targetSoc);
            System.out.println("Session log file: " + sessionLogPath);

            while (currentSoc < targetSoc) {
                Thread.sleep(StationConfig.CHARGE_STEP_DELAY_MS);
                currentSoc = Math.min(targetSoc, currentSoc + 5.0);
                vehicle.setCurrentSocPercent(currentSoc);
                fileWriter.appendSessionTelemetry(session, currentSoc, LocalDateTime.now());
            }

            double energyDelivered = ((currentSoc - session.getInitialSoc()) / 100.0) * capacity;
            session.complete(currentSoc, energyDelivered);
            bay.setStatus(BayStatus.OCCUPIED); // Reverts from CHARGING to OCCUPIED when complete
            this.finished = true;
            fileWriter.completeSessionLog(session);
            TelemetryDAO.SessionFileData fileData = fileWriter.readSessionLog(session);
            if (telemetryDAO.saveCompletedSession(session, fileData)) {
                System.out.println("Session log and telemetry batch saved from: " + sessionLogPath);
            } else {
                System.err.println("WARNING: Charging completed, but its file data remains unsaved in: "
                        + sessionLogPath);
                if (!sessionDAO.fail(session.getSessionId())) {
                    System.err.println("WARNING: Failed to mark the unpersisted session as failed.");
                }
            }
            bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                    bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin());

            System.out.printf("\n>>> [CHARGING FINISHED] %s at %s has reached %.1f%%! (Ready for checkout/billing)\n",
                    vehicle.getLicensePlate(), bay.getBayId(), currentSoc);

        } catch (InterruptedException e) {
            System.out.println("Charging interrupted for " + vehicle.getLicensePlate());
            if (!sessionDAO.fail(session.getSessionId())) {
                System.err.println("WARNING: Failed to mark the interrupted session as failed.");
            }
            bay.setStatus(BayStatus.OCCUPIED);
            saveBayStatus(bay, vehicle);
            try {
                fileWriter.appendSessionFailure(session, "Charging interrupted");
            } catch (IOException fileError) {
                System.err.println("WARNING: Could not append the interruption to the session log file: "
                        + fileError.getMessage());
            }
            interrupted = true;
        } catch (IOException e) {
            System.err.println("Charging session log file error: " + e.getMessage());
            bay.setStatus(BayStatus.OCCUPIED);
            if (session.isActive()) {
                if (!sessionDAO.fail(session.getSessionId())) {
                    System.err.println("WARNING: Failed to mark the incomplete session as failed.");
                }
                try {
                    fileWriter.appendSessionFailure(session, "Session log file error: " + e.getMessage());
                } catch (IOException fileError) {
                    System.err.println("WARNING: Could not append the file error to the session log: "
                            + fileError.getMessage());
                }
            } else if (!sessionDAO.fail(session.getSessionId())) {
                System.err.println("WARNING: Failed to mark the session as failed after a log file error.");
            }
            saveBayStatus(bay, vehicle);
        } finally {
            try {
                if (powerAllocated) {
                    powerManager.release(bay.getBayId(), allocatedPowerKw);
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void saveBayStatus(ChargingBay bay, Vehicle vehicle) {
        if (!bayDAO.upsert(bay.getBayId(), bay.getRow(), bay.getCol(), bay.getConnectorType().name(),
                bay.getChargerUnit().getMaxPowerKw(), bay.getStatus().name(), vehicle.getVin())) {
            System.err.println("WARNING: The charging bay status could not be saved in the database.");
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
