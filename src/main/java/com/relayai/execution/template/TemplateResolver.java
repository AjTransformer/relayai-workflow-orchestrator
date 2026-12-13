package com.relayai.execution.template;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class TemplateResolver {
    private static final Pattern EXPRESSION = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*}}");

    public JsonNode resolve(JsonNode value, JsonNode scope) {
        if (value.isObject()) {
            ObjectNode result = JsonNodeFactory.instance.objectNode();
            value.fields().forEachRemaining(field -> result.set(field.getKey(), resolve(field.getValue(), scope)));
            return result;
        }
        if (value.isArray()) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            value.forEach(item -> result.add(resolve(item, scope)));
            return result;
        }
        if (!value.isTextual()) return value;
        return TextNode.valueOf(EXPRESSION.matcher(value.asText()).replaceAll(match -> {
            JsonNode found = scope;
            for (String key : match.group(1).split("\\.")) found = found.path(key);
            if (found.isMissingNode()) throw new IllegalArgumentException("Missing template value: " + match.group(1));
            return java.util.regex.Matcher.quoteReplacement(found.isTextual() ? found.asText() : found.toString());
        }));
    }
}
