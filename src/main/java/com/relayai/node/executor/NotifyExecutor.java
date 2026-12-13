package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.integration.mockworld.MockWorldClient;
import com.relayai.node.NodeExecutor;
import org.springframework.stereotype.Component;

@Component
public record NotifyExecutor(MockWorldClient world, Json json) implements NodeExecutor {
    public String type() { return "notify"; }
    public Result execute(JsonNode params, String key) {
        var payload = json.mapper().createObjectNode();
        payload.set("message", params.path("message"));
        boolean email = "email".equals(params.path("channel").asText());
        payload.set(email ? "to" : "channel", params.path("to"));
        if (email && params.has("subject")) payload.set("subject", params.path("subject"));
        return Result.output(world.post(email ? "/email/send" : "/chat/message", payload, key));
    }
}
