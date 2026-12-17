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
            Path missingDirectory = directory.resolve("not-created");
            StationFileWriter missingDirectoryWriter = new StationFileWriter(missingDirectory.toFile());
            check(!Files.exists(missingDirectory),
                    "Writer should not create a missing output directory");

            Vehicle vehicle = new PersonalEV(
                    "1HGCR2F83HA000111", "EV-FILE-01", "File Test",
                    ConnectorType.CCS2, 60.0, 45.0);
            try {
                missingDirectoryWriter.writeVehicleCsv(List.of(vehicle));
                throw new AssertionError("Writing should fail when the output folder is missing");
            } catch (IOException expected) {
            }
            check(!Files.exists(missingDirectory),
                    "Writing should not create a missing output directory");

            StationFileWriter writer = new StationFileWriter(directory.toFile());
            Path csvPath = Path.of(writer.writeVehicleCsv(List.of(vehicle)));
            String csv = Files.readString(csvPath);
            check(csv.contains("VIN,Plate,Model,Soc,Capacity"),
                    "CSV should include its header");
            check(csv.contains("EV-FILE-01"), "CSV should include the vehicle");

            writer.appendActivity("file test event");
            check(writer.readActivity().contains("file test event"),
                    "Activity log should be readable after writing");
            return 6;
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
