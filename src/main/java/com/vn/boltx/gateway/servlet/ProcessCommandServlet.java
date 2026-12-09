package com.vn.boltx.gateway.servlet;

import java.io.IOException;

import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessRequest;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessResponse;
import com.vn.boltx.gateway.monitor.filters.TracingFilter;
import com.vn.boltx.gateway.notification.NotificationDispatcher;
import com.vn.boltx.gateway.utils.JsonUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ProcessCommandServlet extends HttpServlet {
    private static final int MAX_LOG_LENGTH = 1000;
    // SQLSTATE mặc định của `raise exception` trong plpgsql
    private static final String RAISE_EXCEPTION_SQL_STATE = "P0001";

    public final Logger log = LoggerFactory.getLogger(this.getClass());

    private final PostgreRepository postgreRepository;
    private final NotificationDispatcher notificationDispatcher;

    public ProcessCommandServlet(PostgreRepository postgreRepository) {
        this(postgreRepository, null);
    }

    public ProcessCommandServlet(
            PostgreRepository postgreRepository,
            NotificationDispatcher notificationDispatcher) {
        this.postgreRepository = postgreRepository;
        this.notificationDispatcher = notificationDispatcher;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        BackQueryProcessResponse backQueryProcessResponse;
        String traceId = req.getAttribute(TracingFilter.TRACE_ID).toString();

        try {
            // Đọc dữ liệu từ request body
            BackQueryProcessRequest backQueryProcessRequest = JsonUtils.readBody(req, BackQueryProcessRequest.class);
            String cmd = backQueryProcessRequest.cmd();
            String email = backQueryProcessRequest.email();
            String jsonInput = backQueryProcessRequest.data().toString();

            log.info("Request: {}", backQueryProcessRequest);

            var result = postgreRepository.callSpProcessCommand(cmd, jsonInput, email);
            backQueryProcessResponse = new BackQueryProcessResponse(1, "OK", traceId, result);

            if (notificationDispatcher != null) {
                try {
                    notificationDispatcher.dispatchAsync(cmd, email, backQueryProcessRequest.data(), result, traceId);
                } catch (Exception notifyEx) {
                    log.warn("Failed to enqueue notification for cmd={}: {}", cmd, notifyEx.getMessage(), notifyEx);
                }
            }

        } catch (PSQLException ex) {
            if (RAISE_EXCEPTION_SQL_STATE.equals(ex.getSQLState()) && ex.getServerErrorMessage() != null) {
                log.warn("Business error from SP: {}", ex.getServerErrorMessage().getMessage());
                backQueryProcessResponse = new BackQueryProcessResponse(HttpServletResponse.SC_BAD_REQUEST,
                        ex.getServerErrorMessage().getMessage(), traceId, null);
            } else {
                log.error("Error in BackCoreServlet", ex);
                backQueryProcessResponse = new BackQueryProcessResponse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "Lỗi hệ thống", traceId, null);
            }
        } catch (Exception ex) {
            log.error("Error in BackCoreServlet", ex);
            backQueryProcessResponse = new BackQueryProcessResponse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Lỗi hệ thống", traceId, null);
        }

        int httpStatus = backQueryProcessResponse.iRc() == 1
                ? HttpServletResponse.SC_OK
                : backQueryProcessResponse.iRc();
        writeJson(resp, httpStatus, backQueryProcessResponse);
    }

    protected void writeJson(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");

        log.info("Response: {}", truncate(JsonUtils.toJsonString(body)));

        // Chuyển class thành Json, ghi vào stream trả về trong response
        JsonUtils.writeValue(resp.getOutputStream(), body);
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_LOG_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_LOG_LENGTH) + "... (" + text.length() + " chars)";
    }
}
