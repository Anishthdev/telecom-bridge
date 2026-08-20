package com.telecombridge.diameter;

import java.util.ArrayList;
import java.util.List;

public class DiameterMessage {
    private int version = 1;
    private boolean request = true;
    private int commandCode;
    private int applicationId;
    private int hopByHop;
    private int endToEnd;
    private int vendorId;
    private final List<DiameterAvp> avps = new ArrayList<>();

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }
    public boolean isRequest() { return request; }
    public void setRequest(boolean request) { this.request = request; }
    public int getCommandCode() { return commandCode; }
    public void setCommandCode(int commandCode) { this.commandCode = commandCode; }
    public int getApplicationId() { return applicationId; }
    public void setApplicationId(int applicationId) { this.applicationId = applicationId; }
    public int getHopByHop() { return hopByHop; }
    public void setHopByHop(int hopByHop) { this.hopByHop = hopByHop; }
    public int getEndToEnd() { return endToEnd; }
    public void setEndToEnd(int endToEnd) { this.endToEnd = endToEnd; }
    public int getVendorId() { return vendorId; }
    public void setVendorId(int vendorId) { this.vendorId = vendorId; }
    public List<DiameterAvp> getAvps() { return avps; }
    public void addAvp(DiameterAvp avp) { avps.add(avp); }
}
