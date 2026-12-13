package com.relayai.integration.mockworld;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.util.Json;
import com.relayai.node.NodeExecutor.Failure;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MockWorldClient {
    public record Reply(int status, JsonNode body) {}
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final URI base;
    private final Json json;

    public MockWorldClient(@Value("${relay.mock-world}") String base, Json json) {
        this.base = URI.create(base);
        if (!Set.of("http", "https").contains(this.base.getScheme()) || this.base.getHost() == null ||
                this.base.getRawUserInfo() != null || this.base.getRawQuery() != null || this.base.getRawFragment() != null ||
                !Set.of("", "/").contains(this.base.getRawPath()))
            throw new IllegalArgumentException("MOCK_WORLD_URL must be an HTTP origin");
        this.json = json;
    }

    public Reply generic(JsonNode params, String key) {
        URI requested = URI.create(params.path("url").asText());
        if (!sameOrigin(requested, base) && !sameOrigin(requested, URI.create("http://localhost:9210")))
            throw new Failure("HTTP requests must target the configured mock world", false);
        String path = requested.getRawPath();
        String method = params.path("method").asText();
        boolean allowed = switch (method) {
            case "GET" -> path != null && path.matches("/orders/[A-Za-z0-9_-]+");
            case "POST" -> Set.of("/shipments", "/email/send", "/chat/message").contains(path);
            default -> false;
        };
        if (!allowed || requested.getRawQuery() != null || requested.getRawFragment() != null)
            throw new Failure("HTTP endpoint is not allowed; use order_action for sensitive calls", false);
        return send(method, path, params.path("body"), params.path("headers"), key);
    }

    public JsonNode post(String path, JsonNode body, String key) {
        return send("POST", path, body, json.read(null), key).body();
    }

    private boolean sameOrigin(URI address, URI origin) {
        return address.getRawUserInfo() == null && Objects.equals(address.getScheme(), origin.getScheme()) &&
            Objects.equals(address.getHost(), origin.getHost()) && address.getPort() == origin.getPort();
    }

    private Reply send(String method, String path, JsonNode body, JsonNode headers, String key) {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(5));
        // Only non-routing, non-authentication headers are accepted from workflows.
        headers.fields().forEachRemaining(header -> {
            if (Set.of("accept", "accept-language").contains(header.getKey().toLowerCase(Locale.ROOT)))
                request.header(header.getKey(), header.getValue().asText());
        });
        if ("GET".equals(method)) request.GET();
        else request.header("Content-Type", "application/json").header("Idempotency-Key", key)
            .method(method, HttpRequest.BodyPublishers.ofString(body.isMissingNode() ? "{}" : body.toString()));
        try {
            var result = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            int status = result.statusCode();
            if (status < 200 || status >= 300)
                throw new Failure("Mock world returned HTTP " + status, status == 408 || status == 429 || status >= 500);
            JsonNode output;
            try { output = json.read(result.body()); }
            catch (IllegalArgumentException e) { output = json.value(result.body()); }
            return new Reply(status, output == null ? json.read(null) : output);
        } catch (IOException e) {
            throw new Failure("Mock world call failed or timed out", true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failure("Mock world call interrupted", true);
        }
    }
}