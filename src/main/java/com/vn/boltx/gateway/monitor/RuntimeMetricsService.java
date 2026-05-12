package com.vn.boltx.gateway.monitor;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.management.OperatingSystemMXBean;
import com.vn.boltx.gateway.tcp.ConnectionRegistry;
import com.vn.boltx.gateway.worker.ProcessMessageWorker;

import java.lang.management.ManagementFactory;

public class RuntimeMetricsService {

    private final OperatingSystemMXBean osBean =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    public ObjectNode snapshot(ConnectionRegistry registry, ProcessMessageWorker dbMessageWorker) {

        Runtime runtime = Runtime.getRuntime();

        long usedHeap = runtime.totalMemory() - runtime.freeMemory();

        ObjectNode root = JsonNodeFactory.instance.objectNode();

        root.put("cpuLoad", osBean.getCpuLoad());
        root.put("heapUsedMB", usedHeap / 1024 / 1024);
        root.put("heapMaxMB", runtime.maxMemory() / 1024 / 1024);
        root.put("activeConnections", registry.activeConnections());
        root.put("totalConnectionsToday", registry.totalConnectionsToday());
        root.put("dbQueueSize", dbMessageWorker.queueSize());
        root.put("dbQueueRemainingCapacity", dbMessageWorker.queueRemainingCapacity());
        root.put("dbQueueCapacity", dbMessageWorker.queueCapacity());
        root.put("dbWorkerCount", dbMessageWorker.workerCount());

        return root;
    }
}
