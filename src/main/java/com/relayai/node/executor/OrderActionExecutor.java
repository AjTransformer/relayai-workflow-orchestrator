package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.integration.mockworld.MockWorldClient;
import com.relayai.node.NodeExecutor;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public record OrderActionExecutor(MockWorldClient world, Json json) implements NodeExecutor {
    public String type() { return "order_action"; }
    public Result execute(JsonNode params, String key) {
        String id = params.path("order_id").asText();
        String action = params.path("action").asText();
        if (!id.matches("[A-Za-z0-9_-]+") || !Set.of("refund", "replacement").contains(action))
            throw new Failure("Invalid order action or order ID", false);
        var body = json.mapper().createObjectNode();
        if ("refund".equals(action) && params.has("amount_usd")) body.set("amount_usd", params.path("amount_usd"));
        return Result.output(world.post("/orders/" + id + "/" + action, body, key));
    }
}
