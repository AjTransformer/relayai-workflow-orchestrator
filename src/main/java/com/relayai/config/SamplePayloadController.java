package com.relayai.config;

import com.relayai.common.util.Json;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.springframework.web.bind.annotation.*;

@RestController
public record SamplePayloadController(Json json) {
    @GetMapping("/fixtures/payloads")
    public Object payloads() throws IOException {
        try (var source = getClass().getResourceAsStream("/fixtures/sample_payloads.jsonl");
             var reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.isBlank()).map(json::read).toList();
        }
    }
}
