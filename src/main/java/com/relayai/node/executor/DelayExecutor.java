package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.node.NodeExecutor;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public record DelayExecutor(Json json) implements NodeExecutor {
    public String type() { return "delay"; }
    public Result execute(JsonNode params, String key) {
        return new Result(json.value(Map.of()), "next", Math.round(params.path("seconds").asDouble() * 1000), false, List.of());
    }
}
