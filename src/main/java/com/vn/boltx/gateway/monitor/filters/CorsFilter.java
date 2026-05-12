package com.vn.boltx.gateway.monitor.filters;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

public class CorsFilter implements Filter {

    // whitelist domain (production nên dùng whitelist)
    private static final Set<String> ALLOWED_ORIGINS = Set.of(
            "http://localhost:3000",
            "https://your-frontend.com");

    private static final String ALLOWED_METHODS = "GET,POST,PUT,PATCH,DELETE,OPTIONS";
    private static final String ALLOWED_HEADERS = "Content-Type, Authorization, X-Requested-With";
    private static final String EXPOSE_HEADERS = "Content-Length, Content-Range";
    private static final String MAX_AGE = "3600"; // cache preflight 1h

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        String origin = request.getHeader("Origin");

        // Chỉ echo lại origin nếu nằm trong whitelist
        if (origin != null && ALLOWED_ORIGINS.contains(origin)) {
            response.setHeader("Access-Control-Allow-Origin", origin);
            // Nếu dùng cookie / session:
            // response.setHeader("Access-Control-Allow-Credentials", "true");
        }

        response.setHeader("Vary", "Origin");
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
