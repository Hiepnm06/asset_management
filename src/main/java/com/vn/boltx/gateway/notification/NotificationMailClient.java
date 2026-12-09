package com.vn.boltx.gateway.notification;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.vn.boltx.gateway.utils.JsonUtils;

/**
 * HTTP client gọi One Bolt Notification/Email.
 */
public class NotificationMailClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationMailClient.class);

    private static final String DEFAULT_BASE_URL = "https://one-bolt-notification-email-notifcation-backend.ufznwr.easypanel.host";
    private static final String EMAIL_PATH = "/worker/notification/email";
    private static final String EMAIL_QUEUE_PATH = "/worker/notification/email-queue";

    private final boolean enabled;
    private final String baseUrl;
    private final String mailKey;
    private final boolean useQueue;
    private final boolean dryRun;
    private final Duration timeout;
    private final String sourceService;
    private final String fromName;
    private final HttpClient httpClient;

    public NotificationMailClient(
            boolean enabled,
            String baseUrl,
            String mailKey,
            boolean useQueue,
            boolean dryRun,
            Duration timeout,
            String sourceService,
            String fromName) {
        this.enabled = enabled;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.mailKey = mailKey != null ? mailKey.trim() : "";
        this.useQueue = useQueue;
        this.dryRun = dryRun;
        this.timeout = timeout != null ? timeout : Duration.ofSeconds(15);
        this.sourceService = (sourceService == null || sourceService.isBlank()) ? "gw-asset-management" : sourceService.trim();
        this.fromName = fromName != null ? fromName.trim() : "";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public static NotificationMailClient fromProperties(Properties props) {
        boolean enabled = Boolean.parseBoolean(props.getProperty("notification.enabled", "false"));
        String baseUrl = firstNonBlank(
                System.getenv("NOTI_URL"),
                props.getProperty("notification.base-url"),
                DEFAULT_BASE_URL);
        String mailKey = firstNonBlank(
                System.getenv("NOTI_MAIL_KEY"),
                props.getProperty("notification.mail-key"),
                "");
        boolean useQueue = Boolean.parseBoolean(props.getProperty("notification.use-queue", "true"));
        boolean dryRun = Boolean.parseBoolean(props.getProperty("notification.dry-run", "false"));
        long timeoutMs = Long.parseLong(props.getProperty("notification.timeout-ms", "15000"));
        String sourceService = props.getProperty("notification.source-service", "gw-asset-management");
        String fromName = props.getProperty("notification.from-name", "");

        return new NotificationMailClient(
                enabled,
                baseUrl,
                mailKey,
                useQueue,
                dryRun,
                Duration.ofMillis(timeoutMs),
                sourceService,
                fromName);
    }

    public boolean isReady() {
        return enabled && !baseUrl.isBlank() && !mailKey.isBlank();
    }

    public SendResult sendTemplateEmail(
            String to,
            String templateKey,
            Map<String, Object> fill,
            String messageId) {
        if (to == null || to.isBlank()) {
            log.warn("Recipient email is blank, skipping template={}", templateKey);
            return SendResult.skipped("blank recipient");
        }
        return sendTemplateEmail(java.util.List.of(to.trim()), templateKey, fill, messageId);
    }

    public SendResult sendTemplateEmail(
            java.util.List<String> recipients,
            String templateKey,
            Map<String, Object> fill,
            String messageId) {
        if (!enabled) {
            log.debug("Notification disabled, skipping email recipients={} template={}", recipients, templateKey);
            return SendResult.skipped("notification.enabled=false");
        }
        if (mailKey.isBlank()) {
            log.warn("Notification mail key is missing (set NOTI_MAIL_KEY or notification.mail-key), skipping email recipients={} template={}",
                    recipients, templateKey);
            return SendResult.skipped("missing mailKey");
        }

        java.util.List<String> validRecipients = recipients == null
                ? java.util.List.of()
                : recipients.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (validRecipients.isEmpty()) {
            log.warn("Recipient list is empty, skipping template={}", templateKey);
            return SendResult.skipped("empty recipients");
        }
        if (validRecipients.size() > 50) {
            log.warn("Recipient count={} exceeds Notification limit of 50, truncating to first 50 for template={}",
                    validRecipients.size(), templateKey);
            validRecipients = validRecipients.subList(0, 50);
        }

        // Lưu ý từ mail-service-tich-hop.html: /email-queue không hỗ trợ dry_run
        boolean sendViaQueue = useQueue && !dryRun;
        String endpoint = baseUrl + (sendViaQueue ? EMAIL_QUEUE_PATH : EMAIL_PATH);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", validRecipients.size() == 1 ? validRecipients.get(0) : validRecipients);
        body.put("template", templateKey);
        body.put("fill", sanitizeFill(fill));
        body.put("source_service", sourceService);
        if (!fromName.isBlank()) {
            body.put("from_name", fromName);
        }
        if (messageId != null && !messageId.isBlank()) {
            body.put("message_id", messageId);
        }
        if (dryRun) {
            body.put("dry_run", true);
        }

        String jsonBody = JsonUtils.toJsonString(body);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(timeout)
                .header("Authorization", "Bearer " + mailKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            String respBody = response.body();

            if (status == 401) {
                log.error("Notification auth failed (HTTP 401) endpoint={} to={} template={}",
                        endpoint, validRecipients, templateKey);
                return new SendResult(false, status, respBody, "HTTP 401: invalid or missing key");
            }

            if (status < 200 || status >= 300) {
                log.error("Notification HTTP error status={} endpoint={} to={} template={} body={}",
                        status, endpoint, validRecipients, templateKey, truncate(respBody, 500));
                return new SendResult(false, status, respBody, "HTTP " + status);
            }

            JsonNode root = JsonUtils.toJsonNode(respBody);
            boolean hasOk = root != null && root.has("ok");
            boolean ok = !hasOk || root.path("ok").asBoolean(false);
            String logId = root != null ? root.path("log_id").asText("") : "";
            String jetstream = root != null ? root.path("jetstream").toString() : "";
            if (!ok) {
                String error = root.path("error").asText("unknown error");
                log.error("Notification business error to={} template={} error={}", validRecipients, templateKey, error);
                return new SendResult(false, status, respBody, error);
            }

            log.info("Notification success queued={} dryRun={} ok={} to={} template={} messageId={} logId={} jetstream={} response={}",
                    sendViaQueue, dryRun, hasOk ? ok : "not-provided", validRecipients, templateKey,
                    messageId, logId, jetstream, truncate(respBody, 400));
            return new SendResult(true, status, respBody, null);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while sending email to={} template={}", validRecipients, templateKey, e);
            return new SendResult(false, 0, null, "interrupted: " + e.getMessage());
        } catch (IOException e) {
            log.error("IO error sending email endpoint={} to={} template={}: {}",
                    endpoint, validRecipients, templateKey, e.getMessage(), e);
            return new SendResult(false, 0, null, e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error sending email to={} template={}: {}",
                    validRecipients, templateKey, e.getMessage(), e);
            return new SendResult(false, 0, null, e.getMessage());
        }
    }

    /**
     * Notification Service từ chối nếu bất kỳ biến nào trong fill có giá trị null.
     */
    private static Map<String, Object> sanitizeFill(Map<String, Object> fill) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        if (fill == null) {
            return sanitized;
        }
        for (Map.Entry<String, Object> entry : fill.entrySet()) {
            Object val = entry.getValue();
            if (val == null) {
                sanitized.put(entry.getKey(), "");
            } else if (val instanceof Number || val instanceof String) {
                sanitized.put(entry.getKey(), val);
            } else {
                sanitized.put(entry.getKey(), val.toString());
            }
        }
        return sanitized;
    }

    private static String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return "";
    }

    private static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen) + "...";
    }

    public record SendResult(boolean success, int statusCode, String responseBody, String errorMessage) {
        public static SendResult skipped(String reason) {
            return new SendResult(false, 0, null, "skipped: " + reason);
        }
    }
}
