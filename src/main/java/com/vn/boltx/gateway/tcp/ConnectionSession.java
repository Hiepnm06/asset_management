package com.vn.boltx.gateway.tcp;

import java.net.Socket;
import java.util.UUID;

public class ConnectionSession {

    private final String sessionId;
    private final Socket socket;
    private volatile long lastHeartbeat;

    public ConnectionSession(Socket socket) {
        this.socket = socket;
        this.sessionId = UUID.randomUUID().toString();
        this.lastHeartbeat = System.currentTimeMillis();
    }

    public String getSessionId() {
        return sessionId;
    }

    public Socket getSocket() {
        return socket;
    }

    public long getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void heartbeat() {
        this.lastHeartbeat = System.currentTimeMillis();
    }
}
