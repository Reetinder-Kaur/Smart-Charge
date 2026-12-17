package com.evstation.filehandling;

import com.evstation.model.Bill;
import com.evstation.model.ChargingSession;
import com.evstation.model.Vehicle;
import com.evstation.dao.TelemetryDAO;
import com.evstation.dao.StationActivityDAO;
import com.evstation.database.DatabaseManager;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.FileReader;
import java.io.FileWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

public class StationFileWriter {
    private final File stationDir;

    public StationFileWriter() {
        this(new File("."));
    }

    StationFileWriter(File stationDir) {
        this.stationDir = stationDir;
    }

    public String writeInvoice(Bill bill) throws IOException {
        File invoice = new File(stationDir, bill.getInvoiceNumber() + ".txt");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(invoice))) {
            writer.write("VoltGrid Invoice");
            writer.newLine();
            writer.write("Invoice: " + bill.getInvoiceNumber());
            writer.newLine();
            writer.write("Vehicle: " + bill.getSession().getVehicle().getLicensePlate());
            writer.newLine();
            writer.write("Energy: " + bill.getEnergyKwh() + " kWh");
            writer.newLine();
            writer.write("Total: $" + String.format("%.2f", bill.getTotalPayable()));
            writer.newLine();
        }
        return invoice.getPath();
    }

    public String writeVehicleCsv(List<Vehicle> vehicles) throws IOException {
        File csvFile = new File(stationDir, "vehicles.csv");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(csvFile))) {
            writer.write("VIN,Plate,Model,Soc,Capacity");
            writer.newLine();
            for (Vehicle v : vehicles) {
                writer.write(v.getVin() + "," + v.getLicensePlate() + "," + v.getModel() + ","
                        + v.getCurrentSocPercent() + "," + v.getBatteryCapacityKwh());
                writer.newLine();
            }
        }
        return csvFile.getPath();
    }

    public void appendActivity(String text) {
        java.time.LocalDateTime loggedAt = java.time.LocalDateTime.now();
        File activityFile = new File(stationDir, "activity.log");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(activityFile, true))) {
            writer.write(loggedAt + " " + text);
            writer.newLine();
        } catch (IOException e) {
            System.err.println("Activity log error: " + e.getMessage());
        }
        if (DatabaseManager.hasSuccessfulConnection()) new StationActivityDAO().insert(text, loggedAt);
    }

    public String startSessionLog(ChargingSession session) throws IOException {
        File logFile = sessionLogFile(session);
        LocalDateTime loggedAt = LocalDateTime.now();
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(logFile))) {
            writer.write("SESSION|" + session.getSessionId() + "|"
                    + session.getVehicle().getVin() + "|" + session.getBay().getBayId() + "|"
                    + session.getStartTime() + "|" + session.getInitialSoc());
            writer.newLine();
            writer.write("LOG|" + loggedAt + "|Charging started at " + session.getBay().getBayId());
            writer.newLine();
        }
        return logFile.getPath();
    }

    public void appendSessionTelemetry(ChargingSession session, double soc, LocalDateTime recordedAt)
            throws IOException {
        appendSessionLine(session, "SAMPLE|" + recordedAt + "|" + soc);
    }

    public void completeSessionLog(ChargingSession session) throws IOException {
        LocalDateTime loggedAt = LocalDateTime.now();
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(sessionLogFile(session), true))) {
            writer.write("LOG|" + loggedAt + "|Charging completed at " + session.getBay().getBayId());
            writer.newLine();
            writer.write("COMPLETE|" + loggedAt + "|" + session.getFinalSoc()
                    + "|" + session.getEnergyDeliveredKwh());
            writer.newLine();
        }
    }

    public void appendSessionFailure(ChargingSession session, String reason) throws IOException {
        String safeReason = singleLine(reason);
        appendSessionLine(session, "FAILED|" + LocalDateTime.now() + "|" + safeReason);
    }

    public TelemetryDAO.SessionFileData readSessionLog(ChargingSession session) throws IOException {
        File logFile = sessionLogFile(session);
        List<TelemetryDAO.ProgressSample> progressSamples = new ArrayList<>();
        List<TelemetryDAO.SessionLog> sessionLogs = new ArrayList<>();
        boolean completed = false;
        boolean failed = false;

        try (BufferedReader reader = new BufferedReader(new FileReader(logFile))) {
            String header = reader.readLine();
            String[] headerFields = header == null ? new String[0] : header.split("\\|", -1);
            if (headerFields.length != 6
                    || !"SESSION".equals(headerFields[0])
                    || !session.getSessionId().equals(headerFields[1])
                    || !session.getVehicle().getVin().equals(headerFields[2])
                    || !session.getBay().getBayId().equals(headerFields[3])) {
                throw new IOException("Session log header is missing or does not match the charging session.");
            }
            parseDateTime(headerFields[4]);
            parseDouble(headerFields[5], "initial state of charge");

            String line;
            while ((line = reader.readLine()) != null) {
                if (completed) {
                    throw new IOException("Session log contains entries after its completion marker.");
                }
                String[] fields = line.split("\\|", -1);
                if (fields.length == 3 && "SAMPLE".equals(fields[0])) {
                    progressSamples.add(new TelemetryDAO.ProgressSample(
                            parseDouble(fields[2], "state of charge"),
                            parseDateTime(fields[1])));
                } else if (fields.length == 3 && "LOG".equals(fields[0])) {
                    sessionLogs.add(new TelemetryDAO.SessionLog(fields[2], parseDateTime(fields[1])));
                } else if (fields.length == 4 && "COMPLETE".equals(fields[0])) {
                    if (failed) {
                        throw new IOException("Failed session log cannot be marked complete.");
                    }
                    parseDateTime(fields[1]);
                    parseDouble(fields[2], "final state of charge");
                    parseDouble(fields[3], "energy delivered");
                    completed = true;
                } else if (fields.length == 3 && "FAILED".equals(fields[0])) {
                    parseDateTime(fields[1]);
                    failed = true;
                } else {
                    throw new IOException("Invalid entry in session log: " + line);
                }
            }
        }

        return new TelemetryDAO.SessionFileData(progressSamples, sessionLogs, completed);
    }

    private File sessionLogFile(ChargingSession session) {
        return new File(stationDir, session.getSessionId() + ".log");
    }

    private void appendSessionLine(ChargingSession session, String line) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(sessionLogFile(session), true))) {
            writer.write(line.replace('\r', ' ').replace('\n', ' '));
            writer.newLine();
        }
    }

    private static String singleLine(String value) {
        return value.replace('|', '/').replace('\r', ' ').replace('\n', ' ');
    }

    private static LocalDateTime parseDateTime(String value) throws IOException {
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new IOException("Invalid timestamp in session log: " + value, e);
        }
    }

    private static double parseDouble(String value, String fieldName) throws IOException {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + fieldName + " in session log: " + value, e);
        }
    }

    public String readActivity() {
        if (DatabaseManager.hasSuccessfulConnection()) {
            List<String> entries = new StationActivityDAO().findAll();
            if (!entries.isEmpty()) return String.join(System.lineSeparator(), entries);
        }
        File activityFile = new File(stationDir, "activity.log");
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(activityFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
        } catch (IOException e) {
            return "No activity log yet.";
        }
        return output.toString();
    }
}
