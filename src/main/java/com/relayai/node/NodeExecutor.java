package com.relayai.node;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

public interface NodeExecutor {
    record Invocation(int promptTokens, int completionTokens, String validationError) {}
    record Result(JsonNode output, String branch, long delayMs, boolean approval, List<Invocation> invocations) {
        public static Result output(JsonNode output) { return new Result(output, "next", 0, false, List.of()); }
    }

    class Failure extends RuntimeException {
        private final boolean transientFailure;
        private final List<Invocation> invocations;
        public Failure(String message, boolean transientFailure) { this(message, transientFailure, List.of()); }
        public Failure(String message, boolean transientFailure, List<Invocation> invocations) {
            super(message);
            this.transientFailure = transientFailure;
            this.invocations = List.copyOf(invocations);
        }
        public boolean retryable() { return transientFailure; }
        public List<Invocation> invocations() { return invocations; }
    }

    String type();
    Result execute(JsonNode params, String idempotencyKey);
}
