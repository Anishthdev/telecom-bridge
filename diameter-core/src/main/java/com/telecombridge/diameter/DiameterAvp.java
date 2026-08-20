package com.telecombridge.diameter;

public record DiameterAvp(int code, int vendorId, int flags, byte[] value) {
    public DiameterAvp {
        if (value == null) {
            value = new byte[0];
        }
    }
}
