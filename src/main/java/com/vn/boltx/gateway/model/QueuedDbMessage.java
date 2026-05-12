package com.vn.boltx.gateway.model;

public record QueuedDbMessage(String traceId, String sessionId, byte[] payload) {
}
