package com.relayai.ai;

import com.relayai.node.NodeExecutor.Failure;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.*;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class SpringAiProvider implements AiProvider {
    private final ChatClient client;

    public SpringAiProvider(@Value("${relay.model.key}") String key,
                            @Value("${relay.model.fallback-key}") String fallbackKey,
                            @Value("${relay.model.base-url}") String base,
                            @Value("${relay.model.name}") String model) {
        String apiKey = key.isBlank() ? fallbackKey : key;
        if (apiKey.isBlank()) {
            client = null;
            return;
        }
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(17));
        var api = OpenAiApi.builder().apiKey(apiKey).baseUrl(base.replaceFirst("/v1/?$|/$", ""))
            .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
        var options = OpenAiChatOptions.builder().model(model).build();
        var chatModel = OpenAiChatModel.builder().openAiApi(api).defaultOptions(options)
            .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
        client = ChatClient.create(chatModel);
    }

    @Override
    public Reply complete(String system, String prompt) {
        if (client == null) throw new Failure("AI provider is not configured", false);
        try {
            var response = client.prompt().system(system).user(prompt).call().chatResponse();
            if (response == null || response.getResult() == null) throw new Failure("AI provider returned no result", true);
            var usage = response.getMetadata().getUsage();
            return new Reply(response.getResult().getOutput().getText(), count(usage.getPromptTokens()), count(usage.getCompletionTokens()));
        } catch (org.springframework.ai.retry.TransientAiException | org.springframework.web.client.ResourceAccessException e) {
            throw new Failure("AI provider temporarily unavailable or timed out", true);
        } catch (org.springframework.ai.retry.NonTransientAiException e) {
            throw new Failure("AI provider rejected the request; verify model, credentials and quota", false);
        }
    }

    private int count(Integer count) { return count == null ? 0 : count; }
}
