package com.relayai.ai;

public interface AiProvider {
    record Reply(String content, int promptTokens, int completionTokens) {}
    Reply complete(String system, String prompt);
}
