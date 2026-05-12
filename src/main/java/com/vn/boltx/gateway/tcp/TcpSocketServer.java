package com.vn.boltx.gateway.tcp;

import com.vn.boltx.gateway.model.PayloadTcpMessage;
import com.vn.boltx.gateway.model.QueuedDbMessage;
import com.vn.boltx.gateway.utils.JsonUtils;
import com.vn.boltx.gateway.worker.ProcessMessageWorker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class TcpSocketServer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TcpSocketServer.class);

    private static final byte[] PING = "PING".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PONG = "PONG".getBytes(StandardCharsets.UTF_8);
    private static final int MAX_SERVER_PING_ATTEMPTS = 3;

    private final int port;
    private final PacketReader packetReader;
    private final ConnectionRegistry registry;
    private final IpWhitelist ipWhitelist;
    private final ProcessMessageWorker dbMessageWorker;
    private final int serverPingIdleTimeoutMs;
    private final ExecutorService clientExecutor;
    private final AtomicLong traceSequence = new AtomicLong();
    private volatile boolean running;
    private ServerSocket serverSocket;

    public TcpSocketServer(int port, int maxPacketSize, ConnectionRegistry registry, IpWhitelist ipWhitelist,
            ProcessMessageWorker dbMessageWorker, int serverPingIdleTimeoutMs) {
        this.port = port;
        this.packetReader = new PacketReader(maxPacketSize);
        this.registry = registry;
        this.ipWhitelist = ipWhitelist;
        this.dbMessageWorker = dbMessageWorker;
        this.serverPingIdleTimeoutMs = serverPingIdleTimeoutMs;
        this.clientExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket(port);
        running = true;

        log.info("Socket server listening on port {}", port);

        while (running) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                if (!isAllowed(socket)) {
                    continue;
                }
                clientExecutor.submit(() -> handleClient(socket));
            } catch (SocketException e) {
                if (running) {
                    throw e;
                }
            }
        }
    }

    private boolean isAllowed(Socket socket) throws IOException {
        if (ipWhitelist.isAllowed(socket.getInetAddress())) {
            return true;
        }

        log.warn("Rejected client remote={} reason=ip_not_whitelisted", socket.getRemoteSocketAddress());
        socket.close();
        return false;
    }

    private void handleClient(Socket socket) {
        ConnectionSession session = new ConnectionSession(socket);
        registry.add(session);

        log.info("Client connected sessionId={} remote={}", session.getSessionId(), socket.getRemoteSocketAddress());

        try (socket) {
            socket.setSoTimeout(serverPingIdleTimeoutMs);
            int missedPingAttempts = 0;

            while (running && !socket.isClosed()) {
                try {
                    GatewayPacket packet = packetReader.read(socket.getInputStream());
                    session.heartbeat();
                    missedPingAttempts = 0;
                    handlePacket(session, packet);
                } catch (SocketTimeoutException e) {
                    long idleMs = System.currentTimeMillis() - session.getLastHeartbeat();
                    if (idleMs < serverPingIdleTimeoutMs) {
                        continue;
                    }

                    if (missedPingAttempts >= MAX_SERVER_PING_ATTEMPTS) {
                        log.info("Client heartbeat timeout sessionId={} timeoutMs={} pingAttempts={}",
                                session.getSessionId(), idleMs, missedPingAttempts);
                        break;
                    }

                    missedPingAttempts++;
                    log.debug("Sending PING to idle client sessionId={} idleMs={} attempt={}/{}",
                            session.getSessionId(), idleMs, missedPingAttempts, MAX_SERVER_PING_ATTEMPTS);

                    writePacket(session, createPing());
                }
            }
        } catch (EOFException e) {
            log.info("Client disconnected sessionId={}", session.getSessionId());
        } catch (IOException e) {
            log.warn("Client connection error sessionId={}: {}", session.getSessionId(), e.getMessage());
        } finally {
            registry.remove(session);
        }
    }

    // Chỉ dành cho case client sử dụng code cũ chưa sửa
    private byte[] createPing() {
        return JsonUtils.toJsonString(new PayloadTcpMessage("ping", getTimeForPing())).getBytes(StandardCharsets.UTF_8);
    }

    private String getTimeForPing() {
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss");
        ZonedDateTime now = ZonedDateTime.now();
        return dtf.format(now);
    }
    // End Chỉ dành cho case client sử dụng code cũ chưa sửa

    private void handlePacket(ConnectionSession session, GatewayPacket packet) throws IOException {
        if (Arrays.equals(packet.getPayload(), PING)) {
            log.info("Received PING from client sessionId={}", session.getSessionId());
            writePacket(session, PONG);
            return;
        }

        if (Arrays.equals(packet.getPayload(), PONG)) {
            log.debug("Received PONG from client sessionId={}", session.getSessionId());
            return;
        }

        String traceId = nextTraceId();
        try (MDC.MDCCloseable ignored = MDC.putCloseable("traceId", traceId)) {
            if (!dbMessageWorker.enqueue(new QueuedDbMessage(traceId, session.getSessionId(), packet.getPayload()))) {
                log.warn("DB queue full sessionId={} bytes={} payload={}", session.getSessionId(),
                        packet.getPayload().length, new String(packet.getPayload(), StandardCharsets.UTF_8));
                return;
            }

            log.debug("Queued message sessionId={} bytes={} queueSize={}", session.getSessionId(),
                    packet.getPayload().length, dbMessageWorker.queueSize());
        }
    }

    private String nextTraceId() {
        return Long.toHexString(System.currentTimeMillis()) + '-' + Long.toHexString(traceSequence.incrementAndGet());
    }

    private void writePacket(ConnectionSession session, byte[] payload) throws IOException {
        if (payload.length > 0xFFFF) {
            throw new IOException("Payload too large");
        }

        OutputStream out = session.getSocket().getOutputStream();
        out.write(ByteBuffer.allocate(2).putShort((short) payload.length).array());
        out.write(payload);
        out.flush();
    }

    @Override
    public void close() throws IOException {
        running = false;

        if (serverSocket != null) {
            serverSocket.close();
        }

        clientExecutor.shutdown();

        try {
            if (!clientExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                clientExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            clientExecutor.shutdownNow();
        }
    }
}
