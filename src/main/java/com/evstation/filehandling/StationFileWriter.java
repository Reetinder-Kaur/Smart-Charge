package com.evstation.filehandling;

import com.evstation.model.Bill;
import com.evstation.model.ChargingSession;
import com.evstation.model.Vehicle;
import com.evstation.dao.StationActivityDAO;
import com.evstation.database.DatabaseManager;
import java.nio.file.Path;
import java.io.*;
import java.util.List;
import java.util.StringTokenizer;

public class StationFileWriter {
    private final File stationDir;

    public StationFileWriter() {
        this(defaultDataDirectory());
    }

    private static File defaultDataDirectory() {
        String configuredPath = System.getenv("VOLTGRID_DATA_DIR");
        if (configuredPath != null && !configuredPath.isBlank()) {
            return Path.of(configuredPath).toFile();
        }
        String homeDirectory = System.getenv("USERPROFILE");
        if (homeDirectory == null || homeDirectory.isBlank()) {
            homeDirectory = System.getenv("HOME");
        }
        if (homeDirectory == null || homeDirectory.isBlank()) {
            homeDirectory = System.getProperty("user.home");
        }
        return Path.of(homeDirectory, ".voltgrid-v2", "data").toFile();
    }

    StationFileWriter(File stationDir) {
        this.stationDir = stationDir;
        if (!stationDir.exists() && !stationDir.mkdirs() && !stationDir.isDirectory()) {
            throw new IllegalStateException("Could not create station data directory: " + stationDir);
        }
    }

    public String writeInvoice(Bill bill) {
        String path = stationDir.getPath() + File.separator
                + bill.getInvoiceNumber() + ".txt";
        try (BufferedWriter w = new BufferedWriter(new FileWriter(path))) {
            w.write("VoltGrid Invoice\n");
            w.write("Invoice: " + bill.getInvoiceNumber() + "\n");
            w.write("Vehicle: " + bill.getSession().getVehicle().getLicensePlate() + "\n");
            w.write("Energy: " + bill.getEnergyKwh() + " kWh\n");
            w.write("Total: $" + String.format("%.2f", bill.getTotalPayable()) + "\n");
        } catch (IOException e) {
            System.err.println("Invoice file error: " + e.getMessage());
        }
        return path;
    }

    public String writeVehicleCsv(List<Vehicle> vehicles) {
        String path = stationDir.getPath() + File.separator + "vehicles.csv";
        try (BufferedWriter w = new BufferedWriter(new FileWriter(path))) {
            w.write("VIN,Plate,Model,Soc,Capacity\n");
            for (Vehicle v : vehicles) {
                w.write(String.join(",", v.getVin(), v.getLicensePlate(), v.getModel(),
                        String.valueOf(v.getCurrentSocPercent()),
                        String.valueOf(v.getBatteryCapacityKwh())) + "\n");
            }
        } catch (IOException e) {
            System.err.println("CSV file error: " + e.getMessage());
        }
        return path;
    }

    public void appendActivity(String text) {
        java.time.LocalDateTime loggedAt = java.time.LocalDateTime.now();
        String path = stationDir.getPath() + File.separator + "activity.log";
        try (BufferedWriter w = new BufferedWriter(new FileWriter(path, true))) {
            w.write(loggedAt + " " + text + "\n");
        } catch (IOException e) {
            System.err.println("Activity log error: " + e.getMessage());
        }
        if (DatabaseManager.hasSuccessfulConnection()) new StationActivityDAO().insert(text, loggedAt);
    }

    public void copyTextFile(File source, File target) {
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[1024];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
        } catch (IOException e) {
            System.err.println("File copy error: " + e.getMessage());
        }
    }

    public int countTokens(String line) {
        StringTokenizer tokenizer = new StringTokenizer(line, ",");
        return tokenizer.countTokens();
    }

    public void appendTelemetry(ChargingSession session) {
        String path = stationDir.getPath() + File.separator + "telemetry.csv";
        try (BufferedWriter w = new BufferedWriter(new FileWriter(path, true))) {
            w.write(session.getVehicle().getVin() + ","
                    + session.getVehicle().getCurrentSocPercent() + ","
                    + session.getBay().getBayId() + "\n");
        } catch (IOException e) {
            System.err.println("Telemetry error: " + e.getMessage());
        }
    }

    public String readActivity() {
        if (DatabaseManager.hasSuccessfulConnection()) {
            List<String> entries = new StationActivityDAO().findAll();
            if (!entries.isEmpty()) return String.join(System.lineSeparator(), entries);
        }
        String path = stationDir.getPath() + File.separator + "activity.log";
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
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
