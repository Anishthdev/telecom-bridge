package com.telecombridge.gateway;

import com.telecombridge.diameter.DiameterAvp;
import com.telecombridge.diameter.DiameterCodec;
import com.telecombridge.diameter.DiameterMessage;
import jakarta.annotation.PostConstruct;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DiameterGatewayService {
    private static final Logger log = LoggerFactory.getLogger(DiameterGatewayService.class);
    private static final int CER_COMMAND_CODE = 257;
    private static final int CCR_COMMAND_CODE = 272;
    private static final int APP_ID = 4;
    private static final int INITIAL_REQUEST = 1;

    private final ExecutorService ioPool = Executors.newFixedThreadPool(8);
    private final Map<Integer, CompletableFuture<DiameterMessage>> pendingResponses = new ConcurrentHashMap<>();
    private final Object connectionLock = new Object();
    private final java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
    private volatile Socket socket;
    private volatile DataInputStream in;
    private volatile DataOutputStream out;
    private volatile boolean connected;

    @Value("${diameter.host:localhost}")
    private String host;

    @Value("${diameter.port:3868}")
    private int port;

    public CompletableFuture<ChargeResponse> chargeAsync(ChargeRequest request) {
        CompletableFuture<ChargeResponse> future = new CompletableFuture<>();
        ioPool.submit(() -> {
            try {
                ensureConnected();
                int hopByHop = random.nextInt(1, Integer.MAX_VALUE);
                int endToEnd = random.nextInt(1, Integer.MAX_VALUE);
                CompletableFuture<DiameterMessage> response = new CompletableFuture<>();
                pendingResponses.put(hopByHop, response);
                DiameterMessage ccr = new DiameterMessage();
                ccr.setCommandCode(CCR_COMMAND_CODE);
                ccr.setApplicationId(APP_ID);
                ccr.setHopByHop(hopByHop);
                ccr.setEndToEnd(endToEnd);
                ccr.setRequest(true);
                ccr.addAvp(new DiameterAvp(415, 0, 0, new byte[] {0x00, 0x00, 0x00, INITIAL_REQUEST}));
                ccr.addAvp(new DiameterAvp(444, 0, 0, request.getMsisdn().getBytes(StandardCharsets.UTF_8)));
                byte[] encodedCcr = DiameterCodec.encodeMessage(ccr);
                log.info("Sending CCR commandCode={} hopByHop={} endToEnd={} length={}", ccr.getCommandCode(), ccr.getHopByHop(), ccr.getEndToEnd(), encodedCcr.length);
                out.write(encodedCcr);
                out.flush();

                DiameterMessage answer = response.get(10, TimeUnit.SECONDS);
                log.info("Received CCR answer commandCode={} hopByHop={} endToEnd={}", answer.getCommandCode(), answer.getHopByHop(), answer.getEndToEnd());
                future.complete(new ChargeResponse("SUCCESS", request.getMsisdn(), String.valueOf(answer.getCommandCode()), "CCR accepted"));
            } catch (TimeoutException ex) {
                log.error("Diameter timeout waiting for CCA for msisdn={} after sending CCR", request.getMsisdn(), ex);
                future.complete(new ChargeResponse("ERROR", request.getMsisdn(), "504", "Diameter timeout waiting for CCA"));
            } catch (Exception ex) {
                log.error("Diameter charge failed for msisdn={}", request.getMsisdn(), ex);
                closeConnection();
                future.complete(new ChargeResponse("ERROR", request.getMsisdn(), "503", ex.getMessage()));
            }
        });
        return future;
    }

    @PostConstruct
    public void start() {
        ioPool.submit(this::initializeConnection);
    }

    public void restart() {
        connected = false;
        ioPool.submit(this::initializeConnection);
    }

    private void ensureConnected() throws IOException {
        if (connected && socket != null && !socket.isClosed()) {
            return;
        }
        synchronized (connectionLock) {
            if (connected && socket != null && !socket.isClosed()) {
                return;
            }
            initializeConnection();
        }
    }

    private void initializeConnection() {
        try {
            socket = new Socket(host, port);
            socket.setTcpNoDelay(true);
            out = new DataOutputStream(socket.getOutputStream());
            in = new DataInputStream(socket.getInputStream());
            connected = true;
            log.info("Connected to diameter server {}:{}", host, port);

            DiameterMessage cer = new DiameterMessage();
            cer.setCommandCode(CER_COMMAND_CODE);
            cer.setApplicationId(0);
            cer.setHopByHop(1);
            cer.setEndToEnd(1);
            cer.setRequest(true);
            cer.addAvp(new DiameterAvp(0, 0, 0, new byte[] {0x00, 0x00, 0x00, 0x00}));
            cer.addAvp(new DiameterAvp(258, 0, 0, "telecom-bridge".getBytes(StandardCharsets.UTF_8)));
            cer.addAvp(new DiameterAvp(260, 0, 0, "telecom-bridge".getBytes(StandardCharsets.UTF_8)));
            byte[] cerBytes = DiameterCodec.encodeMessage(cer);
            log.info("Sending CER: length={} commandCode={} hopByHop={} endToEnd={}", 
                    cerBytes.length, cer.getCommandCode(), cer.getHopByHop(), cer.getEndToEnd());
            out.write(cerBytes);
            out.flush();

            readLoop();
        } catch (IOException e) {
            connected = false;
            log.error("Diameter connection failure", e);
        }
    }

    private void readLoop() {
        new Thread(() -> {
            while (connected && socket != null && !socket.isClosed()) {
                try {
                    byte[] header = new byte[20];
                    in.readFully(header);
                    // Inline message length extraction
                    int messageLength = ((header[5] & 0xFF) << 16) | ((header[6] & 0xFF) << 8) | (header[7] & 0xFF);
                    if (messageLength <= 0 || messageLength < 20) {
                        throw new IOException("Invalid Diameter message length: " + messageLength);
                    }
                    byte[] packet = new byte[messageLength];
                    System.arraycopy(header, 0, packet, 0, header.length);
                    if (messageLength > 20) {
                        byte[] body = new byte[messageLength - 20];
                        in.readFully(body);
                        System.arraycopy(body, 0, packet, 20, body.length);
                    }
                    DiameterMessage message = DiameterCodec.decodeMessage(packet);
                    if (message == null) {
                        continue;
                    }
                    int hopByHop = message.getHopByHop();
                    log.info("Received Diameter message commandCode={} hopByHop={} request={} applicationId={} length={}",
                            message.getCommandCode(), hopByHop, message.isRequest(), message.getApplicationId(), packet.length);
                    CompletableFuture<DiameterMessage> future = pendingResponses.remove(hopByHop);
                    if (future != null) {
                        log.info("Matched pending request for hopByHop={} with commandCode={}", hopByHop, message.getCommandCode());
                        future.complete(message);
                    } else {
                        log.warn("No pending request matched hopByHop={} for commandCode={}", hopByHop, message.getCommandCode());
                    }
                } catch (IOException e) {
                    connected = false;
                    log.warn("Diameter socket closed; reconnecting on next request", e);
                    closeConnection();
                    break;
                }
            }
        }, "diameter-read-loop").start();
    }

    private void closeConnection() {
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (out != null) {
                out.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        in = null;
        out = null;
        socket = null;
        connected = false;
    }
}
