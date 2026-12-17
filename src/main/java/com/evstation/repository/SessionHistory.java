package com.evstation.repository;

import com.evstation.generics.RecordManager;
import com.evstation.model.ChargingSession;
import java.util.*;

/**
 * Manages active and completed charging sessions.
 * Uses ArrayList for indexed history and LinkedHashMap for active sessions.
 */

public class SessionHistory {

    private final RecordManager<ChargingSession> completedSessions;
    private final Map<String, ChargingSession> activeSessions;

    public SessionHistory() {
        this.completedSessions = new RecordManager<>();
        this.activeSessions = new LinkedHashMap<>();
    }

    public synchronized void recordNewSession(ChargingSession session) {
        if (session != null) {
            activeSessions.put(session.getSessionId(), session);
        }
    }

    public synchronized void completeSession(ChargingSession session) {
        if (session != null) {
            activeSessions.remove(session.getSessionId());
            completedSessions.add(session);
        }
    }

    public synchronized ChargingSession findActiveSessionByBayId(String bayId) {
        if (bayId == null) return null;
        for (ChargingSession s : activeSessions.values()) {
            if (s.getBay().getBayId().equalsIgnoreCase(bayId.trim())) {
                return s;
            }
        }
        return null;
    }

    public synchronized List<ChargingSession> getCompletedSessions() {
        return Collections.unmodifiableList(new ArrayList<>(completedSessions.getRecords()));
    }

    public synchronized Map<String, ChargingSession> getActiveSessions() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(activeSessions));
    }
}
