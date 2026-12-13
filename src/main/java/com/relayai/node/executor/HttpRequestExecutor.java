package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.integration.mockworld.MockWorldClient;
import com.relayai.node.NodeExecutor;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public record HttpRequestExecutor(MockWorldClient world, Json json) implements NodeExecutor {
    public String type() { return "http_request"; }
    public Result execute(JsonNode params, String key) {
        var response = world.generic(params, key);
        return Result.output(json.value(Map.of("status", response.status(), "body", response.body())));
    }
}
