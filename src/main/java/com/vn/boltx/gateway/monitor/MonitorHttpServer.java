package com.vn.boltx.gateway.monitor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;

import org.eclipse.jetty.ee10.servlet.DefaultServlet;
import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.monitor.filters.CorsFilter;
import com.vn.boltx.gateway.monitor.filters.TracingFilter;
import com.vn.boltx.gateway.notification.NotificationDispatcher;
import com.vn.boltx.gateway.servlet.ProcessCommandServlet;
import com.vn.boltx.gateway.tcp.ConnectionRegistry;
import com.vn.boltx.gateway.worker.ProcessMessageWorker;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class MonitorHttpServer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(MonitorHttpServer.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final Server server;

    public MonitorHttpServer(int port, ConnectionRegistry registry, ProcessMessageWorker dbMessageWorker, PostgreRepository postgreRepository,
                             NotificationDispatcher notificationDispatcher,
                             String corsAllowedOrigins) {
        this.server = new Server(port);

        RuntimeMetricsService metricsService = new RuntimeMetricsService();
        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");

        EnumSet<DispatcherType> dispatches = EnumSet.of(
                DispatcherType.REQUEST,
                DispatcherType.ERROR,
                DispatcherType.ASYNC);

        // Tracing trước để đảm bảo tất cả log đều có traceId kể cả log của CORS
        context.addFilter(new FilterHolder(new TracingFilter()), "/*", dispatches);
        // CORS filter
        context.addFilter(new FilterHolder(new CorsFilter(corsAllowedOrigins)), "/*", dispatches);

        Path webRoot = Path.of("webapp").toAbsolutePath().normalize();
        log.info("Monitor web root: {} (exists={})", webRoot, Files.exists(webRoot));
        context.setBaseResourceAsPath(webRoot);
        context.setClassLoader(Thread.currentThread().getContextClassLoader());

        context.addServlet(new ServletHolder("default", DefaultServlet.class), "/");
        context.addServlet(new ServletHolder(new MonitorServlet(metricsService, registry, dbMessageWorker)), "/monitor");
        context.addServlet(new ServletHolder(new ProcessCommandServlet(postgreRepository, notificationDispatcher)), "/backProcess");

        this.server.setHandler(context);
    }

    public void start() throws Exception {
        server.start();
        log.info("Monitor HTTP server listening on port {}", server.getURI().getPort());
    }

    @Override
    public void close() {
        try {
            server.stop();
        } catch (Exception e) {
            log.warn("Error while stopping monitor HTTP server", e);
        }
    }

    private static final class MonitorServlet extends HttpServlet {

        private final RuntimeMetricsService metricsService;
        private final ConnectionRegistry registry;
        private final ProcessMessageWorker dbMessageWorker;

        private MonitorServlet(RuntimeMetricsService metricsService, ConnectionRegistry registry,
                               ProcessMessageWorker dbMessageWorker) {
            this.metricsService = metricsService;
            this.registry = registry;
            this.dbMessageWorker = dbMessageWorker;
        }

        @Override
        protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
            byte[] body = OBJECT_MAPPER.writeValueAsBytes(metricsService.snapshot(registry, dbMessageWorker));

            resp.setStatus(HttpServletResponse.SC_OK);
            resp.setContentType("application/json");
            resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
            resp.setContentLength(body.length);
            resp.getOutputStream().write(body);
        }
    }
}
