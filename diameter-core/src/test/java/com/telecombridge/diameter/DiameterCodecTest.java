package com.telecombridge.diameter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DiameterCodecTest {

    @Test
    void shouldEncodeAndDecodeAvp() {
        byte[] value = "MSISDN:447700900000".getBytes(StandardCharsets.UTF_8);
        DiameterAvp avp = new DiameterAvp(443, 0, 0, value);
        byte[] encoded = DiameterCodec.encodeAvp(avp);
        DiameterAvp decoded = DiameterCodec.decodeAvp(encoded);

        assertEquals(443, decoded.code());
        assertEquals(0, decoded.vendorId());
        assertEquals(value.length, decoded.value().length);
        assertEquals("MSISDN:447700900000", new String(decoded.value(), StandardCharsets.UTF_8));
    }

    @Test
    void shouldRoundTripCerMessage() {
        DiameterMessage message = new DiameterMessage();
        message.setCommandCode(257);
        message.setApplicationId(0);
        message.setHopByHop(101);
        message.setEndToEnd(202);
        message.setRequest(true);
        message.addAvp(new DiameterAvp(260, 0, 0, "diameter-gateway".getBytes(StandardCharsets.UTF_8)));
        message.addAvp(new DiameterAvp(296, 0, 0, "example.com".getBytes(StandardCharsets.UTF_8)));

        byte[] encoded = DiameterCodec.encodeMessage(message);
        DiameterMessage decoded = DiameterCodec.decodeMessage(encoded);

        assertNotNull(decoded);
        assertEquals(257, decoded.getCommandCode());
        assertEquals(101, decoded.getHopByHop());
        assertEquals(202, decoded.getEndToEnd());
        assertEquals(2, decoded.getAvps().size());
    }

    @Test
    void shouldReadMessageLengthFromCorrectHeaderBytes() {
        DiameterMessage message = new DiameterMessage();
        message.setCommandCode(272);
        message.setApplicationId(4);
        message.setHopByHop(987);
        message.setEndToEnd(654);
        message.setRequest(true);
        message.addAvp(new DiameterAvp(443, 0, 0, "OK".getBytes(StandardCharsets.UTF_8)));

        byte[] encoded = DiameterCodec.encodeMessage(message);

        assertEquals(encoded.length, DiameterCodec.extractMessageLength(encoded));
    }
}
