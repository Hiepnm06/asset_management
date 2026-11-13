package com.vn.boltx.gateway.utils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.fasterxml.jackson.databind.JsonNode;

public final class JwtUtils {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String[] EMAIL_CLAIMS = { "email", "preferred_username", "upn", "unique_name" };

    private JwtUtils() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Đọc email từ payload của JWT trong header Authorization.
     * Không kiểm tra chữ ký hay hạn token: việc xác thực do tầng phía trước đảm nhận.
     * Trả null nếu không có token, token sai định dạng hoặc không có claim email.
     */
    public static String extractEmail(String authorizationHeader) {
        if (authorizationHeader == null) {
            return null;
        }
        String token = authorizationHeader.trim();
        if (token.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            token = token.substring(BEARER_PREFIX.length()).trim();
        }

        String[] parts = token.split("\\.");
        if (parts.length < 2) {
            return null;
        }

        try {
            String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            JsonNode payload = JsonUtils.toJsonNode(payloadJson);
            for (String claim : EMAIL_CLAIMS) {
                JsonNode value = payload.get(claim);
                if (value != null && value.isTextual() && !value.asText().isBlank()) {
                    return value.asText().trim();
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
