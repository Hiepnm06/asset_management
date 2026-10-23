package com.vn.boltx.gateway.utils;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.sql.Clob;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.StreamWriteException;
import com.fasterxml.jackson.databind.DatabindException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.http.HttpServletRequest;

public class JsonUtils {
    // ObjectMapper là thread-safe,
    // khởi tạo 1 lần duy nhất để tái sử dụng (tối ưu hiệu năng)
    private static final ObjectMapper objectMapper;

    static {
        objectMapper = new ObjectMapper();
    }

    // Private constructor để ngăn chặn việc new instance (Utility class)
    private JsonUtils() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Convert JSON của body request POST sang class tương ứng
     */
    public static <T> T readBody(HttpServletRequest req, Class<T> clazz) throws Exception {
        return objectMapper.readValue(req.getInputStream(), clazz);
    }

    public static <T> T readValue(String jsonString, Class<T> clazz) throws JsonMappingException, JsonProcessingException{
        return objectMapper.readValue(jsonString, clazz);
    }

    /**
     * Convert JSON String sang JsonNode (Root node)
     * 
     * @throws JsonProcessingException
     * @throws JsonMappingException
     */
    public static JsonNode toJsonNode(String json) throws JsonMappingException, JsonProcessingException {
        return objectMapper.readTree(json);
    }

    /**
     * Convert JSON String sang ObjectNode
     * Ném exception nếu JSON string không phải là định dạng Object (ví dụ: là
     * Array)
     * 
     * @throws JsonProcessingException
     * @throws JsonMappingException
     */
    public static ObjectNode toObjectNode(String json) throws JsonMappingException, JsonProcessingException {
        JsonNode node = toJsonNode(json);
        if (node.isObject()) {
            return (ObjectNode) node;
        }
        throw new IllegalArgumentException("JSON string is not an Object. Actual type: " + node.getNodeType());
    }

    /**
     * Convert JSON String sang ArrayNode
     * Ném exception nếu JSON string không phải là định dạng Array
     * 
     * @throws JsonProcessingException
     * @throws JsonMappingException
     */
    public static ArrayNode toArrayNode(String json) throws JsonMappingException, JsonProcessingException {
        JsonNode node = toJsonNode(json);
        if (node.isArray()) {
            return (ArrayNode) node;
        }
        throw new IllegalArgumentException("JSON string is not an Array. Actual type: " + node.getNodeType());
    }

    public static ObjectNode valueToTree(Object value) {
        return objectMapper.valueToTree(value);
    }

    /**
     * Convert Object/JsonNode sang JSON String
     */
    public static String toJsonString(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to convert Object to JSON string", e);
        }
    }

    /**
     * Convert Object/JsonNode sang Pretty JSON String (Có format indent cho dễ đọc)
     */
    public static String toPrettyJsonString(Object object) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(object);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to convert Object to pretty JSON string", e);
        }
    }

    /**
     * Ghi dữ liệu Json vào outStream(response) trả về client
     * 
     * @throws IOException
     * @throws DatabindException
     * @throws StreamWriteException
     */
    public static void writeValue(OutputStream outputStream, Object body)
            throws StreamWriteException, DatabindException, IOException {
        objectMapper.writeValue(outputStream, body);
    }

    /**
     * Tạo một ObjectNode mới rỗng (tương đương {})
     */
    public static ObjectNode createObjectNode() {
        return objectMapper.createObjectNode();
    }

    /**
     * Tạo một ArrayNode mới rỗng (tương đương [])
     */
    public static ArrayNode createArrayNode() {
        return objectMapper.createArrayNode();
    }

    public static Object autoConvert(Object value) {
        if (value == null)
            return null;

        try {
            // 1. Handle CLOB
            if (value instanceof Clob clob) {
                try (Reader reader = clob.getCharacterStream()) {
                    return tryParseJson(reader);
                }
            }

            // 2. Handle String
            if (value instanceof String str) {
                String trimmed = str.trim();

                if (looksLikeJson(trimmed)) {
                    return tryParseJson(trimmed);
                }
                return str;
            }

            // 3. Other types → giữ nguyên
            return value;

        } catch (Exception e) {
            // fallback: không parse được thì trả raw
            return value;
        }
    }

    private static boolean looksLikeJson(String str) {
        if (str == null || str.isEmpty())
            return false;

        char first = str.charAt(0);
        char last = str.charAt(str.length() - 1);

        return (first == '{' && last == '}') ||
                (first == '[' && last == ']');
    }

    private static JsonNode tryParseJson(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static JsonNode tryParseJson(Reader reader) {
        try {
            return objectMapper.readTree(reader);
        } catch (Exception e) {
            return null;
        }
    }
}
