package com.vn.boltx.gateway.notification;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.node.ObjectNode;

public interface NotificationDispatcher extends AutoCloseable {

    void dispatchAsync(
            String cmd,
            String requestEmail,
            ObjectNode requestData,
            List<Map<String, Object>> spResult,
            String traceId);

    @Override
    void close();
}
