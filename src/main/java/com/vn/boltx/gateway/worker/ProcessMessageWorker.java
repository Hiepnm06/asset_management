package com.vn.boltx.gateway.worker;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vn.boltx.gateway.Main;
import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.model.QueuedDbMessage;

public class ProcessMessageWorker implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ProcessMessageWorker.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final PostgreRepository postgreRepository;
    private final ExecutorService executor;
    private final BlockingQueue<QueuedDbMessage> queue;
    private final int workerCount;
    private final int queueCapacity;
    private final Set<String> postgreCommands;
    private volatile boolean running;

    public ProcessMessageWorker(
            PostgreRepository postgreRepository,
            int workerCount,
            int queueCapacity) {
        this.postgreRepository = postgreRepository;
        this.executor = Executors.newFixedThreadPool(workerCount);
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.workerCount = workerCount;
        this.queueCapacity = queueCapacity;
        this.postgreCommands = parsePostgreCommands();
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
                log.info("Processing message sessionId={} bytes={} payload={}", message.sessionId(),
                        message.payload().length, root.toString());
            } catch (Exception e) {
                log.error("Invalid JSON message sessionId={}: {}", message.sessionId(), e.getMessage());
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
            if (cmdNode.asText().equals("hb")) {
                log.debug("Received heartbeat message sessionId={}", message.sessionId());
                return;
            }

            if (postgreCommands.contains(cmdNode.asText())) {
                processPostgre(cmdNode, data, message);
                return;
            }
            processReport(cmdNode, data);
        }
    }

    private static Set<String> parsePostgreCommands() {
        String commands = Main.APP_CONFIG.getProperty("postgre.cmds", "");
        if (commands.isBlank()) {
            return Set.of();
        }

        return Arrays.stream(commands.split(","))
                .map(String::trim)
                .filter(command -> !command.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private void processReport(JsonNode cmdNode, JsonNode data) {
        String cmd = cmdNode.asText();
        String rptDateString = data.get("RPT_DATE").asText();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        LocalDate rptDate = LocalDate.parse(rptDateString, formatter);
        try {
            switch (cmd) {
                case "FINRA.KPI_REPORT":
                    postgreRepository.upsertSummaryReport("summary_report", rptDate, data.toString());
                    break;
                case "FINRA.BRANCH_REPORT":
                    if (!validateKey(data, "C_BRANCH_CODE"))
                        throw new Exception("Missing key C_BRANCH_CODE");
                    String branchCode = data.get("C_BRANCH_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_branch", rptDate, branchCode,
                            data.toString());
                    break;
                case "FINRA.PNL_SUMMARY_REPORT":
                    postgreRepository.upsertSummaryReport("summary_report_pnl", rptDate, data.toString());
                    break;
                case "FINRA.INVEST_REPORT":
                    postgreRepository.upsertSummaryReport("summary_report_invest", rptDate, data.toString());
                    break;
                case "FINRA.INVEST_APARTMENT_REPORT":
                    if (!validateKey(data, "APARTMENT_CODE"))
                        throw new Exception("Missing key APARTMENT_CODE");
                    String apartmentCode = data.get("APARTMENT_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_invest_apartment", rptDate, apartmentCode,
                            data.toString());
                    break;
                case "FINRA.INVEST_PARTNER_REPORT":
                    if (!validateKey(data, "PARTNER_CODE"))
                        throw new Exception("Missing key PARTNER_CODE");
                    String partnerCode = data.get("PARTNER_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_invest_partner", rptDate, partnerCode,
                            data.toString());
                    break;
                case "FINRA.PRODUCT_REPORT":
                    if (!validateKey(data, "C_PRODUCT_CODE"))
                        throw new Exception("Missing key C_PRODUCT_CODE");
                    String cProductCode = data.get("C_PRODUCT_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_product", rptDate, cProductCode,
                            data.toString());
                    break;
                case "FINRA.TERM_REPORT":
                    if (!validateKey(data, "C_TERM"))
                        throw new Exception("Missing key C_TERM");
                    String cTerm = data.get("C_TERM").asText();
                    postgreRepository.upsertSummaryReport("summary_report_term", rptDate, cTerm, data.toString());
                    break;
                case "FINRA.FINRA_SHIELD_APARTMENT":
                    if (!validateKey(data, "APARTMENT_CODE"))
                        throw new Exception("Missing key APARTMENT_CODE");
                    String apartmentCodeKey = data.get("APARTMENT_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_finra_shield", rptDate, apartmentCodeKey, data.toString());
                    break;
                case "FINRA.DEBT_GROUP_REPORT":
                    if (!validateKey(data, "DEBT_GROUP_CODE"))
                        throw new Exception("Missing key DEBT_GROUP_CODE");
                    String debtGroupCode = data.get("DEBT_GROUP_CODE").asText();
                    postgreRepository.upsertSummaryReport("summary_report_debt_group", rptDate, debtGroupCode, data.toString());
                    break;
                case "FINRA.LIQUIDITY_REPORT":
                    postgreRepository.upsertSummaryReport("summary_report_liquidity", rptDate, data.toString());
                    break;
                default:
                    log.error("Not support {}", cmd);
                    break;
            }
        } catch (Exception e) {
            log.error("Postgre update failed cmd={} RPT_DATE={}: {}", cmd, rptDate, e.getMessage());
            return;
        }
    }

    private boolean validateKey(JsonNode data, String keyname) {
        return data.has(keyname);
    }

    private void processPostgre(JsonNode cmdNode, JsonNode data, QueuedDbMessage message) {
        String cmd = cmdNode.asText();

        log.info("Postgre Message sessionId={} bytes={} cmd={} data={}", message.sessionId(),
                message.payload().length, cmd, data.toString());

        JsonNode cardIdNode = data.get("C_CARD_ID");
        if (cardIdNode == null || !cardIdNode.isTextual() || cardIdNode.asText().isBlank()) {
            log.warn("Postgre message missing C_CARD_ID sessionId={} cmd={} data={}", message.sessionId(), cmd,
                    data.toString());
            return;
        }

        String cardId = cardIdNode.asText();
        try {
            switch (cmd) {
                case "FINRA.CUSTOMER_INFO" -> {
                    postgreRepository.insertCustomerInfo(cardId, "FINRA", data.toString());
                }
                case "FINRA.ASSET_INFO" -> {
                    postgreRepository.insertAsset(cardId, "FINRA", data.toString());
                }
                default -> log.warn("Unsupported Postgre cmd sessionId={} cmd={}", message.sessionId(), cmd);
            }
        } catch (Exception e) {
            log.warn("Postgre update failed sessionId={} cmd={} C_CARD_ID={}: {}", message.sessionId(), cmd, cardId,
                    e.getMessage());
            return;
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
