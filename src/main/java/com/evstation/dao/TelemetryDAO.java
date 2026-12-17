package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import com.evstation.model.ChargingSession;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

public class TelemetryDAO {
    public record ProgressSample(double soc, LocalDateTime recordedAt) {
        public ProgressSample {
            Objects.requireNonNull(recordedAt, "recordedAt");
        }
    }

    public record SessionLog(String message, LocalDateTime loggedAt) {
        public SessionLog {
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(loggedAt, "loggedAt");
        }
    }

    public record SessionFileData(List<ProgressSample> progressSamples, List<SessionLog> sessionLogs,
                                  boolean completed) {
        public SessionFileData {
            progressSamples = List.copyOf(progressSamples);
            sessionLogs = List.copyOf(sessionLogs);
        }
    }

    public boolean saveCompletedSession(ChargingSession session, SessionFileData fileData) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(fileData, "fileData");
        if (session.isActive() || session.getEndTime() == null || !fileData.completed()) {
            throw new IllegalArgumentException("Only completed charging sessions can be saved.");
        }
        List<ProgressSample> progressBatch = fileData.progressSamples();
        List<SessionLog> logBatch = fileData.sessionLogs();
        String completeSessionSql = "UPDATE charging_sessions SET end_time=?, final_soc=?, "
                + "energy_kwh=?, status='COMPLETED' WHERE session_id=?";
        String updateSql = "UPDATE vehicles SET soc=? WHERE vin=?";
        String telemetrySql = "INSERT INTO battery_telemetry(vin,bay_id,soc,recorded_at) "
                + "VALUES (?, ?, ?, ?)";
        String logSql = "INSERT INTO charging_logs(session_id,message,logged_at) VALUES (?, ?, ?)";
        String vin = session.getVehicle().getVin();
        String bayId = session.getBay().getBayId();

        try (Connection c = DatabaseManager.getConnection()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement complete = c.prepareStatement(completeSessionSql)) {
                    complete.setTimestamp(1, Timestamp.valueOf(session.getEndTime()));
                    complete.setDouble(2, session.getFinalSoc());
                    complete.setDouble(3, session.getEnergyDeliveredKwh());
                    complete.setString(4, session.getSessionId());
                    if (complete.executeUpdate() == 0) {
                        throw new SQLException("Charging session was not found: " + session.getSessionId());
                    }
                }

                if (!progressBatch.isEmpty()) {
                    try (PreparedStatement update = c.prepareStatement(updateSql)) {
                        update.setDouble(1, session.getFinalSoc());
                        update.setString(2, vin);
                        if (update.executeUpdate() == 0) {
                            throw new SQLException("Vehicle not found while recording charging progress: " + vin);
                        }
                    }

                    try (PreparedStatement insert = c.prepareStatement(telemetrySql)) {
                        for (ProgressSample sample : progressBatch) {
                            insert.setString(1, vin);
                            insert.setString(2, bayId);
                            insert.setDouble(3, sample.soc());
                            insert.setTimestamp(4, Timestamp.valueOf(sample.recordedAt()));
                            insert.addBatch();
                        }
                        executeBatch(insert, progressBatch.size(), "telemetry");
                    }
                }

                if (!logBatch.isEmpty()) {
                    try (PreparedStatement insert = c.prepareStatement(logSql)) {
                        for (SessionLog log : logBatch) {
                            insert.setString(1, session.getSessionId());
                            insert.setString(2, log.message());
                            insert.setTimestamp(3, Timestamp.valueOf(log.loggedAt()));
                            insert.addBatch();
                        }
                        executeBatch(insert, logBatch.size(), "charging log");
                    }
                }
                c.commit();
                return true;
            } catch (SQLException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Completed charging session logs could not be saved: " + e.getMessage());
            return false;
        }
    }

    private static void executeBatch(PreparedStatement statement, int expectedSize, String description)
            throws SQLException {
        int[] results = statement.executeBatch();
        if (results.length != expectedSize) {
            throw new SQLException("Batch did not process every " + description + ".");
        }
        for (int result : results) {
            if (result == Statement.EXECUTE_FAILED) {
                throw new SQLException("Batch failed to insert a " + description + " entry.");
            }
        }
    }
}
