package com.relayai.common.util;

import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Component;
import java.io.IOException;

@Component
public record Json(ObjectMapper mapper) {
    public JsonNode read(String value) {
        if (value == null) return mapper.nullNode();
        try { return mapper.readTree(value); }
        catch (IOException e) { throw new IllegalArgumentException("Invalid JSON", e); }
    }

    public JsonNode fixture(String name) {
        try (var stream = getClass().getResourceAsStream("/fixtures/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing fixture: " + name);
            return mapper.readTree(stream);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    public JsonNode value(Object value) { return mapper.valueToTree(value); }
    public String optional(JsonNode node) { return node.isMissingNode() || node.isNull() ? null : node.asText(); }
}
