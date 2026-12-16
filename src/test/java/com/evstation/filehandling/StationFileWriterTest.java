package com.evstation.filehandling;

import com.evstation.enums.ConnectorType;
import com.evstation.model.PersonalEV;
import com.evstation.model.Vehicle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class StationFileWriterTest {
    public static int run() {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("voltgrid-file-test-");
            StationFileWriter writer = new StationFileWriter(directory.toFile());
            Vehicle vehicle = new PersonalEV(
                    "1HGCR2F83HA000111", "EV-FILE-01", "File Test",
                    ConnectorType.CCS2, 60.0, 45.0);

            Path csvPath = Path.of(writer.writeVehicleCsv(List.of(vehicle)));
            String csv = Files.readString(csvPath);
            check(csv.contains("VIN,Plate,Model,Soc,Capacity"),
                    "CSV should include its header");
            check(csv.contains("EV-FILE-01"), "CSV should include the vehicle");

            writer.appendActivity("file test event");
            check(writer.readActivity().contains("file test event"),
                    "Activity log should be readable after writing");
            check(writer.countTokens("a,b,c") == 3,
                    "Comma-separated token count should match");
            return 4;
        } catch (IOException e) {
            throw new AssertionError("File handling test failed", e);
        } finally {
            if (directory != null) {
                try {
                    Files.deleteIfExists(directory.resolve("vehicles.csv"));
                    Files.deleteIfExists(directory.resolve("activity.log"));
                    Files.deleteIfExists(directory);
                } catch (IOException e) {
                    throw new AssertionError("Could not clean file test data", e);
                }
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
