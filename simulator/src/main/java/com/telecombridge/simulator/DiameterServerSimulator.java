package com.telecombridge.simulator;

import com.telecombridge.diameter.DiameterAvp;
import com.telecombridge.diameter.DiameterCodec;
import com.telecombridge.diameter.DiameterMessage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class DiameterServerSimulator {
    private static final int PORT = 3868;
    private static final int CER_COMMAND_CODE = 257;
    private static final int CCR_COMMAND_CODE = 272;
    private static final int CCA_COMMAND_CODE = 272;
    private static final int APP_ID = 4;

    public static void main(String[] args) throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(4);
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("Diameter simulator listening on port " + PORT);
            while (true) {
                Socket socket = serverSocket.accept();
                executor.submit(() -> handleClient(socket));
            }
        }
    }

    private static void handleClient(Socket socket) {
        System.out.println("New client connected from " + socket.getInetAddress());
        System.out.flush();
        try (socket;
             DataInputStream in = new DataInputStream(socket.getInputStream());
             DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {
            while (!socket.isClosed()) {
                byte[] header = new byte[20];
                try {
                    in.readFully(header);
                } catch (EOFException eof) {
                    System.err.println("Client closed the socket during Diameter read");
                    System.err.flush();
                    return;
                }
                try {
                    // Inline length extraction to avoid potential JIT issues with static method calls
                    int length = ((header[5] & 0xFF) << 16) | ((header[6] & 0xFF) << 8) | (header[7] & 0xFF);
                    if (length <= 0 || length < 20) {
                        continue;
                    }
                    byte[] payload = new byte[length];
                    System.arraycopy(header, 0, payload, 0, header.length);
                    if (length > 20) {
                        byte[] body = new byte[length - 20];
                        in.readFully(body);
                        System.arraycopy(body, 0, payload, 20, body.length);
                    }
                    
                    // Inline decoding
                    java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(payload);
                    int version = buffer.get() & 0xFF;
                    int flags = buffer.get() & 0xFF;
                    int commandCode = ((buffer.get() & 0xFF) << 16) | ((buffer.get() & 0xFF) << 8) | (buffer.get() & 0xFF);
                    buffer.position(8);
                    int applicationId = buffer.getInt();
                    int hopByHop = buffer.getInt();
                    int endToEnd = buffer.getInt();
                    
                    System.out.println("Received Diameter message: commandCode=" + commandCode + " hopByHop=" + hopByHop);
                    
                    if (commandCode == CER_COMMAND_CODE) {
                        sendCeaInline(out, hopByHop, endToEnd);
                    } else if (commandCode == CCR_COMMAND_CODE) {
                        sendCcaInline(out, hopByHop, endToEnd);
                    }
                } catch (Exception e) {
                    System.err.println("Error processing Diameter message: " + e.getMessage());
                    e.printStackTrace(System.err);
                }
            }
        } catch (IOException e) {
            System.err.println("Simulator client error: " + e.getMessage());
            e.printStackTrace();
            System.err.flush();
        }
    }

    private static void sendCeaInline(DataOutputStream out, int hopByHop, int endToEnd) throws IOException {
        // Build CEA message inline
        int length = 20 + 12; // Header + one AVP (268 with result code 0)
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(length);
        buffer.put((byte) 1); // version
        buffer.put((byte) 0x00); // flags (response)
        buffer.put((byte) ((CER_COMMAND_CODE >>> 16) & 0xFF));
        buffer.put((byte) ((CER_COMMAND_CODE >>> 8) & 0xFF));
        buffer.put((byte) (CER_COMMAND_CODE & 0xFF));
        buffer.put((byte) ((length >>> 16) & 0xFF));
        buffer.put((byte) ((length >>> 8) & 0xFF));
        buffer.put((byte) (length & 0xFF));
        buffer.putInt(0); // applicationId
        buffer.putInt(hopByHop);
        buffer.putInt(endToEnd);
        // AVP 268: Result-Code (0)
        buffer.putInt(268);
        buffer.putInt((0 << 24) | 12); // flags and length
        buffer.putInt(0);
        byte[] encoded = buffer.array();
        out.write(encoded);
        out.flush();
        System.out.println("Sent CEA: " + encoded.length + " bytes");
    }
    
    private static void sendCcaInline(DataOutputStream out, int hopByHop, int endToEnd) throws IOException {
        // Build CCA message inline
        int length = 20 + 12; // Header + one AVP
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(length);
        buffer.put((byte) 1); // version
        buffer.put((byte) 0x00); // flags (response)
        buffer.put((byte) ((CCR_COMMAND_CODE >>> 16) & 0xFF));
        buffer.put((byte) ((CCR_COMMAND_CODE >>> 8) & 0xFF));
        buffer.put((byte) (CCR_COMMAND_CODE & 0xFF));
        buffer.put((byte) ((length >>> 16) & 0xFF));
        buffer.put((byte) ((length >>> 8) & 0xFF));
        buffer.put((byte) (length & 0xFF));
        buffer.putInt(APP_ID); // applicationId
        buffer.putInt(hopByHop);
        buffer.putInt(endToEnd);
        // AVP 268: Result-Code (0)
        buffer.putInt(268);
        buffer.putInt((0 << 24) | 12); // flags and length
        buffer.putInt(0);
        byte[] encoded = buffer.array();
        out.write(encoded);
        out.flush();
        System.out.println("Sent CCA: " + encoded.length + " bytes");
    }

    private static void sendCea(DataOutputStream out, DiameterMessage request) throws IOException {
        DiameterMessage cea = new DiameterMessage();
        cea.setCommandCode(CER_COMMAND_CODE);
        cea.setApplicationId(0);
        cea.setHopByHop(request.getHopByHop());
        cea.setEndToEnd(request.getEndToEnd());
        cea.setRequest(false);
        cea.addAvp(new DiameterAvp(268, 0, 0, new byte[] {0x00, 0x00, 0x00, 0x00}));
        cea.addAvp(new DiameterAvp(297, 0, 0, "2001".getBytes(StandardCharsets.UTF_8)));
        byte[] encoded = DiameterCodec.encodeMessage(cea);
        out.write(encoded);
        out.flush();
        System.out.println("Sent CEA for hop " + request.getHopByHop());
    }

    private static void sendCca(DataOutputStream out, DiameterMessage request) throws IOException {
        try {
            Thread.sleep(75);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("CCA processing interrupted", e);
        }
        DiameterMessage cca = new DiameterMessage();
        cca.setCommandCode(CCA_COMMAND_CODE);
        cca.setApplicationId(APP_ID);
        cca.setHopByHop(request.getHopByHop());
        cca.setEndToEnd(request.getEndToEnd());
        cca.setRequest(false);
        cca.addAvp(new DiameterAvp(268, 0, 0, new byte[] {0x00, 0x00, 0x00, 0x00}));
        cca.addAvp(new DiameterAvp(297, 0, 0, "2001".getBytes(StandardCharsets.UTF_8)));
        cca.addAvp(new DiameterAvp(443, 0, 0, "OK".getBytes(StandardCharsets.UTF_8)));
        byte[] encoded = DiameterCodec.encodeMessage(cca);
        out.write(encoded);
        out.flush();
        System.out.println("Sent CCA for hop " + request.getHopByHop());
    }
}
