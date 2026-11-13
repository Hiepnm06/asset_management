package com.vn.boltx.gateway.monitor.filters;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public class CorsFilter implements Filter {

    private static final String WILDCARD = "*";
    private static final String ALLOWED_METHODS = "GET,POST,PUT,PATCH,DELETE,OPTIONS";
    private static final String ALLOWED_HEADERS = "Content-Type, Authorization, X-Requested-With";
    private static final String EXPOSE_HEADERS = "Content-Length, Content-Range";
    private static final String MAX_AGE = "3600"; // cache preflight 1h

    private final boolean allowAnyOrigin;
    private final Set<String> allowedOrigins;

    /**
     * @param allowedOrigins "*" hoặc danh sách origin phân tách bằng dấu phẩy
     */
    public CorsFilter(String allowedOrigins) {
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.allowAnyOrigin = this.allowedOrigins.contains(WILDCARD);
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        if (allowAnyOrigin) {
            response.setHeader("Access-Control-Allow-Origin", WILDCARD);
        } else {
            // Chỉ echo lại origin nếu nằm trong whitelist
            String origin = request.getHeader("Origin");
            if (origin != null && allowedOrigins.contains(origin)) {
                response.setHeader("Access-Control-Allow-Origin", origin);
            }
            response.setHeader("Vary", "Origin");
        }

        response.setHeader("Access-Control-Allow-Methods", ALLOWED_METHODS);
        response.setHeader("Access-Control-Allow-Headers", ALLOWED_HEADERS);
        response.setHeader("Access-Control-Expose-Headers", EXPOSE_HEADERS);
        response.setHeader("Access-Control-Max-Age", MAX_AGE);

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT); // 204 gọn nhẹ
            return;
        }

        chain.doFilter(req, res);
    }
}
