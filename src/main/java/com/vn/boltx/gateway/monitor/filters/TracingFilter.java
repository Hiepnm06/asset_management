package com.vn.boltx.gateway.monitor.filters;

import java.io.IOException;
import java.util.UUID;

import org.slf4j.MDC;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

public class TracingFilter implements Filter {

    public static final String TRACE_ID = "traceId";
    public static final String HEADER = "X-Trace-Id";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest req = (HttpServletRequest) request;

        // 1. Lấy từ header nếu client gửi lên
        String traceId = req.getHeader(HEADER);

        // 2. Nếu không có generate mới
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }

        try {
            // 3. Gắn vào request context
            req.setAttribute(TRACE_ID, traceId);
            // 4. Gắn vào logging MDC
            MDC.put(TRACE_ID, traceId);
            
            chain.doFilter(request, response);

        } finally {
            MDC.remove(TRACE_ID);
        }
    }
}
