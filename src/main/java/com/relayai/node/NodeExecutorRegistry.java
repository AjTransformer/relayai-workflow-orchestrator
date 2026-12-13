package com.relayai.node;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class NodeExecutorRegistry {
    private final Map<String, NodeExecutor> executors = new HashMap<>();

    public NodeExecutorRegistry(List<NodeExecutor> implementations) {
        for (NodeExecutor executor : implementations)
            if (executors.putIfAbsent(executor.type(), executor) != null)
                throw new IllegalStateException("Duplicate executor: " + executor.type());
    }

    public NodeExecutor get(String type) {
        NodeExecutor executor = executors.get(type);
        if (executor == null) throw new IllegalArgumentException("No executor registered for " + type);
        return executor;
    }
}
