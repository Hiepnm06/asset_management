package com.vn.boltx.gateway.tcp;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class ConnectionRegistry {

    private final ConcurrentHashMap<String, ConnectionSession> sessions = new ConcurrentHashMap<>();
    private final AtomicLong totalConnectionsToday = new AtomicLong();

    public void add(ConnectionSession session) {
        sessions.put(session.getSessionId(), session);
        totalConnectionsToday.incrementAndGet();
    }

    public void remove(ConnectionSession session) {
        sessions.remove(session.getSessionId());
    }

    public int activeConnections() {
        return sessions.size();
    }

    public long totalConnectionsToday() {
        return totalConnectionsToday.get();
    }

    public Collection<ConnectionSession> all() {
        return sessions.values();
    }
}
