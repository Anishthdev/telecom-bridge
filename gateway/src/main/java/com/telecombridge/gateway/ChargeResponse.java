package com.telecombridge.gateway;

public class ChargeResponse {
    private final String status;
    private final String msisdn;
    private final String resultCode;
    private final String message;

    public ChargeResponse(String status, String msisdn, String resultCode, String message) {
        this.status = status;
        this.msisdn = msisdn;
        this.resultCode = resultCode;
        this.message = message;
    }

    public String getStatus() { return status; }
    public String getMsisdn() { return msisdn; }
    public String getResultCode() { return resultCode; }
    public String getMessage() { return message; }
}
