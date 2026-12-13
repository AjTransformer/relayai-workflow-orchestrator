package com.relayai.node.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.node.NodeExecutor;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ApprovalNodeExecutor implements NodeExecutor {
    public String type() { return "approval"; }
    public Result execute(JsonNode params, String key) {
        return new Result(null, "next", 0, true, List.of());
    }
}
