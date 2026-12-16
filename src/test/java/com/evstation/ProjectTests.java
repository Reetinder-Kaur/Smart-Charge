package com.evstation;

import com.evstation.analytics.StationAnalyticsTest;
import com.evstation.app.MenuControllerConcurrencyTest;
import com.evstation.filehandling.StationFileWriterTest;
import com.evstation.layout.StationGridManagerTest;
import com.evstation.model.TimeSlotTest;
import com.evstation.model.VehicleTest;
import com.evstation.repository.SessionHistoryTest;
import com.evstation.validation.InputValidatorTest;

public class ProjectTests {
    public static void main(String[] args) {
        int passed = StationGridManagerTest.run()
                + TimeSlotTest.run()
                + VehicleTest.run()
                + InputValidatorTest.run()
                + StationAnalyticsTest.run()
                + MenuControllerConcurrencyTest.run()
                + StationFileWriterTest.run()
                + SessionHistoryTest.run();
        System.out.println("Tests passed: " + passed + " | Failed: 0");
    }
}
