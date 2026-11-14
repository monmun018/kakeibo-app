package kakeibo.contexts.receipt.application;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Owns defensive JSON reading and durable JSON writing for Receipt application data. */
@Component
public final class ReceiptJsonCodec {

    private final ObjectMapper objectMapper;

    /** Creates the codec with the application's configured JSON mapper. */
    public ReceiptJsonCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Returns a fallback when optional or legacy JSON cannot be read. */
    public <T> T read(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return fallback;
        }
    }

    /**
     * Serializes application data for durable persistence.
     *
     * @throws IllegalStateException when the value cannot be serialized
     */
    public String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to write JSON");
        }
    }
}
