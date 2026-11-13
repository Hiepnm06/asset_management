package com.vn.boltx.gateway.servlet;

import java.io.IOException;

import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessRequest;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessResponse;
import com.vn.boltx.gateway.monitor.filters.TracingFilter;
import com.vn.boltx.gateway.utils.JsonUtils;
import com.vn.boltx.gateway.utils.JwtUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ProcessCommandServlet extends HttpServlet {
    private static final int MAX_LOG_LENGTH = 1000;
    private static final String AUTHORIZATION_HEADER = "Authorization";
    // SQLSTATE mặc định của `raise exception` trong plpgsql
    private static final String RAISE_EXCEPTION_SQL_STATE = "P0001";
    // SP phân quyền: thiếu/sai user_id, nhân viên đã nghỉ
    private static final String UNAUTHENTICATED_SQL_STATE = "28000";
    // SP phân quyền: chưa có vai trò hiệu lực hoặc vai trò không được phép chạy lệnh
    private static final String FORBIDDEN_SQL_STATE = "42501";

    public final Logger log = LoggerFactory.getLogger(this.getClass());

    private PostgreRepository postgreRepository;

    public ProcessCommandServlet(PostgreRepository postgreRepository) {
        this.postgreRepository = postgreRepository;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        BackQueryProcessResponse backQueryProcessResponse;
        String traceId = req.getAttribute(TracingFilter.TRACE_ID).toString();

        try {
            // Đọc dữ liệu từ request body
            BackQueryProcessRequest backQueryProcessRequest = JsonUtils.readBody(req, BackQueryProcessRequest.class);
            String cmd = backQueryProcessRequest.cmd();
            String jsonInput = backQueryProcessRequest.data().toString();
            String email = JwtUtils.extractEmail(req.getHeader(AUTHORIZATION_HEADER));

            log.info("Request: cmd={}, email={}, data={}", cmd, email, truncate(jsonInput));

            var result = postgreRepository.callSpProcessCommand(cmd, jsonInput, email);
            backQueryProcessResponse = new BackQueryProcessResponse(1, "OK", traceId, result);

        } catch (PSQLException ex) {
            int status = mapSpErrorStatus(ex.getSQLState());
            if (status != 0 && ex.getServerErrorMessage() != null) {
                log.warn("Error from SP [{} -> {}]: {}", ex.getSQLState(), status,
                        ex.getServerErrorMessage().getMessage());
                backQueryProcessResponse = new BackQueryProcessResponse(status,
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

    /** Trả 0 nếu SQLSTATE không phải lỗi do SP chủ động raise (coi là lỗi hệ thống). */
    private static int mapSpErrorStatus(String sqlState) {
        if (sqlState == null) {
            return 0;
        }
        return switch (sqlState) {
            case UNAUTHENTICATED_SQL_STATE -> HttpServletResponse.SC_UNAUTHORIZED;
            case FORBIDDEN_SQL_STATE -> HttpServletResponse.SC_FORBIDDEN;
            case RAISE_EXCEPTION_SQL_STATE -> HttpServletResponse.SC_BAD_REQUEST;
            default -> 0;
        };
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
