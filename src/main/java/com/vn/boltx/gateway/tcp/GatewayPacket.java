package com.vn.boltx.gateway.tcp;

public class GatewayPacket {

    private final byte[] payload;

    public GatewayPacket(byte[] payload) {
        this.payload = payload;
    }

    public byte[] getPayload() {
        return payload;
    }
}
