package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.node.NodeExecutor;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public record ConditionExecutor(Json json) implements NodeExecutor {
    public String type() { return "condition"; }

    public Result execute(JsonNode params, String key) {
        String left = params.path("left").asText();
        String right = params.path("right").asText();
        boolean result = switch (params.path("op").asText()) {
            case "equals" -> left.equals(right);
            case "not_equals" -> !left.equals(right);
            case "contains" -> left.contains(right);
            case "greater_than" -> compare(left, right) > 0;
            case "less_than" -> compare(left, right) < 0;
            default -> throw new Failure("Unknown comparison operator", false);
        };
        return new Result(json.value(Map.of("result", result)), result ? "on_true" : "on_false", 0, false, List.of());
    }

    private int compare(String left, String right) {
        try { return new BigDecimal(left.trim()).compareTo(new BigDecimal(right.trim())); }
        catch (NumberFormatException e) { throw new Failure("Numeric comparison requires two numbers", false); }
    }
}
