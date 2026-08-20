package com.telecombridge.diameter;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class DiameterCodec {
    private DiameterCodec() { }

    public static byte[] encodeAvp(DiameterAvp avp) {
        int vendorHeader = (avp.vendorId() != 0) ? 4 : 0;
        int avpHeaderLength = 8 + vendorHeader;
        int valueLength = avp.value().length;
        int lengthWithoutPadding = avpHeaderLength + valueLength;
        int padding = (4 - (lengthWithoutPadding % 4)) % 4;
        int totalLength = lengthWithoutPadding + padding;

        ByteBuffer buffer = ByteBuffer.allocate(totalLength);
        int flags = avp.flags();
        if (avp.vendorId() != 0) {
            flags |= 0x80;
        }
        buffer.putInt(avp.code());
        buffer.putInt((flags << 24) | (lengthWithoutPadding & 0x00FFFFFF));
        if (avp.vendorId() != 0) {
            buffer.putInt(avp.vendorId());
        }
        buffer.put(avp.value());
        for (int i = 0; i < padding; i++) {
            buffer.put((byte) 0);
        }
        return buffer.array();
    }

    public static DiameterAvp decodeAvp(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        int code = buffer.getInt();
        int flagsAndLength = buffer.getInt();
        int flags = (flagsAndLength >>> 24) & 0xFF;
        int totalLength = flagsAndLength & 0x00FFFFFF;
        int vendorId = 0;
        int headerLength = 8;
        if ((flags & 0x80) != 0) {
            vendorId = buffer.getInt();
            headerLength = 12;
        }
        int valueLength = totalLength - headerLength;
        byte[] value = new byte[valueLength];
        if (valueLength > 0) {
            buffer.get(value);
        }
        return new DiameterAvp(code, vendorId, flags, value);
    }

    public static int extractMessageLength(byte[] bytes) {
        if (bytes == null || bytes.length < 20) {
            return 0;
        }
        return ((bytes[5] & 0xFF) << 16) | ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
    }

    public static byte[] encodeMessage(DiameterMessage message) {
        int length = 20;
        for (DiameterAvp avp : message.getAvps()) {
            length += encodeAvp(avp).length;
        }

        ByteBuffer buffer = ByteBuffer.allocate(length);
        buffer.put((byte) 1);
        buffer.put((byte) (message.isRequest() ? 0x80 : 0x00));
        buffer.put((byte) ((message.getCommandCode() >>> 16) & 0xFF));
        buffer.put((byte) ((message.getCommandCode() >>> 8) & 0xFF));
        buffer.put((byte) (message.getCommandCode() & 0xFF));
        buffer.put((byte) ((length >>> 16) & 0xFF));
        buffer.put((byte) ((length >>> 8) & 0xFF));
        buffer.put((byte) (length & 0xFF));
        buffer.putInt(message.getApplicationId());
        buffer.putInt(message.getHopByHop());
        buffer.putInt(message.getEndToEnd());
        for (DiameterAvp avp : message.getAvps()) {
            buffer.put(encodeAvp(avp));
        }
        return buffer.array();
    }

    public static DiameterMessage decodeMessage(byte[] bytes) {
        if (bytes == null || bytes.length < 20) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        int version = buffer.get() & 0xFF;
        int flags = buffer.get() & 0xFF;
        int commandCode = ((buffer.get() & 0xFF) << 16)
                | ((buffer.get() & 0xFF) << 8)
                | (buffer.get() & 0xFF);
        int messageLength = ((bytes[5] & 0xFF) << 16) | ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
        if (messageLength <= 0 || messageLength < 20) {
            return null;
        }
        buffer.position(8);
        int applicationId = buffer.getInt();
        int hopByHop = buffer.getInt();
        int endToEnd = buffer.getInt();

        DiameterMessage message = new DiameterMessage();
        message.setVersion(version);
        message.setRequest((flags & 0x80) != 0);
        message.setCommandCode(commandCode);
        message.setApplicationId(applicationId);
        message.setHopByHop(hopByHop);
        message.setEndToEnd(endToEnd);

        List<DiameterAvp> avps = new ArrayList<>();
        while (buffer.hasRemaining()) {
            if (buffer.remaining() < 8) {
                break;
            }
            int avpCode = buffer.getInt();
            int avpFlagsAndLen = buffer.getInt();
            int avpFlags = (avpFlagsAndLen >>> 24) & 0xFF;
            int avpLength = avpFlagsAndLen & 0x00FFFFFF;
            int avpVendorId = 0;
            int headerLength = 8;
            if ((avpFlags & 0x80) != 0) {
                avpVendorId = buffer.getInt();
                headerLength = 12;
            }
            int valueLength = avpLength - headerLength;
            byte[] value = new byte[valueLength];
            if (valueLength > 0) {
                buffer.get(value);
            }
            avps.add(new DiameterAvp(avpCode, avpVendorId, avpFlags, value));
            int padding = (4 - (avpLength % 4)) % 4;
            if (padding > 0) {
                buffer.position(Math.min(buffer.limit(), buffer.position() + padding));
            }
        }
        message.getAvps().addAll(avps);
        return message;
    }

    public static String decodeAvpToString(DiameterAvp avp) {
        return new String(avp.value(), StandardCharsets.UTF_8);
    }
}
