package com.vn.boltx.gateway.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.monitor.filters.TracingFilter;

/**
 * Điều phối gửi email thông báo bất đồng bộ sau khi các lệnh nghiệp vụ trong /backProcess thành công.
 */
public class CommandNotificationDispatcher implements NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(CommandNotificationDispatcher.class);

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final String SIGNATURE = "Hệ thống Quản lý Tài sản One Bolt";

    private static final Set<String> SUPPORTED_COMMANDS = Set.of(
            "count_session__finalize",
            "count_session__reopen",
            "asset_request__create",
            "asset_request__approve"
    );

    private final NotificationMailClient mailClient;
    private final PostgreRepository postgreRepository;
    private final ExecutorService executor;
    private final String templateChotPhien;
    private final String templateMoPhien;

    public CommandNotificationDispatcher(
            NotificationMailClient mailClient,
            PostgreRepository postgreRepository,
            int workerCount,
            String templateChotPhien,
            String templateMoPhien) {
        this.mailClient = mailClient;
        this.postgreRepository = postgreRepository;
        int threads = Math.max(1, workerCount);
        AtomicInteger threadIdx = new AtomicInteger(1);
        this.executor = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "notification-worker-" + threadIdx.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
        this.templateChotPhien = nonBlankOrDefault(templateChotPhien, "chot_phien");
        this.templateMoPhien = nonBlankOrDefault(templateMoPhien, "mo_phien");
    }

    public static CommandNotificationDispatcher fromProperties(
            NotificationMailClient mailClient, Properties props, PostgreRepository postgreRepository) {
        int workerCount = Integer.parseInt(props.getProperty("notification.worker-count", "2"));
        return new CommandNotificationDispatcher(
                mailClient,
                postgreRepository,
                workerCount,
                props.getProperty("notification.template.chot-phien", "chot_phien"),
                props.getProperty("notification.template.mo-phien", "mo_phien"));
    }

    public void dispatchAsync(
            String cmd,
            String requestEmail,
            ObjectNode requestData,
            List<Map<String, Object>> spResult,
            String traceId) {
        if (cmd == null || !SUPPORTED_COMMANDS.contains(cmd)) {
            return;
        }
        if (spResult == null || spResult.isEmpty()) {
            log.warn("Command {} returned empty result, skipping notification", cmd);
            return;
        }

        // Copy dòng đầu tiên để tránh mutation ngoài thread
        Map<String, Object> row = new LinkedHashMap<>(spResult.get(0));
        executor.submit(() -> {
            try (MDC.MDCCloseable ignored = MDC.putCloseable(TracingFilter.TRACE_ID, traceId)) {
                handleCommand(cmd, row, traceId);
            } catch (Exception e) {
                log.error("Failed to dispatch notification for cmd={}: {}", cmd, e.getMessage(), e);
            }
        });
    }

    private void handleCommand(String cmd, Map<String, Object> row, String traceId) {
        switch (cmd) {
            case "count_session__finalize" -> sendForRecipients(
                    templateChotPhien,
                    "chot-phien",
                    stringVal(row.get("id"), traceId),
                    buildChotPhienFill(row),
                    resolveCountSessionFinalizeRecipients(row));
            case "count_session__reopen" -> sendForRecipients(
                    templateMoPhien,
                    "mo-phien",
                    stringVal(row.get("id"), traceId),
                    buildMoPhienFill(row),
                    resolveCountSessionReopenRecipients(row));
            case "asset_request__create", "asset_request__approve" ->
                    log.warn("Skipping notification for cmd={} because no data-driven recipient rule is configured", cmd);
            default -> log.debug("No notification mapping for cmd={}", cmd);
        }
    }

    private void sendForRecipients(
            String templateKey,
            String eventPrefix,
            String entityId,
            Map<String, Object> baseFill,
            List<NotificationRecipient> recipients) {
        if (recipients.isEmpty()) {
            log.warn("No data-driven recipient rule configured for notification template={}", templateKey);
            return;
        }
        List<String> emails = recipients.stream()
                .map(NotificationRecipient::email)
                .toList();
        log.info("Dispatching notification template={} entityId={} recipientCount={}",
                templateKey, entityId, recipients.size());

        String messageId = eventPrefix + "-" + entityId;
        mailClient.sendTemplateEmail(emails, templateKey, baseFill, messageId);
    }

    private List<NotificationRecipient> resolveCountSessionFinalizeRecipients(Map<String, Object> row) {
        return resolveEmployeeRecipients("count session finalize", row,
                row.get("conducted_by"), row.get("finalized_by"));
    }

    private List<NotificationRecipient> resolveCountSessionReopenRecipients(Map<String, Object> row) {
        return resolveEmployeeRecipients("count session reopen", row,
                row.get("conducted_by"), row.get("updated_by"));
    }

    private List<NotificationRecipient> resolveEmployeeRecipients(
            String eventName, Map<String, Object> row, Object... employeeIds) {
        try {
            List<String> emails = postgreRepository.findEmployeeEmails(employeeIds);
            if (emails.isEmpty()) {
                log.warn("No employee email found for {} id={}", eventName, row.get("id"));
            }
            return emails.stream().map(email -> new NotificationRecipient(email, "")).toList();
        } catch (Exception e) {
            log.error("Failed to resolve {} recipients id={}: {}",
                    eventName, row.get("id"), e.getMessage(), e);
            return List.of();
        }
    }

    static Map<String, Object> buildChotPhienFill(Map<String, Object> row) {
        Map<String, Object> fill = new LinkedHashMap<>();
        fill.put("code", stringVal(row.get("code"), ""));
        fill.put("site_name", stringVal(row.get("site_name"), ""));
        fill.put("floor_name", stringVal(row.get("floor_name"), "Toàn cơ sở / Kho"));
        fill.put("count_date", stringVal(row.get("count_date"), ""));
        fill.put("conducted_by_name", stringVal(row.get("conducted_by_name"), "Chưa chỉ định"));
        fill.put("finalized_at", formatTimestamp(row.get("finalized_at")));
        fill.put("note", stringVal(row.get("note"), "Không có"));
        fill.put("line_count", numberVal(row.get("line_count"), 0));
        fill.put("created_count", numberVal(row.get("created_count"), 0));
        fill.put("updated_count", numberVal(row.get("updated_count"), 0));
        fill.put("unchanged_count", numberVal(row.get("unchanged_count"), 0));
        fill.put("ky_ten", SIGNATURE);
        return fill;
    }

    static Map<String, Object> buildMoPhienFill(Map<String, Object> row) {
        Map<String, Object> fill = new LinkedHashMap<>();
        fill.put("code", stringVal(row.get("code"), ""));
        fill.put("site_name", stringVal(row.get("site_name"), ""));
        fill.put("floor_name", stringVal(row.get("floor_name"), "Toàn cơ sở / Kho"));
        fill.put("count_date", stringVal(row.get("count_date"), ""));
        fill.put("conducted_by_name", stringVal(row.get("conducted_by_name"), "Chưa chỉ định"));
        fill.put("line_count", numberVal(row.get("line_count"), 0));
        fill.put("note", stringVal(row.get("note"), "Không có"));
        fill.put("ky_ten", SIGNATURE);
        return fill;
    }

    static Map<String, Object> buildTaoPhieuFill(Map<String, Object> row, String requestEmail) {
        Map<String, Object> fill = new LinkedHashMap<>();
        fill.put("request_no", stringVal(row.get("request_no"), ""));
        fill.put("request_type_name", stringVal(row.get("request_type_name"), stringVal(row.get("request_type"), "")));
        fill.put("status_name", formatStatusName(stringVal(row.get("status"), "PENDING")));
        fill.put("effective_date", stringVal(row.get("effective_date"), ""));
        fill.put("created_by_name", firstNonBlank(
                stringVal(row.get("created_by_name"), ""),
                requestEmail,
                stringVal(row.get("created_by"), "")));
        fill.put("created_at", formatTimestamp(row.get("created_at")));
        fill.put("to_site_name", stringVal(row.get("to_site_name"), "Không áp dụng"));
        fill.put("reason", stringVal(row.get("reason"), "Không có"));
        fill.put("ky_ten", SIGNATURE);
        return fill;
    }

    static Map<String, Object> buildDuyetPhieuFill(Map<String, Object> row, String requestEmail) {
        String targetInfo = firstNonBlank(
                joinNonBlank(" - ",
                        stringVal(row.get("to_holder_name"), ""),
                        stringVal(row.get("to_site_name"), "")),
                stringVal(row.get("to_owner_name"), ""),
                "Không có");

        Map<String, Object> fill = new LinkedHashMap<>();
        fill.put("request_no", stringVal(row.get("request_no"), ""));
        fill.put("request_type_name", stringVal(row.get("request_type_name"), stringVal(row.get("request_type"), "")));
        fill.put("effective_date", stringVal(row.get("effective_date"), ""));
        fill.put("decided_by_name", firstNonBlank(
                stringVal(row.get("decided_by_name"), ""),
                requestEmail,
                stringVal(row.get("decided_by"), "")));
        fill.put("decided_at", formatTimestamp(row.get("decided_at")));
        fill.put("asset_count", numberVal(row.get("asset_count"), 0));
        fill.put("target_info", targetInfo);
        fill.put("decision_note", stringVal(row.get("decision_note"), "Không có"));
        fill.put("ky_ten", SIGNATURE);
        return fill;
    }

    private static String formatStatusName(String status) {
        return switch (status) {
            case "PENDING" -> "Chờ phê duyệt";
            case "APPROVED" -> "Đã phê duyệt";
            case "CANCELLED" -> "Đã hủy";
            default -> status;
        };
    }

    private static String formatTimestamp(Object value) {
        if (value == null) {
            return "";
        }
        try {
            if (value instanceof Timestamp ts) {
                return DATE_TIME_FMT.format(ts.toInstant().atZone(VN_ZONE));
            }
            if (value instanceof OffsetDateTime odt) {
                return DATE_TIME_FMT.format(odt.atZoneSameInstant(VN_ZONE));
            }
            if (value instanceof Instant inst) {
                return DATE_TIME_FMT.format(inst.atZone(VN_ZONE));
            }
            String text = value.toString().trim();
            if (text.isEmpty()) {
                return "";
            }
            return DATE_TIME_FMT.format(OffsetDateTime.parse(text).atZoneSameInstant(VN_ZONE));
        } catch (Exception ignored) {
            return value.toString();
        }
    }

    private static String stringVal(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? fallback : text;
    }

    private static Number numberVal(Object value, Number fallback) {
        if (value instanceof Number num) {
            return num;
        }
        if (value != null) {
            try {
                return Long.parseLong(value.toString().trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static String nonBlankOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String joinNonBlank(String delimiter, String first, String second) {
        boolean hasFirst = first != null && !first.isBlank();
        boolean hasSecond = second != null && !second.isBlank();
        if (hasFirst && hasSecond) {
            return first.trim() + delimiter + second.trim();
        }
        return hasFirst ? first.trim() : (hasSecond ? second.trim() : "");
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    public record NotificationRecipient(String email, String fullName) {
    }
}
