package com.evstation.repository;

import com.evstation.enums.ConnectorType;
import com.evstation.hardware.ChargerUnit;
import com.evstation.model.ChargingBay;
import com.evstation.model.ChargingSession;
import com.evstation.model.PersonalEV;
import java.util.List;
import java.util.Map;

public class SessionHistoryTest {
    public static int run() {
        SessionHistory history = new SessionHistory();
        ChargingSession session = newSession("BAY-01");

        history.recordNewSession(session);
        check(history.findActiveSessionByBayId(" bay-01 ") == session,
                "Active session lookup should match bay ID regardless of case and surrounding spaces");

        Map<String, ChargingSession> activeSnapshot = history.getActiveSessions();
        history.completeSession(session);
        check(activeSnapshot.size() == 1,
                "Previously returned active-session map should remain an unchanged snapshot");
        check(history.getActiveSessions().isEmpty(),
                "Completed session should no longer be active");
        check(isUnmodifiable(activeSnapshot),
                "Active-session snapshot should not allow caller modifications");

        List<ChargingSession> completedSnapshot = history.getCompletedSessions();
        history.recordNewSession(newSession("BAY-02"));
        check(completedSnapshot.size() == 1,
                "Previously returned completed-session list should remain an unchanged snapshot");
        check(isUnmodifiable(completedSnapshot),
                "Completed-session snapshot should not allow caller modifications");
        return 6;
    }

    private static boolean isUnmodifiable(Map<String, ChargingSession> snapshot) {
        try {
            snapshot.clear();
            return false;
        } catch (UnsupportedOperationException expected) {
            return true;
        }
    }

    private static boolean isUnmodifiable(List<ChargingSession> snapshot) {
        try {
            snapshot.clear();
            return false;
        } catch (UnsupportedOperationException expected) {
            return true;
        }
    }

    private static ChargingSession newSession(String bayId) {
        PersonalEV vehicle = new PersonalEV(
                "1HGCR2F83HA000101", "EV-TEST", "Test EV",
                ConnectorType.CCS2, 60.0, 50.0);
        ChargingBay bay = new ChargingBay(bayId, 0, 0, ConnectorType.CCS2,
                new ChargerUnit("TEST-CHARGER", 22.0, ConnectorType.CCS2));
        return new ChargingSession(vehicle, null, bay);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
