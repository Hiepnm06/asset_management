package com.vn.boltx.gateway.dto.internal;

public record BackQueryProcessResponse(int iRc, String sRs, String txId, Object data) {
}
