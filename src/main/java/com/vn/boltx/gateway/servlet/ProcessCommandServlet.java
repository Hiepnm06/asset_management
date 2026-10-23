package com.vn.boltx.gateway.servlet;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessRequest;
import com.vn.boltx.gateway.dto.internal.BackQueryProcessResponse;
import com.vn.boltx.gateway.monitor.filters.TracingFilter;
import com.vn.boltx.gateway.utils.JsonUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ProcessCommandServlet extends HttpServlet {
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

            log.info("Request: {}", backQueryProcessRequest);

            var result = postgreRepository.callSpProcessCommand(cmd, jsonInput);
            backQueryProcessResponse = new BackQueryProcessResponse(1, "OK", traceId, result);

        } catch (Exception ex) {
            log.error("Error in BackCoreServlet", ex);
            backQueryProcessResponse = new BackQueryProcessResponse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Lỗi hệ thống", traceId, null);
        }

        writeJson(resp, HttpServletResponse.SC_OK, backQueryProcessResponse);
    }

    protected void writeJson(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");

        log.info("Response: {}", JsonUtils.toJsonString(body));

        // Chuyển class thành Json, ghi vào stream trả về trong response
        JsonUtils.writeValue(resp.getOutputStream(), body);
    }
}
