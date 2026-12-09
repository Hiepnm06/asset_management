package com.vn.boltx.gateway;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

import com.vn.boltx.gateway.notification.CommandNotificationDispatcher;
import com.vn.boltx.gateway.notification.NotificationDispatcher;
import com.vn.boltx.gateway.notification.NotificationMailClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vn.boltx.gateway.db.PostgreRepository;
import com.vn.boltx.gateway.db.connection.PostgreDataSourceFactory;
import com.vn.boltx.gateway.monitor.MonitorHttpServer;
import com.vn.boltx.gateway.tcp.ConnectionRegistry;
import com.vn.boltx.gateway.tcp.IpWhitelist;
import com.vn.boltx.gateway.tcp.TcpSocketServer;
import com.vn.boltx.gateway.worker.ProcessMessageWorker;
import com.zaxxer.hikari.HikariDataSource;

public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static Properties APP_CONFIG;

    public static void main(String[] args) throws Exception {
        loadAppConfig();

        int socketPort = Integer.parseInt(APP_CONFIG.getProperty("socket.port", "9000"));
        int monitorPort = Integer.parseInt(APP_CONFIG.getProperty("monitor.port", "9001"));
        int maxPacketSize = Integer.parseInt(APP_CONFIG.getProperty("max.packet.size", "1048576"));
        int heartbeatTimeoutMs = Integer.parseInt(APP_CONFIG.getProperty("heartbeat.timeout.ms", "60000"));
        int dbPoolSize = Integer.parseInt(APP_CONFIG.getProperty("db.pool.maximumPoolSize", "10"));
        int dbWorkerCount = Integer.parseInt(APP_CONFIG.getProperty("db.worker.count", Integer.toString(dbPoolSize)));
        int dbQueueCapacity = Integer.parseInt(APP_CONFIG.getProperty("db.queue.capacity", "10000"));
        IpWhitelist ipWhitelist = IpWhitelist.parse(APP_CONFIG.getProperty("socket.ip.whitelist", "*"));
        String corsAllowedOrigins = APP_CONFIG.getProperty("cors.allowed-origins", "*");

        // Start connection pool xử lý phía database
        HikariDataSource dataSource2 = PostgreDataSourceFactory.create(APP_CONFIG);
        PostgreRepository postgreRepository = new PostgreRepository(dataSource2);

        NotificationMailClient mailClient = NotificationMailClient.fromProperties(APP_CONFIG);
        NotificationDispatcher notificationDispatcher =
                CommandNotificationDispatcher.fromProperties(mailClient, APP_CONFIG, postgreRepository);
        log.info("Notification dispatcher initialized mode=template ready={}", mailClient.isReady());

        // Khởi tạo worker xử lý message từ socket và gửi vào database
        ProcessMessageWorker processMessageWorker = new ProcessMessageWorker(postgreRepository, dbWorkerCount,
                dbQueueCapacity);

        ConnectionRegistry registry = new ConnectionRegistry();

        TcpSocketServer socketServer = new TcpSocketServer(socketPort, maxPacketSize, registry, ipWhitelist,
                processMessageWorker, heartbeatTimeoutMs);

        MonitorHttpServer monitorHttpServer = new MonitorHttpServer(monitorPort, registry, processMessageWorker, postgreRepository,
                notificationDispatcher, corsAllowedOrigins);

        // Đăng ký shutdown hook để đảm bảo tài nguyên được giải phóng đúng cách
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                monitorHttpServer.close();
                notificationDispatcher.close();
                socketServer.close();
                processMessageWorker.close();
                log.info("Socket Server closed");
            } catch (IOException e) {
                log.warn("Error while shutting down socket server", e);
            }
        }));

        log.info("Socket Gateway booting...");
        processMessageWorker.start();
        try {
            monitorHttpServer.start();
        } catch (Exception e) {
            throw new IOException("Could not start monitor HTTP server", e);
        }
        socketServer.start();
    }

    static void loadAppConfig() throws IOException {
        Properties props = new Properties();
        Path configPath = Paths.get("config", "app_config.cfg");
        try (FileInputStream fis = new FileInputStream(configPath.toFile())) {
            props.load(fis);
        }
        APP_CONFIG = props;

        log.debug(props.toString());
    }
}
