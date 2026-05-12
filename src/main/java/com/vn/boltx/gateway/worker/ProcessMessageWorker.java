package com.vn.boltx.gateway.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vn.boltx.gateway.db.OracleRepository;
import com.vn.boltx.gateway.model.ProcedureResult;
import com.vn.boltx.gateway.model.QueuedDbMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class ProcessMessageWorker implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ProcessMessageWorker.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final OracleRepository coreRequestRepository;
    private final ExecutorService executor;
    private final BlockingQueue<QueuedDbMessage> queue;
    private final int workerCount;
    private final int queueCapacity;
    private volatile boolean running;

    public ProcessMessageWorker(OracleRepository coreRequestRepository, int workerCount, int queueCapacity) {
        this.coreRequestRepository = coreRequestRepository;
        this.executor = Executors.newFixedThreadPool(workerCount);
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.workerCount = workerCount;
        this.queueCapacity = queueCapacity;
    }

    public void start() {
        running = true;
        for (int i = 0; i < workerCount; i++) {
            executor.submit(this::processQueue);
        }
        log.info("DB message worker started workers={} queueCapacity={}", workerCount, queueCapacity);
    }

    public boolean enqueue(QueuedDbMessage message) {
        return queue.offer(message);
    }

    public int queueSize() {
        return queue.size();
    }

    public int queueRemainingCapacity() {
        return queue.remainingCapacity();
    }

    public int queueCapacity() {
        return queueCapacity;
    }

    public int workerCount() {
        return workerCount;
    }

    private void processQueue() {
        while (running || !queue.isEmpty()) {
            try {
                QueuedDbMessage message = queue.poll(500, TimeUnit.MILLISECONDS);
                if (message != null) {
                    processMessage(message);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void processMessage(QueuedDbMessage message) {
        try (MDC.MDCCloseable ignored = MDC.putCloseable("traceId", message.traceId())) {
            JsonNode root;
            try {
                root = OBJECT_MAPPER.readTree(message.payload());
            } catch (Exception e) {
                log.warn("Invalid JSON message sessionId={}: {}", message.sessionId(), e.getMessage());
                return;
            }

            JsonNode cmdNode = root.get("cmd");
            JsonNode dataNode = root.get("data");

            if (cmdNode == null || !cmdNode.isTextual() || !(dataNode instanceof ObjectNode data)) {
                log.warn("Invalid message sessionId={} payload={}", message.sessionId(),
                        new String(message.payload(), StandardCharsets.UTF_8));
                return;
            }

            // for handle old stype hearbeat message from client
            if(cmdNode.asText().equals("hb")){
                log.debug("Received heartbeat message sessionId={}", message.sessionId());
                return;
            }

            ProcedureResult result;
            try {
                result = coreRequestRepository.updateRequest(cmdNode.asText(), data.toString());
            } catch (Exception e) {
                log.warn("Update request failed sessionId={} cmd={}: {}", message.sessionId(), cmdNode.asText(),
                        e.getMessage());
                return;
            }

            log.info("Message sessionId={} bytes={} cmd={} data={} rc={} rs={}", message.sessionId(),
                    message.payload().length, cmdNode.asText(), data.toString(), result.iRc(), result.sRs());
        }
    }

    @Override
    public void close() {
        running = false;
        executor.shutdown();

        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
